package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.StartRequest;
import tanager.application.port.out.FakePlatformModule;
import tanager.application.port.out.FakeScheduler;
import tanager.application.port.out.InMemoryConfigRepository;
import tanager.application.port.out.ScriptedPtyLauncher;
import tanager.application.port.out.ScriptedTerminalStream;
import tanager.application.port.out.TerminalSize;
import tanager.application.state.AppState;
import tanager.application.state.FakeClock;
import tanager.application.state.RunningConversationsChecked;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkHistory;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.domain.workspace.PaneConversations;

/**
 * 창 출력 → Claude Code 기다림 신호 → 상태 · 이벤트(#375). 액터는 호출 스레드에서 바로 돈다. 셸 통합과 상관없이 모든 셸을 본다 — Claude Code 는
 * cmd 에서도 돈다.
 */
class AwaitingInputTrackingTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellProfile BASH = profile("wsl:Ubuntu", ShellKind.BASH, UBUNTU, IntegrationMode.OSC7);
    private static final ShellProfile CMD = profile("cmd", ShellKind.CMD, WIN, IntegrationMode.NONE);
    private static final TerminalSize SIZE = new TerminalSize(100, 30);
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final ConversationRef TALK = new ConversationRef(VisitSource.CLAUDE_CODE, new ConversationId("c1"));

    private static final String WORKING = "\u001b]0;◐ 작업 정리\u0007";
    private static final String WORKING_2 = "\u001b]0;◑ 작업 정리\u0007";
    private static final String RESTING = "\u001b]0;✳ 작업 정리\u0007";
    private static final String SHELL_TITLE = "\u001b]0;user@host: ~\u0007";
    private static final String BELL = "\u0007";

    private final FakePlatformModule platform = new FakePlatformModule(List.of(BASH, CMD));
    private final ScriptedPtyLauncher launcher = new ScriptedPtyLauncher();
    private final InMemoryConfigRepository config = new InMemoryConfigRepository();
    private final StateActor state =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), Runnable::run);
    private final List<AppEvent> events = new ArrayList<>();
    private final SessionStarter starter = new SessionStarter(
            new ProfileCatalog(platform),
            config,
            platform,
            new IntegrationStatus(platform),
            launcher,
            new DefaultProfileMemory(config),
            state,
            new VisitRecorder(state, FakeClock.atEpoch()),
            new StartupCommands(new FakeScheduler(), Runnable::run, state));
    private final AwaitingInputs awaiting = new AwaitingInputs(state);

    AwaitingInputTrackingTest() {
        state.subscribe(events::add);
    }

    private static ShellProfile profile(String id, ShellKind kind, ShellEnvironment env, IntegrationMode mode) {
        return new ShellProfile(new ProfileId(id), id, kind, env, new LaunchTemplate(id + ".exe", List.of()), mode);
    }

    private ScriptedTerminalStream started(PaneId pane, ShellProfile profile) {
        starter
                .start(new StartRequest(pane, Optional.of(profile.id()), false, Optional.empty(), SIZE))
                .value()
                .orElseThrow()
                .stream()
                .start();
        ScriptedTerminalStream stream = launcher.streams().getLast();
        events.clear();
        return stream;
    }

    private Set<PaneId> awaitingPanes() {
        return state.snapshot().sessions().awaitingInput();
    }

    private List<AppEvent.AwaitingInputChanged> awaitingEvents() {
        return events.stream()
                .filter(AppEvent.AwaitingInputChanged.class::isInstance)
                .map(AppEvent.AwaitingInputChanged.class::cast)
                .toList();
    }

    private void claudeRunsIn(PaneId pane) {
        state.submit(new RunningConversationsChecked(Set.of(TALK), Set.of(pane), Map.of(pane, TALK)));
    }

    @Test
    @DisplayName("창 A 의 Claude 가 일을 마치면(◐ → ✳) A 가 기다림이 되고 이벤트가 나간다 — 저장을 부르는 SessionsChanged 는 아니다")
    void finishingWorkMarksPaneAwaiting() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        started(P2, BASH);

        // when
        a.emit(WORKING + "출력" + WORKING_2 + RESTING);

        // then
        assertThat(awaitingPanes()).containsExactly(P1);
        assertThat(awaitingEvents()).containsExactly(new AppEvent.AwaitingInputChanged(Set.of(P1)));
        assertThat(events).noneMatch(AppEvent.SessionsChanged.class::isInstance);
    }

    @Test
    @DisplayName("제목 시퀀스가 조각 경계에서 잘려 와도 판정한다")
    void sequencesSplitAcrossChunks() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        byte[] bytes = (WORKING + RESTING).getBytes(StandardCharsets.UTF_8);

        // when
        for (int i = 0; i < bytes.length; i++) {
            a.emit(Arrays.copyOfRange(bytes, i, i + 1));
        }

        // then
        assertThat(awaitingPanes()).containsExactly(P1);
    }

    @Test
    @DisplayName("기다리던 Claude 가 다시 일하면 기다림이 풀린다")
    void workingAgainClearsAwaiting() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        a.emit(WORKING + RESTING);
        events.clear();

        // when
        a.emit(WORKING);

        // then
        assertThat(awaitingPanes()).isEmpty();
        assertThat(awaitingEvents()).containsExactly(new AppEvent.AwaitingInputChanged(Set.of()));
    }

    @Test
    @DisplayName("기다리는 창을 보면(seen) 표시가 풀리고 이벤트가 나간다")
    void seenClearsAwaiting() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        a.emit(WORKING + RESTING);
        events.clear();

        // when
        boolean changed = awaiting.seen(P1).toCompletableFuture().join();

        // then
        assertThat(changed).isTrue();
        assertThat(awaitingPanes()).isEmpty();
        assertThat(awaitingEvents()).containsExactly(new AppEvent.AwaitingInputChanged(Set.of()));
    }

    @Test
    @DisplayName("기다리지 않는 창을 보면 아무 일도 없다")
    void seenWithoutAwaitingDoesNothing() {
        // given
        started(P1, BASH);

        // when
        boolean changed = awaiting.seen(P1).toCompletableFuture().join();

        // then
        assertThat(changed).isFalse();
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("Claude 가 실행 중이지 않은 창의 벨은 표시하지 않는다(셸 자동 완성 등)")
    void bellWithoutClaudeIsIgnored() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);

        // when
        a.emit(SHELL_TITLE + "ls\u0007");

        // then
        assertThat(awaitingPanes()).isEmpty();
        assertThat(awaitingEvents()).isEmpty();
    }

    @Test
    @DisplayName("Claude 대화가 실행 중인 창의 벨은 기다림이다 — 제목을 끈 Claude + terminal_bell")
    void bellWhileClaudeRunsMarksAwaiting() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        claudeRunsIn(P1);

        // when
        a.emit(BELL);

        // then
        assertThat(awaitingPanes()).containsExactly(P1);
    }

    @Test
    @DisplayName("Claude 대화가 다른 창에서 실행 중이면 이 창의 벨은 표시하지 않는다")
    void bellInOtherPaneIsIgnored() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        started(P2, BASH);
        claudeRunsIn(P2);

        // when
        a.emit(BELL);

        // then
        assertThat(awaitingPanes()).isEmpty();
    }

    @Test
    @DisplayName("Claude 제목을 쓰는 창의 벨은 겹쳐 표시하지 않는다 — 본 뒤 다시 켜지지 않게")
    void bellAfterClaudeTitleIsIgnored() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        claudeRunsIn(P1);
        a.emit(WORKING + RESTING);
        awaiting.seen(P1);

        // when
        a.emit(BELL);

        // then
        assertThat(awaitingPanes()).isEmpty();
    }

    @Test
    @DisplayName("복원 때 이어 열려고 심어 둔 대화만 있는 창의 벨은 무시한다 — 아직 Claude 가 뜨지 않았다")
    void bellWithOnlySeededConversationIsIgnored() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        state.submit(current -> new Transition<>(
                current.withPaneConversations(PaneConversations.empty().seed(P1, TALK))
                        .withRunning(Set.of(TALK)),
                List.of(),
                true));

        // when
        a.emit(BELL);

        // then
        assertThat(awaitingPanes()).isEmpty();
    }

    @Test
    @DisplayName("같은 창에 셸을 다시 띄운 뒤 옛 셸에서 늦게 온 신호는 버린다")
    void lateSignalsFromReplacedShellAreDropped() {
        // given
        ScriptedTerminalStream old = started(P1, BASH);
        ScriptedTerminalStream fresh = started(P1, BASH);
        fresh.emit(WORKING);

        // when
        old.emit(WORKING + RESTING);

        // then
        assertThat(awaitingPanes()).isEmpty();
        assertThat(awaitingEvents()).isEmpty();
    }

    @Test
    @DisplayName("Claude Code 는 셸 통합이 없는 셸(cmd)에서도 본다")
    void shellsWithoutIntegrationAreWatched() {
        // given
        ScriptedTerminalStream a = started(P1, CMD);

        // when
        a.emit(WORKING + RESTING);

        // then
        assertThat(awaitingPanes()).containsExactly(P1);
    }

    @Test
    @DisplayName("셸이 끝나면 기다림도 풀린다")
    void exitClearsAwaiting() {
        // given
        ScriptedTerminalStream a = started(P1, BASH);
        a.emit(WORKING + RESTING);

        // when
        a.exit(0);

        // then
        assertThat(awaitingPanes()).isEmpty();
    }
}
