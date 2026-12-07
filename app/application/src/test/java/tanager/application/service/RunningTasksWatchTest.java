package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConversationProcess;
import tanager.application.port.out.FakeAppProcesses;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.FakeScheduler;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.ScriptedConversationSource;
import tanager.application.state.AppState;
import tanager.application.state.ManualExecutor;
import tanager.application.state.SettingsLoaded;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.RunningTask;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.LiveSessions;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.TerminalSession;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.PaneId;

/** 실행 중인 대화의 서브에이전트 · 백그라운드 명령을 초록 점과 같은 대상 · 주기로 확인한다(#378). 시간 · 실행은 손으로 진행한다. */
class RunningTasksWatchTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath HOME =
            WorkspacePath.of(UBUNTU, "/home/me").value().orElseThrow();
    private static final ImportOrigin ORIGIN = new ImportOrigin(VisitSource.CLAUDE_CODE, UBUNTU);
    private static final ConversationId C1 = new ConversationId("c1");
    private static final ConversationId C2 = new ConversationId("c2");
    private static final ConversationRef REF1 = new ConversationRef(VisitSource.CLAUDE_CODE, C1);
    private static final PaneId P1 = new PaneId("p1");
    private static final ConversationProcess PROCESS1 = new ConversationProcess(C1, 100, "777");
    private static final RunningTask REVIEW = new RunningTask(
            RunningTask.Kind.SUBAGENT,
            "a1",
            "리뷰",
            Optional.of("reviewer"),
            Optional.of(Instant.parse("2026-12-07T01:00:00Z")));
    private static final RunningTask BUILD =
            new RunningTask(RunningTask.Kind.COMMAND, "b1", "빌드", Optional.empty(), Optional.empty());

    private final ManualExecutor actorExecutor = new ManualExecutor();
    private final ManualExecutor io = new ManualExecutor();
    private final FakeScheduler scheduler = new FakeScheduler();
    private final FakeHostFiles hostFiles = new FakeHostFiles().withHome(UBUNTU, HOME);
    private final FakeAppProcesses processes = new FakeAppProcesses();
    private final ScriptedConversationSource source = new ScriptedConversationSource(VisitSource.CLAUDE_CODE)
            .processes(UBUNTU, List.of(PROCESS1, new ConversationProcess(C2, 200, "888")));
    private final List<AppEvent> events = Collections.synchronizedList(new ArrayList<>());
    private final StateActor actor =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), actorExecutor);

    private RunningConversationWatcher watcher;

    @BeforeEach
    void start() {
        actor.subscribe(events::add);
        watcher = new RunningConversationWatcher(actor, List.of(source), hostFiles, processes, scheduler, io);
        actor.submit(new SettingsLoaded(new LoadedConfig(AppConfig.defaults(), List.of())));
        settle();
    }

    private void settle() {
        while (actorExecutor.pending() > 0 || io.pending() > 0) {
            actorExecutor.runAll();
            io.runAll();
        }
    }

    private void imported() {
        PastConversation talk =
                new PastConversation(VisitSource.CLAUDE_CODE, C1, HOME, Optional.of("요약"), Instant.EPOCH);
        Map<ImportOrigin, List<PastConversation>> next = Map.of(ORIGIN, List.of(talk));
        actor.submit(current -> new Transition<>(
                current.withConversations(next), List.of(new AppEvent.ConversationsChanged(next)), true));
        settle();
    }

    private void sessionStarted() {
        ShellProfile bash = new ShellProfile(
                new ProfileId("wsl:Ubuntu"),
                "Ubuntu",
                ShellKind.BASH,
                UBUNTU,
                new LaunchTemplate("wsl.exe", List.of()),
                IntegrationMode.OSC7);
        TerminalSession running = TerminalSession.start(bash, new WorkingDir.Home())
                .value()
                .orElseThrow()
                .launched(10)
                .value()
                .orElseThrow();
        changeSessions(actor.snapshot().sessions().launched(P1, running));
    }

    private void changeSessions(LiveSessions next) {
        actor.submit(current ->
                new Transition<>(current.withSessions(next), List.of(new AppEvent.SessionsChanged(next)), true));
        settle();
    }

    private void nextRound() {
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        settle();
    }

    private List<Map<ConversationRef, List<RunningTask>>> published() {
        List<Map<ConversationRef, List<RunningTask>>> out = new ArrayList<>();
        synchronized (events) {
            for (AppEvent event : events) {
                if (event instanceof AppEvent.RunningTasksChanged(var tasks)) {
                    out.add(tasks);
                }
            }
        }
        return out;
    }

    @Test
    @DisplayName("창에서 실행 중인 대화 S 가 돌리는 서브에이전트 · 백그라운드 명령을 S 의 일로 알린다")
    void publishesTasksOfRunningConversation() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW, BUILD));

        // when
        imported();
        sessionStarted();

        // then
        assertThat(published()).containsExactly(Map.of(REF1, List.of(REVIEW, BUILD)));
    }

    @Test
    @DisplayName("초록 점을 먼저 알리고 일은 그 뒤에 묻는다 — 일 읽기가 느려도 점이 밀리지 않는다")
    void dotBeforeTasks() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW));
        List<Boolean> dotAlready = new ArrayList<>();
        source.beforeTasks(() -> {
            actorExecutor.runAll();
            synchronized (events) {
                dotAlready.add(events.stream().anyMatch(AppEvent.RunningConversationsChanged.class::isInstance));
            }
        });

        // when
        imported();
        sessionStarted();

        // then
        assertThat(dotAlready).isNotEmpty().containsOnly(true);
        assertThat(published()).containsExactly(Map.of(REF1, List.of(REVIEW)));
    }

    @Test
    @DisplayName("실행 중이 아닌 대화(다른 터미널의 c2)는 일을 묻지도 않는다")
    void asksOnlyRunningConversations() {
        // given
        processes.running(UBUNTU, 100, "777");
        source.tasks(C2, List.of(BUILD));

        // when
        imported();
        sessionStarted();

        // then
        assertThat(source.taskQueries()).extracting(ConversationProcess::id).containsOnly(C1);
        assertThat(published()).isEmpty();
    }

    @Test
    @DisplayName("일이 끝나면 다음 주기에 빠지고, 바뀌지 않은 주기에는 다시 알리지 않는다")
    void finishedTaskDisappearsOnNextRound() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW, BUILD));
        imported();
        sessionStarted();

        // when
        nextRound();

        // then
        assertThat(published()).hasSize(1);

        // when
        source.tasks(C1, List.of(BUILD));
        nextRound();
        source.tasks(C1, List.of());
        nextRound();

        // then
        assertThat(published())
                .containsExactly(Map.of(REF1, List.of(REVIEW, BUILD)), Map.of(REF1, List.of(BUILD)), Map.of());
    }

    @Test
    @DisplayName("대화가 끝나면(프로세스 종료) 그 대화의 일도 빠진다")
    void conversationEndRemovesTasks() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW));
        imported();
        sessionStarted();

        // when
        processes.allExited();
        nextRound();

        // then
        assertThat(published()).containsExactly(Map.of(REF1, List.of(REVIEW)), Map.of());
    }

    @Test
    @DisplayName("마지막 셸이 끝나면 일을 비우고 더는 확인하지 않는다")
    void lastSessionEndClearsTasks() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW));
        imported();
        sessionStarted();

        // when
        changeSessions(LiveSessions.empty());

        // then
        assertThat(published()).containsExactly(Map.of(REF1, List.of(REVIEW)), Map.of());
        assertThat(scheduler.pendingCount()).isZero();
    }

    @Test
    @DisplayName("일을 읽다 공급자가 예외를 던져도 초록 점은 그대로 정하고, 일은 없는 것으로 본다")
    void taskFailureKeepsRunningDot() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.failTasksWith(Optional.of(new IllegalStateException("버그")));

        // when
        imported();
        sessionStarted();

        // then
        assertThat(actor.snapshot().running()).containsExactly(REF1);
        assertThat(published()).isEmpty();
    }

    @Test
    @DisplayName("일을 읽다 일시적으로 실패하면 그 대화의 직전 일을 그대로 둔다 — 줄이 깜박이지 않게, 다시 읽히면 새 값")
    void failureKeepsPreviousTasks() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW, BUILD));
        imported();
        sessionStarted();

        // when
        source.failTasksWith(Optional.of(new java.io.UncheckedIOException(new java.io.IOException("합성"))));
        nextRound();
        List<Map<ConversationRef, List<RunningTask>>> during = published();
        source.failTasksWith(Optional.empty());
        source.tasks(C1, List.of(BUILD));
        nextRound();

        // then
        assertThat(during).containsExactly(Map.of(REF1, List.of(REVIEW, BUILD)));
        assertThat(published()).containsExactly(Map.of(REF1, List.of(REVIEW, BUILD)), Map.of(REF1, List.of(BUILD)));
    }

    @Test
    @DisplayName("일 읽기는 점 확인과 따로 돈다 — 일을 읽기 전에 다음 확인이 예약된다")
    void taskReadingDoesNotDelayNextCheck() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW));
        imported();
        sessionStarted();
        int asked = source.taskQueries().size();

        // when — 확인만 돌리고 일 읽기는 아직 돌리지 않는다
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        io.runNext();
        actorExecutor.runAll();
        boolean scheduledBeforeTasks = scheduler.pendingCount() == 1;
        int waiting = io.pending();
        int askedBeforeReading = source.taskQueries().size() - asked;
        settle();

        // then
        assertThat(scheduledBeforeTasks).isTrue();
        assertThat(waiting).isEqualTo(1);
        assertThat(askedBeforeReading).isZero();
        assertThat(source.taskQueries().size() - asked).isEqualTo(1);
    }

    @Test
    @DisplayName("일을 연달아 못 읽으면(모름) 직전 값을 잠시 두다가, 정해진 횟수를 넘으면 비운다 — 굳은 줄이 남지 않게")
    void unknownTasksExpire() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW));
        imported();
        sessionStarted();

        // when
        source.tasksUnknown(true);
        for (int i = 0; i < RunningConversationWatcher.KEEP_FAILED_READS; i++) {
            nextRound();
        }
        List<Map<ConversationRef, List<RunningTask>>> kept = published();
        nextRound();

        // then
        assertThat(kept).containsExactly(Map.of(REF1, List.of(REVIEW)));
        assertThat(published()).containsExactly(Map.of(REF1, List.of(REVIEW)), Map.of());
    }

    @Test
    @DisplayName("일을 읽는 중에 확인이 두 번 오면 마지막 확인의 대상만 이어서 읽는다")
    void readsOnlyLatestWaitingRequest() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        source.tasks(C1, List.of(REVIEW));
        imported();
        sessionStarted();
        int before = source.taskQueries().size();
        java.util.concurrent.atomic.AtomicBoolean nested = new java.util.concurrent.atomic.AtomicBoolean();
        source.beforeTasks(() -> {
            if (nested.compareAndSet(false, true)) {
                scheduler.advance(RunningConversationWatcher.INTERVAL);
                io.runNext();
                processes.running(UBUNTU, 200, "888");
                scheduler.advance(RunningConversationWatcher.INTERVAL);
                io.runNext();
            }
        });

        // when
        nextRound();

        // then
        List<ConversationProcess> asked = source.taskQueries();
        assertThat(asked.subList(before, asked.size()))
                .extracting(ConversationProcess::id)
                .containsExactly(C1, C1, C2);
    }

    @Test
    @DisplayName("멈춘 뒤에는 일을 알리지 않는다(앱 종료)")
    void silentAfterStop() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        imported();
        sessionStarted();
        watcher.stop();

        // when
        source.tasks(C1, List.of(REVIEW));
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        settle();

        // then
        assertThat(published()).isEmpty();
    }
}
