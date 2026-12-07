package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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

/** 지금 이 앱의 창에서 실행 중인 대화 찾기(#322). 시간 · 실행은 손으로 진행한다. */
class RunningConversationWatcherTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath HOME =
            WorkspacePath.of(UBUNTU, "/home/me").value().orElseThrow();
    private static final ImportOrigin ORIGIN = new ImportOrigin(VisitSource.CLAUDE_CODE, UBUNTU);
    private static final ConversationId C1 = new ConversationId("c1");
    private static final ConversationId C2 = new ConversationId("c2");
    private static final ConversationRef REF1 = new ConversationRef(VisitSource.CLAUDE_CODE, C1);
    private static final PaneId P1 = new PaneId("p1");

    private final ManualExecutor actorExecutor = new ManualExecutor();
    private final ManualExecutor io = new ManualExecutor();
    private final FakeScheduler scheduler = new FakeScheduler();
    private final FakeHostFiles hostFiles = new FakeHostFiles().withHome(UBUNTU, HOME);
    private final FakeAppProcesses processes = new FakeAppProcesses();
    private final ScriptedConversationSource source = new ScriptedConversationSource(VisitSource.CLAUDE_CODE)
            .processes(
                    UBUNTU, List.of(new ConversationProcess(C1, 100, "777"), new ConversationProcess(C2, 200, "888")));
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
        sessionStarted(P1);
    }

    private void sessionStarted(PaneId pane) {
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
        changeSessions(actor.snapshot().sessions().launched(pane, running));
    }

    private void changeSessions(LiveSessions next) {
        actor.submit(current ->
                new Transition<>(current.withSessions(next), List.of(new AppEvent.SessionsChanged(next)), true));
        settle();
    }

    private long changes() {
        return events.stream()
                .filter(AppEvent.RunningConversationsChanged.class::isInstance)
                .count();
    }

    @Test
    @DisplayName("창에서 도는 프로세스의 대화만 실행 중이다 — 다른 터미널의 대화(c2)는 아니다")
    void onlyConversationsInPanes() {
        // given
        processes.running(UBUNTU, 100, "777");

        // when
        imported();
        sessionStarted();

        // then
        assertThat(actor.snapshot().running()).containsExactly(REF1);
        assertThat(events).contains(new AppEvent.RunningConversationsChanged(Set.of(REF1)));
    }

    @Test
    @DisplayName("그 환경에 실행 중 세션이 없으면 홈도 묻지 않고 기록도 읽지 않으며 예약도 없다(VM 을 깨우지 않는다)")
    void doesNothingWithoutSession() {
        // when
        imported();

        // then
        assertThat(hostFiles.homeRequests()).isEmpty();
        assertThat(source.processQueries()).isEmpty();
        assertThat(scheduler.pendingCount()).isZero();
    }

    @Test
    @DisplayName("가져온 대화가 없는 환경은 보지 않는다 — 점을 찍을 줄이 없고 홈을 새로 묻지 않게")
    void doesNothingWithoutConversations() {
        // when
        sessionStarted();

        // then
        assertThat(hostFiles.homeRequests()).isEmpty();
        assertThat(processes.asked()).isEmpty();
    }

    @Test
    @DisplayName("5초마다 다시 확인해 프로세스가 끝나면 점을 지우고, 바뀌지 않으면 알리지 않는다")
    void pollsWhileSessionRuns() {
        // given
        processes.running(UBUNTU, 100, "777");
        imported();
        sessionStarted();
        assertThat(changes()).isEqualTo(1);

        // when
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        settle();

        // then
        assertThat(changes()).isEqualTo(1);

        // when
        processes.allExited();
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        settle();

        // then
        assertThat(actor.snapshot().running()).isEmpty();
        assertThat(changes()).isEqualTo(2);
        assertThat(scheduler.untilNext()).contains(RunningConversationWatcher.INTERVAL);
    }

    @Test
    @DisplayName("마지막 세션이 끝나면 점을 지우고 더는 확인하지 않는다")
    void stopsAfterLastSession() {
        // given
        processes.running(UBUNTU, 100, "777");
        imported();
        sessionStarted();

        // when
        changeSessions(actor.snapshot().sessions().removed(P1));

        // then
        assertThat(actor.snapshot().running()).isEmpty();
        assertThat(scheduler.pendingCount()).isZero();
    }

    @Test
    @DisplayName("같은 배포판의 창 하나가 끝나면 바로 읽지 않고 다음 주기에 확인한다 — 닫히는 WSL 을 깨우지 않는다(#360)")
    void doesNotReadAtOnceWhenOneOfTwoEnds() {
        // given
        PaneId p2 = new PaneId("p2");
        imported();
        sessionStarted(P1);
        sessionStarted(p2);
        int before = source.processQueries().size();

        // when
        changeSessions(actor.snapshot().sessions().removed(P1));

        // then
        assertThat(source.processQueries()).hasSize(before);

        // when
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        settle();

        // then
        assertThat(source.processQueries()).hasSize(before + 1);
    }

    @Test
    @DisplayName("확인하는 동안 온 계기는 겹치지 않고 끝난 뒤 한 번 더 확인한다")
    void coalescesWhileChecking() {
        // given
        imported();
        sessionStarted();
        int before = source.processQueries().size();
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        assertThat(io.pending()).isEqualTo(1);

        // when
        actor.submit(current ->
                new Transition<>(current, List.of(new AppEvent.ConversationsChanged(current.conversations())), true));
        actor.submit(current ->
                new Transition<>(current, List.of(new AppEvent.ConversationsChanged(current.conversations())), true));
        actorExecutor.runAll();

        // then
        assertThat(io.pending()).isEqualTo(1);
        settle();
        assertThat(source.processQueries()).hasSize(before + 2);
        assertThat(scheduler.pendingCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("공급자가 예외를 던져도 다음 주기에 다시 확인한다")
    void survivesSourceFailure() {
        // given
        processes.running(UBUNTU, 100, "777");
        imported();
        source.failProcessesWith(Optional.of(new IllegalStateException("버그")));
        sessionStarted();
        assertThat(actor.snapshot().running()).isEmpty();

        // when
        source.failProcessesWith(Optional.empty());
        scheduler.advance(Duration.ofSeconds(5));
        settle();

        // then
        assertThat(actor.snapshot().running()).containsExactly(REF1);
    }

    @Test
    @DisplayName("창 p1 의 셸에서 도는 대화는 p1 의 대화로 기록하고 알린다(#386)")
    void recordsConversationOfPane() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);

        // when
        imported();
        sessionStarted();

        // then
        assertThat(actor.snapshot().running()).containsExactly(REF1);
        assertThat(actor.snapshot().paneConversations().byPane()).isEqualTo(Map.of(P1, REF1));
        assertThat(events).contains(new AppEvent.PaneConversationsChanged(Map.of(P1, REF1)));
    }

    @Test
    @DisplayName("대화가 끝나면 연달아 두 번 안 보인 뒤에 창의 대화를 지운다(#386)")
    void forgetsPaneConversationAfterTwoChecks() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        imported();
        sessionStarted();
        processes.allExited();

        // when
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        settle();

        // then
        assertThat(actor.snapshot().paneConversations().byPane()).isEqualTo(Map.of(P1, REF1));

        // when
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        settle();

        // then
        assertThat(actor.snapshot().paneConversations().byPane()).isEmpty();
        assertThat(events).contains(new AppEvent.PaneConversationsChanged(Map.of()));
    }

    @Test
    @DisplayName("창을 모르는 플랫폼이면 실행 중 표시만 하고 창의 대화는 없다")
    void runningWithoutPane() {
        // given
        processes.running(UBUNTU, 100, "777");

        // when
        imported();
        sessionStarted();

        // then
        assertThat(actor.snapshot().running()).containsExactly(REF1);
        assertThat(actor.snapshot().paneConversations().byPane()).isEmpty();
    }

    @Test
    @DisplayName("stop 뒤에는 확인하지 않고 예약도 없다 — 앱을 끄는 중 셸이 끝나도 창의 대화를 지우지 않는다(#386)")
    void stopFreezes() {
        // given
        processes.inPane(UBUNTU, 100, "777", P1);
        imported();
        sessionStarted();
        int asked = processes.asked().size();

        // when
        watcher.stop();
        processes.allExited();
        scheduler.advance(RunningConversationWatcher.INTERVAL);
        changeSessions(actor.snapshot().sessions().exited(P1, 0));
        scheduler.advance(RunningConversationWatcher.INTERVAL.multipliedBy(3));
        settle();

        // then
        assertThat(actor.snapshot().paneConversations().byPane()).isEqualTo(Map.of(P1, REF1));
        assertThat(scheduler.pendingCount()).isZero();
        assertThat(source.processQueries()).hasSize(1);
        assertThat(processes.asked()).hasSize(asked);
    }
}
