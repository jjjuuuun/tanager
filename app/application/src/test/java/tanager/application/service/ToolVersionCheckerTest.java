package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.HomeError;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.ScriptedProgramRunner;
import tanager.application.port.out.ScriptedToolVersionSource;
import tanager.application.port.out.ShellHome;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.state.AppState;
import tanager.application.state.ManualExecutor;
import tanager.application.state.SettingsLoaded;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ShellEnvironment;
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
import tanager.domain.shared.Result;
import tanager.domain.toolkit.OutdatedTool;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolVersion;

/** 창이 열린 환경의 AI 도구 버전을 한 번 읽어 최소 버전과 비교한다(#392). */
class ToolVersionCheckerTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ProviderId CLAUDE = new ProviderId("claude-code");
    private static final ToolVersion MINIMUM = new ToolVersion(2, 1, 275);
    private static final ToolVersion OLD = new ToolVersion(2, 1, 200);

    private final ManualExecutor actorExecutor = new ManualExecutor();
    private final ManualExecutor io = new ManualExecutor();
    private final FakeHostFiles hostFiles = new FakeHostFiles()
            .withHome(WIN, path(WIN, "C:\\Users\\user"))
            .withHome(UBUNTU, path(UBUNTU, "/home/user"));
    private final ScriptedProgramRunner programs = new ScriptedProgramRunner();
    private final ScriptedToolVersionSource source = new ScriptedToolVersionSource(CLAUDE, MINIMUM);
    private final StateActor actor =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), actorExecutor);
    private final ToolVersionChecker checker = new ToolVersionChecker(actor, List.of(source), hostFiles, programs, io);
    private int nextPane = 1;

    private static WorkspacePath path(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    private void settle() {
        while (actorExecutor.pending() > 0 || io.pending() > 0) {
            actorExecutor.runAll();
            io.runAll();
        }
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

    // 그 환경에 실행 중인 창을 하나 연다
    private void window(ShellEnvironment env) {
        ShellProfile profile = new ShellProfile(
                new ProfileId(env instanceof ShellEnvironment.Wsl ? "wsl:Ubuntu" : "powershell"),
                "shell",
                env instanceof ShellEnvironment.Wsl ? ShellKind.BASH : ShellKind.WINDOWS_POWERSHELL,
                env,
                new LaunchTemplate("shell.exe", List.of()),
                IntegrationMode.OSC7);
        TerminalSession running = TerminalSession.start(profile, new WorkingDir.Home())
                .value()
                .orElseThrow()
                .launched(10)
                .value()
                .orElseThrow();
        PaneId pane = new PaneId("p" + nextPane++);
        actor.submit(current -> {
            LiveSessions next = current.sessions().launched(pane, running);
            return new Transition<>(current.withSessions(next), List.of(new AppEvent.SessionsChanged(next)), true);
        });
        settle();
    }

    private List<OutdatedTool> ask(ShellEnvironment env) {
        CompletionStage<List<OutdatedTool>> answer = checker.outdated(env);
        settle();
        CompletableFuture<List<OutdatedTool>> done = answer.toCompletableFuture();
        assertThat(done).isDone();
        return done.join();
    }

    @Test
    @DisplayName("창이 열린 환경의 버전이 최소보다 낮으면 필요한 버전과 지금 버전을 돌려준다")
    void outdated_lowerVersion_reported() {
        // given
        settings(ToolkitConfig.defaults());
        window(WIN);
        source.answer(WIN, Optional.of(OLD));

        // when
        List<OutdatedTool> outdated = ask(WIN);

        // then
        assertThat(outdated).containsExactly(new OutdatedTool(CLAUDE, WIN, MINIMUM, OLD));
        assertThat(source.queries()).singleElement().satisfies(query -> {
            assertThat(query.env()).isEqualTo(WIN);
            assertThat(query.home()).isEqualTo(path(WIN, "C:\\Users\\user"));
        });
    }

    @Test
    @DisplayName("최소 버전 이상이면 아무것도 없다")
    void outdated_recentVersion_nothing() {
        // given
        settings(ToolkitConfig.defaults());
        window(WIN);
        source.answer(WIN, Optional.of(new ToolVersion(2, 1, 337)));

        // when / then
        assertThat(ask(WIN)).isEmpty();
    }

    @Test
    @DisplayName("버전을 읽지 못하면 경고 없이 빈 목록")
    void outdated_unknownVersion_nothing() {
        // given
        settings(ToolkitConfig.defaults());
        window(WIN);

        // when / then
        assertThat(ask(WIN)).isEmpty();
        assertThat(source.queries()).hasSize(1);
    }

    @Test
    @DisplayName("창이 없는 WSL 배포판은 묻지 않는다 — 홈도 버전도")
    void outdated_distroWithoutWindow_neverAsks() {
        // given
        settings(ToolkitConfig.defaults());
        window(WIN);
        source.answer(UBUNTU, Optional.of(OLD));

        // when
        List<OutdatedTool> outdated = ask(UBUNTU);

        // then
        assertThat(outdated).isEmpty();
        assertThat(source.queries()).isEmpty();
        assertThat(hostFiles.homeRequests()).doesNotContain(UBUNTU);
    }

    @Test
    @DisplayName("창이 없는 Windows 도 묻지 않는다(창이 열린 환경만)")
    void outdated_windowsWithoutWindow_neverAsks() {
        // given
        settings(ToolkitConfig.defaults());
        window(UBUNTU);
        source.answer(WIN, Optional.of(OLD));

        // when / then
        assertThat(ask(WIN)).isEmpty();
        assertThat(source.queries()).isEmpty();
    }

    @Test
    @DisplayName("창이 나중에 열리면 그때 묻는다 — 창이 없을 때의 빈 답은 기억하지 않는다")
    void outdated_windowOpensLater_asksThen() {
        // given
        settings(ToolkitConfig.defaults());
        source.answer(UBUNTU, Optional.of(OLD));
        assertThat(ask(UBUNTU)).isEmpty();

        // when
        window(UBUNTU);
        List<OutdatedTool> outdated = ask(UBUNTU);

        // then
        assertThat(outdated).containsExactly(new OutdatedTool(CLAUDE, UBUNTU, MINIMUM, OLD));
        assertThat(source.queries()).hasSize(1);
    }

    @Test
    @DisplayName("한 환경은 앱 실행 동안 한 번만 읽는다 — 모름도 기억한다")
    void outdated_askedTwice_readsOnce() {
        // given
        settings(ToolkitConfig.defaults());
        window(WIN);
        window(UBUNTU);
        source.answer(WIN, Optional.of(OLD));

        // when
        List<OutdatedTool> first = ask(WIN);
        List<OutdatedTool> second = ask(WIN);
        ask(UBUNTU);
        ask(UBUNTU);

        // then
        assertThat(first).isEqualTo(second).hasSize(1);
        assertThat(source.queries()).extracting(q -> q.env()).containsExactly(WIN, UBUNTU);
    }

    @Test
    @DisplayName("읽는 중에 또 물으면 같은 읽기를 기다린다")
    void outdated_whileReading_sharesRead() {
        // given
        settings(ToolkitConfig.defaults());
        window(WIN);
        source.answer(WIN, Optional.of(OLD));

        // when
        CompletionStage<List<OutdatedTool>> first = checker.outdated(WIN);
        CompletionStage<List<OutdatedTool>> second = checker.outdated(WIN);
        settle();

        // then
        assertThat(first.toCompletableFuture().join()).hasSize(1);
        assertThat(second.toCompletableFuture().join()).hasSize(1);
        assertThat(source.queries()).hasSize(1);
    }

    @Test
    @DisplayName("홈을 모르면 빈 목록이고 다음에 다시 묻는다")
    void outdated_homeUnknown_retriedLater() {
        // given
        FakeHostFiles noHome = new FakeHostFiles();
        ToolVersionChecker withoutHome = new ToolVersionChecker(actor, List.of(source), noHome, programs, io);
        settings(ToolkitConfig.defaults());
        window(WIN);

        // when
        CompletionStage<List<OutdatedTool>> first = withoutHome.outdated(WIN);
        settle();
        CompletionStage<List<OutdatedTool>> second = withoutHome.outdated(WIN);
        settle();

        // then
        assertThat(first.toCompletableFuture().join()).isEmpty();
        assertThat(second.toCompletableFuture().join()).isEmpty();
        assertThat(noHome.homeRequests()).containsExactly(WIN, WIN);
        assertThat(source.queries()).isEmpty();
    }

    @Test
    @DisplayName("설정이 고르지 않은 공급자 · 그 환경을 다루지 않는 공급자는 묻지 않는다")
    void outdated_notChosenOrUnsupported_skipped() {
        // given
        window(WIN);
        settings(new ToolkitConfig(List.of("other-tool"), true));
        source.answer(WIN, Optional.of(OLD));
        ScriptedToolVersionSource windowsless =
                new ScriptedToolVersionSource(new ProviderId("other-tool"), MINIMUM).unsupported(Set.of(WIN));
        ToolVersionChecker both = new ToolVersionChecker(actor, List.of(source, windowsless), hostFiles, programs, io);

        // when
        CompletionStage<List<OutdatedTool>> answer = both.outdated(WIN);
        settle();

        // then
        assertThat(answer.toCompletableFuture().join()).isEmpty();
        assertThat(source.queries()).isEmpty();
        assertThat(windowsless.queries()).isEmpty();
    }

    @Test
    @DisplayName("설정을 아직 읽지 않았으면 묻지 않는다")
    void outdated_settingsNotLoaded_nothing() {
        // given
        window(WIN);
        source.answer(WIN, Optional.of(OLD));

        // when / then
        assertThat(ask(WIN)).isEmpty();
        assertThat(source.queries()).isEmpty();
    }

    @Test
    @DisplayName("공급자가 예외를 던지면 모름으로 다룬다")
    void outdated_sourceThrows_nothing() {
        // given
        settings(ToolkitConfig.defaults());
        window(WIN);
        source.failWith(new IllegalStateException("버그"));

        // when / then
        assertThat(ask(WIN)).isEmpty();
    }

    @Test
    @DisplayName("부른 스레드에서 읽지 않는다 — I/O 실행기에서")
    void outdated_readsOnIoExecutor() {
        // given
        settings(ToolkitConfig.defaults());
        window(WIN);
        source.answer(WIN, Optional.of(OLD));

        // when
        CompletionStage<List<OutdatedTool>> answer = checker.outdated(WIN);

        // then
        assertThat(source.queries()).isEmpty();
        assertThat(answer.toCompletableFuture()).isNotDone();
        settle();
        assertThat(answer.toCompletableFuture()).isCompleted();
    }

    @Test
    @DisplayName("홈을 묻다 예외가 나도 빈 목록으로 끝나고, 다음에 다시 묻는다")
    void outdated_homeThrows_completesAndRetries() {
        // given
        HostFiles broken = new HostFiles() {
            private int calls;

            @Override
            public Optional<Path> hostPath(WorkspacePath path) {
                return hostFiles.hostPath(path);
            }

            @Override
            public Optional<WorkspacePath> workspacePath(Path host) {
                return Optional.empty();
            }

            @Override
            public Result<ShellHome, HomeError> home(ShellEnvironment env, Set<String> variables) {
                if (calls++ == 0) {
                    throw new IllegalStateException("구현 버그");
                }
                return hostFiles.home(env, variables);
            }
        };
        ToolVersionChecker checker = new ToolVersionChecker(actor, List.of(source), broken, programs, io);
        settings(ToolkitConfig.defaults());
        window(WIN);
        source.answer(WIN, Optional.of(OLD));

        // when
        CompletionStage<List<OutdatedTool>> first = checker.outdated(WIN);
        settle();
        CompletionStage<List<OutdatedTool>> second = checker.outdated(WIN);
        settle();

        // then
        assertThat(first.toCompletableFuture()).isCompletedWithValue(List.of());
        assertThat(second.toCompletableFuture())
                .isCompletedWithValue(List.of(new OutdatedTool(CLAUDE, WIN, MINIMUM, OLD)));
    }

    @Test
    @DisplayName("실행기가 거부하면(종료 중) 빈 목록이고 기억하지 않는다")
    void outdated_executorRejects_emptyAndNotRemembered() {
        // given
        boolean[] reject = {true};
        Executor closing = task -> {
            if (reject[0]) {
                throw new RejectedExecutionException("종료 중");
            }
            io.execute(task);
        };
        ToolVersionChecker checker = new ToolVersionChecker(actor, List.of(source), hostFiles, programs, closing);
        settings(ToolkitConfig.defaults());
        window(WIN);
        source.answer(WIN, Optional.of(OLD));

        // when
        CompletionStage<List<OutdatedTool>> first = checker.outdated(WIN);
        reject[0] = false;
        CompletionStage<List<OutdatedTool>> second = checker.outdated(WIN);
        settle();

        // then
        assertThat(first.toCompletableFuture()).isCompletedWithValue(List.of());
        assertThat(second.toCompletableFuture().join()).hasSize(1);
    }
}
