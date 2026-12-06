package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.UsageReport;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.FakeScheduler;
import tanager.application.port.out.HomeError;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.ModeKeepingReplace;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.ProviderPaths;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.QueuedUiDispatcher;
import tanager.application.port.out.ScriptedUsageSource;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.UsageError;
import tanager.application.port.out.UsageLink;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.application.port.out.UsageSource;
import tanager.application.state.AppState;
import tanager.application.state.FakeClock;
import tanager.application.state.ManualExecutor;
import tanager.application.state.SettingsLoaded;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.monitor.UsageLevel;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.LiveSessions;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.TerminalSession;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolUsage;
import tanager.domain.toolkit.UsageLimit;

/** 사용률 읽기의 계기 · 고르기 · 남기기(FR-TK-11, #326). */
class UsageWatcherTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ProviderId CLAUDE = new ProviderId("claude-code");
    private static final Instant T0 = Instant.parse("2026-12-02T00:00:00Z");

    private final ManualExecutor actorExecutor = new ManualExecutor();
    private final ManualExecutor io = new ManualExecutor();
    private final FakeScheduler scheduler = new FakeScheduler();
    private final FakeClock clock = new FakeClock(T0);
    private final QueuedUiDispatcher ui = new QueuedUiDispatcher();
    private final FakeHostFiles hostFiles = new FakeHostFiles()
            .withHome(WIN, path(WIN, "C:\\Users\\user"))
            .withHome(UBUNTU, path(UBUNTU, "/home/user"))
            .withVariable(UBUNTU, "USAGE_DIR", "/data")
            .withVariable(UBUNTU, "OTHER", "x");
    private final ScriptedUsageSource source = new ScriptedUsageSource(CLAUDE);
    private final StateActor actor =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), actorExecutor);
    private final UsageWatcher watcher = new UsageWatcher(actor, List.of(source), hostFiles, scheduler, io, clock, ui);
    private final List<UsageReport> reports = new ArrayList<>();

    private static WorkspacePath path(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    private static ToolUsage usage(ShellEnvironment env, Instant at, double ratio) {
        return new ToolUsage(
                CLAUDE, env, at, List.of(new UsageLimit(UsageLimit.Window.FIVE_HOUR, ratio, Optional.empty())));
    }

    private void settle() {
        while (actorExecutor.pending() > 0 || io.pending() > 0 || ui.pending() > 0) {
            actorExecutor.runAll();
            io.runAll();
            ui.runAll();
        }
    }

    private void advance(Duration time) {
        clock.advance(time);
        scheduler.advance(time);
        settle();
    }

    private void settings(ToolkitConfig toolkit) {
        AppConfig d = AppConfig.defaults();
        actor.submit(new SettingsLoaded(new LoadedConfig(
                new AppConfig(
                        d.defaultProfile(),
                        d.profiles(),
                        d.openPlacement(),
                        d.appearance(),
                        d.terminal(),
                        d.history(),
                        d.monitor(),
                        d.keys(),
                        toolkit),
                List.of())));
        settle();
    }

    private void detected(ShellEnvironment... envs) {
        actor.submit(current -> new Transition<>(
                current.withEnvironments(List.of(envs)),
                List.of(new AppEvent.EnvironmentsChanged(List.of(envs))),
                true));
        settle();
    }

    private void ubuntuSession() {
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
        actor.submit(current -> {
            LiveSessions next = current.sessions().launched(new PaneId("p1"), running);
            return new Transition<>(current.withSessions(next), List.of(new AppEvent.SessionsChanged(next)), true);
        });
        settle();
    }

    private void ready() {
        settings(ToolkitConfig.defaults());
        detected(WIN, UBUNTU);
        watcher.subscribe(reports::add);
        settle();
    }

    private UsageReport last() {
        return reports.getLast();
    }

    @Test
    @DisplayName("구독하면 바로 읽고, 그 뒤 주기마다 다시 읽는다. 구독을 끊으면 읽지 않는다")
    void pollsWhileSubscribed() {
        // given
        source.answer(WIN, Result.ok(usage(WIN, T0, 0.1)));
        settings(ToolkitConfig.defaults());
        detected(WIN);
        assertThat(source.queries()).isEmpty();

        // when
        Subscription subscription = watcher.subscribe(reports::add);
        settle();

        // then
        assertThat(last().shown()).contains(usage(WIN, T0, 0.1));

        // when
        source.answer(WIN, Result.ok(usage(WIN, T0.plusSeconds(5), 0.8)));
        advance(UsageWatcher.INTERVAL);

        // then
        assertThat(last().level(clock.instant())).contains(UsageLevel.HIGH);

        // when
        subscription.cancel();
        int before = source.queries().size();
        advance(UsageWatcher.INTERVAL.multipliedBy(3));

        // then
        assertThat(source.queries()).hasSize(before);
        assertThat(scheduler.pendingCount()).isZero();
    }

    @Test
    @DisplayName("WSL 은 실행 중 세션이 있을 때만 읽고, 여러 환경이면 가장 최근에 남긴 값을 보인다")
    void picksNewestAndDoesNotWakeWsl() {
        // given
        source.answer(WIN, Result.ok(usage(WIN, T0.minusSeconds(60), 0.9)));
        source.answer(UBUNTU, Result.ok(usage(UBUNTU, T0, 0.2)));

        // when
        ready();

        // then
        assertThat(hostFiles.homeRequests()).containsOnly(WIN);
        assertThat(last().shown().orElseThrow().env()).isEqualTo(WIN);

        // when
        ubuntuSession();

        // then
        assertThat(last().shown().orElseThrow().env()).isEqualTo(UBUNTU);
        ProviderQuery query = source.queries().getLast();
        assertThat(query.env()).isEqualTo(UBUNTU);
        assertThat(query.variables()).isEqualTo(Map.of("USAGE_DIR", "/data"));
    }

    @Test
    @DisplayName("새 대화가 사용률 없이 덮어쓰거나 쓰는 중이면 앞 값을 두고, 파일이 사라지면 지운다")
    void keepsLastGoodValue() {
        // given
        source.answer(WIN, Result.ok(usage(WIN, T0, 0.3)));
        ready();

        // when · then
        for (UsageError transientError : List.of(UsageError.NO_LIMITS, UsageError.UNREADABLE)) {
            source.answer(WIN, Result.err(transientError));
            advance(UsageWatcher.INTERVAL);
            assertThat(last().shown()).contains(usage(WIN, T0, 0.3));
        }
        source.answer(WIN, Result.err(UsageError.NOT_CONNECTED));
        advance(UsageWatcher.INTERVAL);
        assertThat(last()).isEqualTo(UsageReport.none());
        assertThat(last().level(clock.instant())).isEmpty();
    }

    @Test
    @DisplayName("refresh 는 주기를 기다리지 않고 읽고 보고한 뒤 끝난다. 읽는 중이면 같이 끝난다")
    void refreshReadsNow() {
        // given
        ready();
        source.answer(WIN, Result.ok(usage(WIN, T0, 0.6)));

        // when
        var first = watcher.refresh().toCompletableFuture();
        var second = watcher.refresh().toCompletableFuture();

        // then
        assertThat(first).isNotDone();
        settle();
        assertThat(first).isCompleted();
        assertThat(second).isCompleted();
        assertThat(last().shown()).contains(usage(WIN, T0, 0.6));
        // 주기 예약은 하나뿐이다
        assertThat(scheduler.pendingCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("설정 toolkit.providers 에 없는 도구는 읽지 않고 보이던 값도 지운다. usageFile 을 바꾸면 바로 새 위치로 읽는다")
    void followsSettings() {
        // given
        source.answer(WIN, Result.ok(usage(WIN, T0, 0.6)));
        ready();

        // when
        Map<String, PathSetting> own = Map.of("usageFile", new PathSetting.Single("C:\\work\\usage.json"));
        settings(new ToolkitConfig(List.of(), true, Map.of(CLAUDE, new ProviderPaths(own, Map.of()))));

        // then
        assertThat(source.queries().getLast().paths()).isEqualTo(own);

        // when
        settings(new ToolkitConfig(List.of("other"), true));

        // then
        assertThat(last()).isEqualTo(UsageReport.none());
    }

    @Test
    @DisplayName("홈을 모르면 1분 동안 다시 묻지 않는다 — 주기마다 외부 명령을 띄우지 않게. refresh 는 바로 묻는다")
    void backsOffUnknownHome() {
        // given
        hostFiles.withHomeError(new HomeError.TimedOut(WIN));

        // when
        ready();
        int asked = hostFiles.homeRequests().size();
        advance(UsageWatcher.INTERVAL);
        advance(UsageWatcher.INTERVAL);

        // then
        assertThat(hostFiles.homeRequests()).hasSize(asked);

        // when
        watcher.refresh();
        settle();

        // then
        assertThat(hostFiles.homeRequests()).hasSize(asked + 1);
        advance(UsageWatcher.HOME_RETRY);
        assertThat(hostFiles.homeRequests()).hasSize(asked + 2);
    }

    @Test
    @DisplayName("연결 방법은 지금 읽는 환경마다 만든다")
    void setupsForReadableEnvironments() {
        // given
        ready();
        ubuntuSession();

        // when
        var setups = watcher.setups().toCompletableFuture();
        settle();

        // then
        assertThat(setups.join()).extracting(UsageSetup::env).containsExactly(WIN, UBUNTU);
    }

    // ---- 자동 연결(#390) ----

    private static ToolkitConfig autoConnect(boolean on) {
        return new ToolkitConfig(List.of(), true, Map.of(), true, on);
    }

    @Test
    @DisplayName("자동 연결이 켜져 있으면 읽기 전에 환경마다 한 번 연결하고, 방금 연결한 것을 그 보고에서 한 번 알린다")
    void connectsOncePerEnvironment() {
        // given · when
        settings(autoConnect(true));
        detected(WIN);
        watcher.subscribe(reports::add);
        settle();

        // then
        assertThat(source.connected()).containsExactly(WIN);
        assertThat(last().linked()).containsExactly(new UsageLink(WIN, UsageLinkState.CONNECTED, true));

        // when — 주기 · 다시 읽기 · 창 활성화
        advance(UsageWatcher.INTERVAL);
        watcher.refresh();
        settle();

        // then — 다시 연결하지 않고 다시 알리지 않는다
        assertThat(source.connected()).containsExactly(WIN);
        assertThat(last().linked()).isEmpty();
    }

    @Test
    @DisplayName("이미 연결된 환경은 알리지 않는다 — 파일을 바꾸지 않은 연결됨")
    void alreadyConnectedIsQuiet() {
        // given
        source.linkState(WIN, UsageLinkState.CONNECTED);

        // when
        settings(autoConnect(true));
        detected(WIN);
        watcher.subscribe(reports::add);
        settle();

        // then
        assertThat(source.connected()).containsExactly(WIN);
        assertThat(reports).allSatisfy(report -> assertThat(report.linked()).isEmpty());
    }

    @Test
    @DisplayName("자동 연결을 끄면 연결하지 않는다. 다시 켜면 그때 연결한다")
    void offDoesNotConnect() {
        // given · when
        settings(autoConnect(false));
        detected(WIN);
        watcher.subscribe(reports::add);
        settle();
        advance(UsageWatcher.INTERVAL);

        // then
        assertThat(source.connected()).isEmpty();
        assertThat(source.queries()).isNotEmpty();

        // when
        settings(autoConnect(true));

        // then
        assertThat(source.connected()).containsExactly(WIN);
    }

    @Test
    @DisplayName("WSL 배포판은 그 배포판의 창이 처음 열릴 때 연결한다 — 그 전에는 건드리지 않는다(VM 을 깨우지 않는다)")
    void connectsWslWhenItsFirstPaneOpens() {
        // given
        ready();
        assertThat(source.connected()).containsExactly(WIN);

        // when
        ubuntuSession();

        // then
        assertThat(source.connected()).containsExactly(WIN, UBUNTU);
        assertThat(last().linked()).containsExactly(new UsageLink(UBUNTU, UsageLinkState.CONNECTED, true));
    }

    @Test
    @DisplayName("설정 파일이 깨졌으면 한 번만 알린다 — 느린 주기로 다시 판정해도 같은 상태면 다시 알리지 않는다. 안내만 할 경우는 알리지 않는다")
    void announcesProblemsOnce() {
        // given
        source.linkState(WIN, UsageLinkState.BROKEN_SETTINGS);
        source.linkState(UBUNTU, UsageLinkState.INLINE_COMMAND);

        // when
        ready();
        ubuntuSession();
        advance(UsageWatcher.INTERVAL);
        advance(UsageWatcher.LINK_RETRY);

        // then
        assertThat(source.connected()).containsExactly(WIN, UBUNTU, WIN, UBUNTU);
        assertThat(reports)
                .flatExtracting(UsageReport::linked)
                .containsExactly(UsageLink.of(WIN, UsageLinkState.BROKEN_SETTINGS));
    }

    @Test
    @DisplayName("안내 상태는 느린 주기(LINK_RETRY)마다 다시 판정한다 — 사용자가 고치면 그때 연결하고 알린다. 그 사이 주기에는 다시 하지 않는다")
    void reconnectsAfterFix() {
        // given
        source.linkState(WIN, UsageLinkState.BROKEN_SETTINGS);
        settings(autoConnect(true));
        detected(WIN);
        watcher.subscribe(reports::add);
        settle();

        // when
        source.linkState(WIN, UsageLinkState.NOT_CONNECTED);
        advance(UsageWatcher.INTERVAL);
        int beforeRetry = source.connected().size();
        advance(UsageWatcher.LINK_RETRY);

        // then
        assertThat(beforeRetry).isEqualTo(1);
        assertThat(reports)
                .flatExtracting(UsageReport::linked)
                .containsExactly(
                        UsageLink.of(WIN, UsageLinkState.BROKEN_SETTINGS),
                        new UsageLink(WIN, UsageLinkState.CONNECTED, true));
    }

    @Test
    @DisplayName("연결 방법 창을 열면 안내 상태를 지금 다시 본다 — 고쳤으면 '아직'으로 보이고 다음 주기에 연결한다")
    void setupsRecheckGuides() {
        // given
        source.linkState(WIN, UsageLinkState.INLINE_COMMAND);
        settings(autoConnect(true));
        detected(WIN);
        watcher.subscribe(reports::add);
        settle();
        source.linkState(WIN, UsageLinkState.NOT_CONNECTED);

        // when
        var setups = watcher.setups().toCompletableFuture();
        settle();
        advance(UsageWatcher.INTERVAL);

        // then
        assertThat(setups.join()).extracting(UsageSetup::link).containsExactly(UsageLinkState.NOT_CONNECTED);
        assertThat(source.connected()).containsExactly(WIN, WIN);
        assertThat(last().linked()).containsExactly(new UsageLink(WIN, UsageLinkState.CONNECTED, true));
    }

    @Test
    @DisplayName("쓰기에 실패한 환경은 앱 실행 동안 다시 쓰지 않는다 — 실패를 되풀이하지 않게")
    void failureIsNotRetried() {
        // given
        source.connectAnswer(WIN, UsageLinkState.FAILED);
        settings(autoConnect(true));
        detected(WIN);
        watcher.subscribe(reports::add);
        settle();

        // when
        advance(UsageWatcher.LINK_RETRY);
        advance(UsageWatcher.LINK_RETRY);

        // then
        assertThat(source.connected()).containsExactly(WIN);
        assertThat(reports)
                .flatExtracting(UsageReport::linked)
                .containsExactly(UsageLink.of(WIN, UsageLinkState.FAILED));
    }

    @Test
    @DisplayName("고치는 사이 다른 프로그램이 파일을 바꿨으면(BUSY) 다음 주기에 다시 한다")
    void retriesWhenBusy() {
        // given
        source.connectAnswer(WIN, UsageLinkState.BUSY);
        settings(autoConnect(true));
        detected(WIN);
        watcher.subscribe(reports::add);
        settle();
        assertThat(reports).flatExtracting(UsageReport::linked).isEmpty();

        // when
        source.connectAnswer(WIN, UsageLinkState.CONNECTED);
        advance(UsageWatcher.INTERVAL);
        advance(UsageWatcher.INTERVAL);

        // then
        assertThat(source.connected()).containsExactly(WIN, WIN);
    }

    @Test
    @DisplayName("공급자가 연결하다 예외를 던지면 쓰기 실패로 알리고 읽기는 계속한다")
    void connectExceptionIsFailure() {
        // given
        source.answer(WIN, Result.ok(usage(WIN, T0, 0.4)));
        UsageSource throwing = new UsageSource() {
            @Override
            public ProviderId id() {
                return CLAUDE;
            }

            @Override
            public boolean supports(ShellEnvironment env) {
                return true;
            }

            @Override
            public Result<ToolUsage, UsageError> read(ProviderQuery query) {
                return source.read(query);
            }

            @Override
            public List<UsageSetup> setup(ProviderQuery query) {
                return List.of();
            }

            @Override
            public UsageLink connect(ProviderQuery query) {
                throw new IllegalStateException("버그");
            }
        };
        UsageWatcher other = new UsageWatcher(actor, List.of(throwing), hostFiles, scheduler, io, clock, ui);
        settings(autoConnect(true));
        detected(WIN);

        // when
        other.subscribe(reports::add);
        settle();

        // then
        assertThat(last().linked()).containsExactly(UsageLink.of(WIN, UsageLinkState.FAILED));
        assertThat(last().shown()).contains(usage(WIN, T0, 0.4));
    }

    @Test
    @DisplayName("연결 방법 창은 환경마다 지금 연결 상태를 같이 받는다 — 꺼져 있으면 OFF, 앞서 쓰지 못했으면 그 이유")
    void setupsCarryLinkState() {
        // given
        source.linkState(UBUNTU, UsageLinkState.INLINE_COMMAND);
        source.connectAnswer(WIN, UsageLinkState.FAILED);
        ready();
        ubuntuSession();

        // when
        var setups = watcher.setups().toCompletableFuture();
        settle();

        // then
        assertThat(setups.join())
                .extracting(UsageSetup::env, UsageSetup::link)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(WIN, UsageLinkState.FAILED),
                        org.assertj.core.groups.Tuple.tuple(UBUNTU, UsageLinkState.INLINE_COMMAND));

        // when
        settings(autoConnect(false));
        source.linkState(WIN, UsageLinkState.NOT_CONNECTED);
        var off = watcher.setups().toCompletableFuture();
        settle();

        // then
        assertThat(off.join()).extracting(UsageSetup::link).first().isEqualTo(UsageLinkState.OFF);
    }

    @Test
    @DisplayName("공급자가 받는 쿼리에는 플랫폼의 '그 환경 안에서 권한을 지키며 바꾸기'가 들어 있다(#390)")
    void queryCarriesModeKeepingReplace() {
        // given
        ModeKeepingReplace inside = new ModeKeepingReplace() {
            @Override
            public boolean handles(WorkspacePath target) {
                return true;
            }

            @Override
            public Outcome replace(WorkspacePath target, WorkspacePath temp, WorkspacePath original) {
                return Outcome.REPLACED;
            }
        };
        hostFiles.withModeKeepingReplace(inside);

        // when
        ready();

        // then
        assertThat(source.queries())
                .isNotEmpty()
                .allSatisfy(query -> assertThat(query.replace()).isSameAs(inside));
    }
}
