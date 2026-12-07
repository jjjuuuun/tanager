package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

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
import tanager.application.port.out.DirectUiDispatcher;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.FakeScheduler;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.QueuedUiDispatcher;
import tanager.application.port.out.ScriptedConversationSource;
import tanager.application.port.out.Subscription;
import tanager.application.state.AppState;
import tanager.application.state.ManualExecutor;
import tanager.application.state.SettingsLoaded;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.HistoryPolicy;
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
import tanager.domain.toolkit.ContextUsage;
import tanager.domain.workspace.PaneConversations;

/**
 * 창 머리줄의 컨텍스트 사용률(#376) — 창에서 실행 중인 대화(초록 점 · 창별 대화)의 값만 읽어 보낸다. 이슈의 인수 조건(값이 있음 · 없음 · 대화가 끝남)을
 * 본다. 시간 · 실행은 손으로 진행한다.
 */
class ContextUsageWatcherTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath HOME =
            WorkspacePath.of(UBUNTU, "/home/me").value().orElseThrow();
    private static final ConversationId C1 = new ConversationId("c1");
    private static final ConversationId C2 = new ConversationId("c2");
    private static final ConversationRef REF1 = new ConversationRef(VisitSource.CLAUDE_CODE, C1);
    private static final ConversationRef REF2 = new ConversationRef(VisitSource.CLAUDE_CODE, C2);
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final ContextUsage HALF = ContextUsage.ofPercent(45);

    private final ManualExecutor actorExecutor = new ManualExecutor();
    private final ManualExecutor io = new ManualExecutor();
    private final FakeScheduler scheduler = new FakeScheduler();
    private final FakeHostFiles hostFiles = new FakeHostFiles().withHome(UBUNTU, HOME);
    private final DirectUiDispatcher ui = new DirectUiDispatcher();
    private final ScriptedConversationSource source = new ScriptedConversationSource(VisitSource.CLAUDE_CODE);
    private final StateActor actor =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), actorExecutor);
    private final List<Map<PaneId, ContextUsage>> received = Collections.synchronizedList(new ArrayList<>());

    private ContextUsageWatcher watcher;

    @BeforeEach
    void start() {
        watcher = new ContextUsageWatcher(actor, List.of(source), hostFiles, scheduler, io, ui);
        actor.submit(new SettingsLoaded(new LoadedConfig(AppConfig.defaults(), List.of())));
        settle();
    }

    private void settle() {
        while (actorExecutor.pending() > 0 || io.pending() > 0) {
            actorExecutor.runAll();
            io.runAll();
        }
    }

    private Subscription subscribe() {
        Subscription subscription = watcher.subscribe(received::add);
        settle();
        return subscription;
    }

    private Map<PaneId, ContextUsage> last() {
        assertThat(received).isNotEmpty();
        return received.getLast();
    }

    private static TerminalSession running() {
        ShellProfile bash = new ShellProfile(
                new ProfileId("wsl:Ubuntu"),
                "Ubuntu",
                ShellKind.BASH,
                UBUNTU,
                new LaunchTemplate("wsl.exe", List.of()),
                IntegrationMode.OSC7);
        return TerminalSession.start(bash, new WorkingDir.Home())
                .value()
                .orElseThrow()
                .launched(10)
                .value()
                .orElseThrow();
    }

    private void sessionsStarted(PaneId... panes) {
        LiveSessions next = actor.snapshot().sessions();
        for (PaneId pane : panes) {
            next = next.launched(pane, running());
        }
        LiveSessions sessions = next;
        actor.submit(current -> new Transition<>(
                current.withSessions(sessions), List.of(new AppEvent.SessionsChanged(sessions)), true));
        settle();
    }

    /** 초록 점 확인이 {@code panes} 의 창에서 그 대화가 돈다고 알렸다. */
    private void runningIn(Map<PaneId, ConversationRef> panes) {
        Set<ConversationRef> running = Set.copyOf(panes.values());
        PaneConversations byPane = PaneConversations.empty().observe(panes.keySet(), panes);
        actor.submit(current -> new Transition<>(
                current.withRunning(running).withPaneConversations(byPane),
                List.of(
                        new AppEvent.RunningConversationsChanged(running),
                        new AppEvent.PaneConversationsChanged(byPane.byPane())),
                true));
        settle();
    }

    @Test
    @DisplayName("창 A 에서 대화 S 가 돌고 파일에 S 의 45% 가 있으면 A 에 45% 를 보낸다")
    void showsValueOfConversationRunningInPane() {
        // given
        source.context(UBUNTU, C1, HALF);
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));

        // when
        subscribe();

        // then
        assertThat(last()).isEqualTo(Map.of(P1, HALF));
        assertThat(source.contextReads()).containsExactly(C1);
    }

    @Test
    @DisplayName("파일에 S 의 값이 없으면 A 에는 아무것도 없다")
    void nothingWithoutValue() {
        // given
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));

        // when
        subscribe();

        // then
        assertThat(last()).isEmpty();
    }

    @Test
    @DisplayName("두 창의 두 대화는 각자의 값이다 — 섞이지 않는다")
    void eachPaneItsOwnConversation() {
        // given
        source.context(UBUNTU, C1, HALF).context(UBUNTU, C2, ContextUsage.ofPercent(91));
        sessionsStarted(P1, P2);
        runningIn(Map.of(P1, REF1, P2, REF2));

        // when
        subscribe();

        // then
        assertThat(last()).isEqualTo(Map.of(P1, HALF, P2, ContextUsage.ofPercent(91)));
    }

    @Test
    @DisplayName("대화가 끝나면(초록 점이 꺼짐) 파일이 남아 있어도 표시를 지운다 — 파일을 다시 읽기 전에 바로")
    void clearsWhenConversationEnds() {
        // given
        source.context(UBUNTU, C1, HALF);
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));
        subscribe();
        int reads = source.contextReads().size();

        // when — 끝난 대화는 실행 중 집합에서 빠진다(창별 대화는 한 번 더 남아 있어도)
        actor.submit(current -> new Transition<>(
                current.withRunning(Set.of()), List.of(new AppEvent.RunningConversationsChanged(Set.of())), true));
        settle();

        // then
        assertThat(last()).isEmpty();
        assertThat(source.contextReads()).hasSize(reads);
    }

    @Test
    @DisplayName("창의 셸이 끝나거나 창이 닫히면 다시 읽기 전에 바로 지운다")
    void clearsWhenShellGoes() {
        // given
        source.context(UBUNTU, C1, HALF);
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));
        subscribe();
        int reads = source.contextReads().size();

        // when — 창이 닫혀 세션이 빠졌다
        LiveSessions gone = actor.snapshot().sessions().removed(P1);
        actor.submit(current ->
                new Transition<>(current.withSessions(gone), List.of(new AppEvent.SessionsChanged(gone)), true));
        actorExecutor.runAll();

        // then
        assertThat(last()).isEmpty();
        assertThat(source.contextReads()).hasSize(reads);
    }

    @Test
    @DisplayName("창의 대화가 바뀌면(/clear · 새 claude) 옛 대화의 값은 새 값을 읽기 전에 바로 지운다")
    void clearsWhenPaneSwitchesConversation() {
        // given
        source.context(UBUNTU, C1, HALF).context(UBUNTU, C2, ContextUsage.ofPercent(80));
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));
        subscribe();

        // when — 이벤트만 처리하고 읽기는 아직
        Set<ConversationRef> running = Set.of(REF2);
        PaneConversations byPane = actor.snapshot().paneConversations().observe(Set.of(P1), Map.of(P1, REF2));
        actor.submit(current -> new Transition<>(
                current.withRunning(running).withPaneConversations(byPane),
                List.of(
                        new AppEvent.RunningConversationsChanged(running),
                        new AppEvent.PaneConversationsChanged(byPane.byPane())),
                true));
        actorExecutor.runAll();

        // then
        assertThat(last()).isEmpty();

        // when
        settle();

        // then
        assertThat(last()).isEqualTo(Map.of(P1, ContextUsage.ofPercent(80)));
    }

    @Test
    @DisplayName("화면 스레드가 늦게 돌아도 끝난 대화의 값이 마지막에 닿지 않는다 — 돌 때의 최신 값을 보낸다")
    void lateUiGetsLatest() {
        // given — 화면 스레드에 넘긴 일을 손으로 돌리는 감시자
        QueuedUiDispatcher late = new QueuedUiDispatcher();
        ContextUsageWatcher watcher = new ContextUsageWatcher(actor, List.of(source), hostFiles, scheduler, io, late);
        List<Map<PaneId, ContextUsage>> seen = new ArrayList<>();
        source.context(UBUNTU, C1, HALF);
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));
        watcher.subscribe(seen::add);
        settle();

        // when — 읽은 값(45%)을 화면에 넘긴 뒤, 화면이 돌기 전에 대화가 끝났다
        actor.submit(current -> new Transition<>(
                current.withRunning(Set.of()), List.of(new AppEvent.RunningConversationsChanged(Set.of())), true));
        settle();
        late.runAll();

        // then
        assertThat(seen).isNotEmpty().allSatisfy(value -> assertThat(value).isEmpty());
    }

    @Test
    @DisplayName("셸이 끝난 창 · 이어 열기를 기다리는(아직 claude 가 뜨지 않은) 창은 보이지 않는다")
    void onlyPanesWithLiveShellAndSettledConversation() {
        // given — P1 은 셸이 없고, P2 는 복원 때 심은 대화를 기다린다
        source.context(UBUNTU, C1, HALF).context(UBUNTU, C2, HALF);
        sessionsStarted(P2);
        PaneConversations seeded = PaneConversations.empty().seed(P1, REF1).seed(P2, REF2);
        actor.submit(current -> new Transition<>(
                current.withRunning(Set.of(REF1, REF2)).withPaneConversations(seeded),
                List.of(new AppEvent.PaneConversationsChanged(seeded.byPane())),
                true));
        settle();

        // when
        subscribe();

        // then
        assertThat(last()).isEmpty();
        assertThat(source.contextReads()).isEmpty();
    }

    @Test
    @DisplayName("대화가 도는 동안 주기마다 다시 읽고, 값이 바뀔 때만 보낸다")
    void rereadsPeriodicallyAndSendsChangesOnly() {
        // given
        source.context(UBUNTU, C1, HALF);
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));
        subscribe();
        int sent = received.size();

        // when — 같은 값
        scheduler.advance(ContextUsageWatcher.INTERVAL);
        settle();

        // then
        assertThat(received).hasSize(sent);
        assertThat(source.contextReads()).hasSize(2);

        // when — 값이 바뀜
        source.context(UBUNTU, C1, ContextUsage.ofPercent(80));
        scheduler.advance(ContextUsageWatcher.INTERVAL);
        settle();

        // then
        assertThat(last()).isEqualTo(Map.of(P1, ContextUsage.ofPercent(80)));
    }

    @Test
    @DisplayName("구독이 없으면 읽지 않고, 볼 창이 없으면 주기를 잡지 않는다")
    void idleWithoutSubscribersOrTargets() {
        // given
        source.context(UBUNTU, C1, HALF);
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));

        // then — 구독 전
        assertThat(source.contextReads()).isEmpty();

        // when
        Subscription subscription = subscribe();
        subscription.cancel();
        scheduler.advance(ContextUsageWatcher.INTERVAL);
        settle();

        // then — 끊은 뒤에는 다시 읽지 않는다
        assertThat(source.contextReads()).hasSize(1);
    }

    @Test
    @DisplayName("새 구독자는 지금 값을 바로 받는다")
    void newSubscriberGetsCurrentValue() {
        // given
        source.context(UBUNTU, C1, HALF);
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));
        subscribe();
        List<Map<PaneId, ContextUsage>> second = new ArrayList<>();

        // when
        watcher.subscribe(second::add);
        settle();

        // then
        assertThat(second).isNotEmpty();
        assertThat(second.getLast()).isEqualTo(Map.of(P1, HALF));
    }

    @Test
    @DisplayName("공급자가 예외를 던지면 그 창만 값이 없고 감시는 계속된다")
    void survivesProviderBug() {
        // given
        source.context(UBUNTU, C1, HALF).failContextWith(Optional.of(new IllegalStateException("버그")));
        sessionsStarted(P1);
        runningIn(Map.of(P1, REF1));

        // when
        subscribe();

        // then
        assertThat(last()).isEmpty();

        // when — 다음 주기에는 고쳐졌다
        source.failContextWith(Optional.empty());
        scheduler.advance(ContextUsageWatcher.INTERVAL);
        settle();

        // then
        assertThat(last()).isEqualTo(Map.of(P1, HALF));
    }
}
