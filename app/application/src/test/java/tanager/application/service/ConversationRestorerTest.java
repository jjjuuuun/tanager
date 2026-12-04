package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.StartNotice;
import tanager.application.port.in.StartNotice.StartupCommandSkipped.Reason;
import tanager.application.port.in.StartRequest;
import tanager.application.port.in.StartedSession;
import tanager.application.port.out.ConversationProcess;
import tanager.application.port.out.FakeAppProcesses;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.FakePlatformModule;
import tanager.application.port.out.FakeScheduler;
import tanager.application.port.out.InMemoryConfigRepository;
import tanager.application.port.out.ScriptedConversationSource;
import tanager.application.port.out.ScriptedPtyLauncher;
import tanager.application.port.out.ScriptedTerminalStream;
import tanager.application.port.out.TerminalSize;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.state.AppState;
import tanager.application.state.FakeClock;
import tanager.application.state.ManualExecutor;
import tanager.application.state.RunningConversationsChecked;
import tanager.application.state.StateActor;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.layout.LayoutNode;
import tanager.domain.layout.Orientation;
import tanager.domain.layout.Ratio;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellLine;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.TabId;
import tanager.domain.workspace.PaneSpec;
import tanager.domain.workspace.Tab;
import tanager.domain.workspace.WindowState;
import tanager.domain.workspace.Workspace;
import tanager.domain.workspace.WorkspaceSnapshot;

/**
 * 다시 켜면 창에서 돌던 대화를 그 창에서 이어 열기(#386). 복원한 창의 첫 셸이 저장한 경로에서 첫 프롬프트를 알리면 이어 하기 명령을 한 번 쓴다. 액터는 호출
 * 스레드에서 바로 돌고, 시간은 가짜 스케줄러, 쓰기는 손으로 돌리는 I/O 실행기다.
 */
class ConversationRestorerTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ShellProfile BASH = new ShellProfile(
            new ProfileId("wsl:Ubuntu"),
            "Ubuntu",
            ShellKind.BASH,
            UBUNTU,
            new LaunchTemplate("wsl.exe", List.of()),
            IntegrationMode.OSC7);
    private static final TerminalSize SIZE = new TerminalSize(100, 30);
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final WorkspacePath HOME = wsl("/home/me");
    private static final WorkspacePath FOLDER = wsl("/home/me/a");
    private static final WorkspacePath OTHER = wsl("/home/me/b");
    private static final ConversationId ID = new ConversationId("c1");
    private static final ConversationRef C1 = new ConversationRef(VisitSource.CLAUDE_CODE, ID);
    private static final String RESUME = "resume c1\r";
    private static final ToolkitConfig ON = ToolkitConfig.defaults();

    private final FakePlatformModule platform = new FakePlatformModule(List.of(BASH));
    private final ScriptedPtyLauncher launcher = new ScriptedPtyLauncher();
    private final InMemoryConfigRepository config = new InMemoryConfigRepository();
    private final FakeScheduler scheduler = new FakeScheduler();
    private final ManualExecutor io = new ManualExecutor();
    private final FakeHostFiles hostFiles = new FakeHostFiles().withHome(UBUNTU, HOME);
    private final ScriptedConversationSource source = new ScriptedConversationSource(VisitSource.CLAUDE_CODE);
    private final StateActor state =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT), workspace()), Runnable::run);
    private final List<AppEvent> events = new ArrayList<>();
    private final StartupCommands commands = new StartupCommands(scheduler, io, state);
    private final FakeAppProcesses processes = new FakeAppProcesses();
    private final ConversationRestorer restorer =
            new ConversationRestorer(state, List.of(source), hostFiles, processes, commands, scheduler, io);
    private final SessionStarter starter = new SessionStarter(
            new ProfileCatalog(platform),
            config,
            platform,
            new IntegrationStatus(platform),
            launcher,
            new DefaultProfileMemory(config),
            state,
            new VisitRecorder(state, FakeClock.atEpoch()),
            commands);

    ConversationRestorerTest() {
        state.subscribe(events::add);
    }

    private static WorkspacePath wsl(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    /** 탭 t1 = [p1 | p2]. 둘 다 bash 를 /home/me/a 에서 — 저장해 둔 작업 공간 그대로다. */
    private static Workspace workspace() {
        return new Workspace(
                List.of(new Tab(
                        new TabId("t1"),
                        new LayoutNode.Split(
                                Orientation.ROW, Ratio.HALF, new LayoutNode.Leaf(P1), new LayoutNode.Leaf(P2)),
                        P1)),
                0,
                Map.of(
                        P1, new PaneSpec(P1, Optional.of(BASH.id()), Optional.of(FOLDER)),
                        P2, new PaneSpec(P2, Optional.of(BASH.id()), Optional.of(FOLDER))),
                3,
                2);
    }

    /** 창 p1 에서 대화 c1 이 돌던 채로 닫힌 스냅샷. */
    private static Optional<WorkspaceSnapshot> stored(Map<PaneId, ConversationRef> conversations) {
        return Optional.of(new WorkspaceSnapshot(workspace(), WindowState.DEFAULT, conversations));
    }

    private static String osc7(WorkspacePath path) {
        return "\u001b]7;file://PC" + path.path() + "\u0007";
    }

    /** UI 가 하듯 복원한 창의 명세대로 셸을 띄우고 출력 읽기를 시작한다. */
    private ScriptedTerminalStream start(PaneId pane) {
        PaneSpec spec = state.snapshot().workspace().spec(pane).orElseThrow();
        StartedSession session = starter.start(
                        new StartRequest(pane, spec.profile(), false, spec.dir().map(WorkingDir.At::new), SIZE))
                .value()
                .orElseThrow();
        session.stream().start();
        return (ScriptedTerminalStream) session.stream();
    }

    private static List<String> written(ScriptedTerminalStream stream) {
        return stream.written().stream()
                .map(bytes -> new String(bytes, StandardCharsets.UTF_8))
                .toList();
    }

    private List<StartNotice> notices(PaneId pane) {
        List<StartNotice> found = new ArrayList<>();
        for (AppEvent event : events) {
            if (event instanceof AppEvent.SessionNotice(PaneId p, StartNotice notice) && p.equals(pane)) {
                found.add(notice);
            }
        }
        return found;
    }

    private static StartNotice skipped(Reason reason) {
        return new StartNotice.StartupCommandSkipped(new ShellLine("resume c1"), reason);
    }

    @Test
    @DisplayName("창 p1 에서 대화 c1 이 돌다 닫혔으면, 다시 켤 때 p1 이 마지막 경로에서 첫 프롬프트를 알린 뒤 이어 하기 명령을 한 번 쓴다")
    void resumesConversationInItsPane() {
        // given
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);

        // when
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();

        // then
        assertThat(written(stream)).containsExactly(RESUME);
        assertThat(source.recordChecks()).containsExactly(ID);
        assertThat(notices(P1)).isEmpty();
    }

    @Test
    @DisplayName("이어 열 창에는 그 대화를 기다림으로 심어 둔다 — claude 가 뜨기 전에 닫아도 다음에 다시 이어 연다")
    void seedsConversationWhileWaiting() {
        // when
        int attached = restorer.resume(stored(Map.of(P1, C1)), ON);

        // then
        assertThat(attached).isEqualTo(1);
        assertThat(state.snapshot().paneConversations().byPane()).isEqualTo(Map.of(P1, C1));
        assertThat(state.snapshot().paneConversations().waiting(P1)).isTrue();
        assertThat(events).contains(new AppEvent.PaneConversationsChanged(Map.of(P1, C1)));
    }

    @Test
    @DisplayName("셸만 쓰던 창 p2 는 지금처럼 셸만 열린다")
    void shellOnlyPaneOpensShell() {
        // given
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P2);

        // when
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();

        // then
        assertThat(stream.written()).isEmpty();
        assertThat(notices(P2)).isEmpty();
    }

    @Test
    @DisplayName("대화 기록이 지워졌으면 셸만 열고 상태줄에 알리며 그 창의 대화를 지운다")
    void missingRecordOpensShellAndNotifies() {
        // given
        source.missing(ID);
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);

        // when
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();

        // then
        assertThat(stream.written()).isEmpty();
        assertThat(notices(P1)).containsExactly(skipped(Reason.CONVERSATION_MISSING));
        assertThat(state.snapshot().paneConversations().byPane()).isEmpty();
    }

    @Test
    @DisplayName("경로가 사라져 다른 곳에서 뜨면 셸만 열고 알리며 그 창의 대화를 지운다")
    void pathMismatchOpensShell() {
        // given
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);

        // when
        stream.emit(osc7(OTHER) + "$ ");
        io.runAll();

        // then
        assertThat(stream.written()).isEmpty();
        assertThat(notices(P1)).containsExactly(skipped(Reason.PATH_MISMATCH));
        assertThat(state.snapshot().paneConversations().byPane()).isEmpty();
    }

    @Test
    @DisplayName("설정에서 이어 열기를 껐으면 모든 창이 셸만 열린다")
    void disabledSettingOpensShells() {
        // given
        ToolkitConfig off = new ToolkitConfig(List.of(), true, Map.of(), false);

        // when
        int attached = restorer.resume(stored(Map.of(P1, C1)), off);
        ScriptedTerminalStream stream = start(P1);
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();

        // then
        assertThat(attached).isZero();
        assertThat(stream.written()).isEmpty();
        assertThat(state.snapshot().paneConversations().byPane()).isEmpty();
    }

    @Test
    @DisplayName("Claude 대화 가져오기를 껐으면 이어 열지 않는다 — 실행 중 대화를 같은 기록으로 찾기 때문이다")
    void importOffOpensShells() {
        // when
        int attached = restorer.resume(stored(Map.of(P1, C1)), new ToolkitConfig(List.of(), false));

        // then
        assertThat(attached).isZero();
    }

    @Test
    @DisplayName("이전 스키마처럼 창별 대화가 없거나 저장한 작업 공간이 없으면 아무것도 달지 않는다")
    void nothingToResume() {
        // then
        assertThat(restorer.resume(stored(Map.of()), ON)).isZero();
        assertThat(restorer.resume(Optional.empty(), ON)).isZero();
        assertThat(state.snapshot().paneConversations().byPane()).isEmpty();
    }

    @Test
    @DisplayName("공급자가 없는 출처의 대화는 이어 열지 않는다")
    void unknownSourceSkipped() {
        // given
        ConversationRef codex = new ConversationRef(new VisitSource("codex"), ID);

        // then
        assertThat(restorer.resume(stored(Map.of(P1, codex)), ON)).isZero();
    }

    @Test
    @DisplayName("같은 대화가 두 창에 있었으면 앞 창 하나만 이어 연다")
    void sameConversationOnce() {
        // when
        int attached = restorer.resume(stored(Map.of(P1, C1, P2, C1)), ON);

        // then
        assertThat(attached).isEqualTo(1);
        assertThat(state.snapshot().paneConversations().byPane()).isEqualTo(Map.of(P1, C1));
    }

    @Test
    @DisplayName("명령을 쓰고 30초가 지나면 기다림을 풀어 실행 중 확인에 맡긴다")
    void settlesAfterWritten() {
        // given
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();
        assertThat(state.snapshot().paneConversations().waiting(P1)).isTrue();

        // when
        scheduler.advance(ConversationRestorer.SETTLE);

        // then
        assertThat(state.snapshot().paneConversations().waiting(P1)).isFalse();
        assertThat(state.snapshot().paneConversations().byPane()).isEqualTo(Map.of(P1, C1));
    }

    @Test
    @DisplayName("창의 셸은 그 창을 알려 띄운다 — 플랫폼이 셸 안 프로세스의 창을 알 수 있게")
    void launchesWithPane() {
        // when
        start(P2);

        // then
        assertThat(platform.launchPanes()).containsExactly(P2);
    }

    // ---- 리뷰 반영(#396) ----

    @Test
    @DisplayName("그 대화가 이미 다른 곳(다른 Tanager · 터미널)에서 살아 돌면 쓰지 않고 알리며 그 창의 대화를 지운다")
    void runningElsewhereSkipped() {
        // given
        source.processes(UBUNTU, List.of(new ConversationProcess(ID, 77, "900")));
        processes.alive(UBUNTU, 77, "900");
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);

        // when
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();

        // then
        assertThat(stream.written()).isEmpty();
        assertThat(notices(P1)).containsExactly(skipped(Reason.CONVERSATION_RUNNING));
        assertThat(state.snapshot().paneConversations().byPane()).isEmpty();
    }

    @Test
    @DisplayName("끝난 프로세스의 기록 파일만 남았으면(살아 있지 않음) 이어 연다")
    void staleProcessRecordResumes() {
        // given
        source.processes(UBUNTU, List.of(new ConversationProcess(ID, 77, "900")));
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);

        // when
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();

        // then
        assertThat(written(stream)).containsExactly(RESUME);
    }

    @Test
    @DisplayName("확인은 달 때 I/O 실행기에서 미리 한다 — 쓸 때는 다시 훑지 않고 그 결과만 쓴다")
    void checksAheadOfWriting() {
        // given: 달자마자 미리 확인이 돈다
        restorer.resume(stored(Map.of(P1, C1)), ON);
        io.runAll();
        assertThat(source.recordChecks()).containsExactly(ID);
        ScriptedTerminalStream stream = start(P1);

        // when: 그 뒤에 기록이 지워져도 쓸 때는 다시 보지 않는다
        source.missing(ID);
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();

        // then
        assertThat(written(stream)).containsExactly(RESUME);
        assertThat(source.recordChecks()).containsExactly(ID);
    }

    @Test
    @DisplayName("미리 확인이 예외를 던지면 이어서 해 본다 — claude 가 알린다")
    void failedCheckStillResumes() {
        // given
        source.recordFailure(new IllegalStateException("공급자 버그"));
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);

        // when
        stream.emit(osc7(FOLDER) + "$ ");
        io.runAll();

        // then
        assertThat(written(stream)).containsExactly(RESUME);
        assertThat(notices(P1)).isEmpty();
    }

    /** 실행 중 확인 한 번: 창 p1 을 판정했는데 대화가 보이지 않았다. */
    private void checkedWithoutConversation() {
        state.submit(new RunningConversationsChecked(Set.of(), Set.of(P1), Map.of()));
    }

    @Test
    @DisplayName("셸이 제때 경로를 알리지 않으면(TIMED_OUT — 재부팅 직후 WSL) 알리고 기다림을 풀되 대화는 남긴다 — 곧바로 닫으면 다음 시작 때 다시 이어 연다")
    void timedOutSettlesAndKeepsUntilChecked() {
        // given
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);

        // when
        scheduler.advance(StartupCommands.FIRST_REPORT_TIMEOUT);
        io.runAll();

        // then: 기다림은 풀렸지만 대화는 남아 이때 닫으면 저장된다
        assertThat(stream.written()).isEmpty();
        assertThat(notices(P1)).containsExactly(skipped(Reason.TIMED_OUT));
        assertThat(state.snapshot().paneConversations().waiting(P1)).isFalse();
        assertThat(state.snapshot().paneConversations().byPane()).isEqualTo(Map.of(P1, C1));
    }

    @Test
    @DisplayName("TIMED_OUT 뒤 앱을 계속 쓰면 실행 중 확인 한 번으로는 남고, 연달아 두 번 안 보이면 지운다 — 원인이 늘 그대로여도 매 시작 알림이 반복되지 않는다")
    void timedOutForgottenAfterTwoChecks() {
        // given
        restorer.resume(stored(Map.of(P1, C1)), ON);
        start(P1);
        scheduler.advance(StartupCommands.FIRST_REPORT_TIMEOUT);
        io.runAll();

        // when
        checkedWithoutConversation();
        Map<PaneId, ConversationRef> afterOne =
                state.snapshot().paneConversations().byPane();
        checkedWithoutConversation();

        // then
        assertThat(afterOne).isEqualTo(Map.of(P1, C1));
        assertThat(state.snapshot().paneConversations().byPane()).isEmpty();
    }

    @Test
    @DisplayName("셸이 첫 프롬프트 전에 끝나면(SHELL_EXITED) 알리고 기다림을 풀되 대화는 남긴다 — 실행 중 확인에 맡긴다")
    void shellExitedSettles() {
        // given
        restorer.resume(stored(Map.of(P1, C1)), ON);
        ScriptedTerminalStream stream = start(P1);

        // when
        stream.exit(1);
        io.runAll();

        // then
        assertThat(stream.written()).isEmpty();
        assertThat(notices(P1)).containsExactly(skipped(Reason.SHELL_EXITED));
        assertThat(state.snapshot().paneConversations().waiting(P1)).isFalse();
        assertThat(state.snapshot().paneConversations().byPane()).isEqualTo(Map.of(P1, C1));
    }
}
