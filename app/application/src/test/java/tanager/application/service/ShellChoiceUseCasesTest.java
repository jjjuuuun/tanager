package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.OpenError;
import tanager.application.port.in.Remembered;
import tanager.application.port.in.Reopened;
import tanager.application.port.in.ShellChoices;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.InMemoryConfigRepository;
import tanager.application.port.out.OpenPlacement;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.PathTranslator;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.history.WslMount;
import tanager.domain.layout.Orientation;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.TerminalSession;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.workspace.PaneSpec;
import tanager.domain.workspace.Workspace;

/** 셸 골라 열기 · 지금 창의 셸 바꾸기 · 기본 셸 지정(#270, FR-SES · FR-CFG). */
class ShellChoiceUseCasesTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU_ENV = new ShellEnvironment.Wsl("Ubuntu");
    private static final ShellProfile UBUNTU = profile("wsl:Ubuntu", ShellKind.BASH, UBUNTU_ENV);
    private static final ShellProfile POWERSHELL = profile("powershell", ShellKind.WINDOWS_POWERSHELL, WIN);
    private static final ShellProfile CMD = profile("cmd", ShellKind.CMD, WIN);
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final WorkspacePath MNT_WORK =
            WorkspacePath.of(UBUNTU_ENV, "/mnt/c/work").value().orElseThrow();
    private static final WorkspacePath C_WORK =
            WorkspacePath.of(WIN, "C:\\work").value().orElseThrow();
    private static final WorkspacePath LINUX_HOME =
            WorkspacePath.of(UBUNTU_ENV, "/home/me").value().orElseThrow();

    private final InMemoryConfigRepository config = new InMemoryConfigRepository();
    private final StateActor state =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), Runnable::run);
    private final List<AppEvent> events = new ArrayList<>();
    private final PaneManager panes = new PaneManager(
            () -> List.of(UBUNTU, POWERSHELL, CMD),
            config,
            (from, to) -> PathTranslator.translate(from, to, WslMount.DEFAULT),
            state);

    private static ShellProfile profile(String id, ShellKind kind, ShellEnvironment env) {
        return new ShellProfile(
                new ProfileId(id), id, kind, env, new LaunchTemplate(id + ".exe", List.of()), IntegrationMode.NONE);
    }

    private static <T, E> T ok(CompletionStage<Result<T, E>> stage) {
        Result<T, E> result = stage.toCompletableFuture().join();
        return result.value().orElseThrow(() -> new AssertionError("오류: " + result.error()));
    }

    private Workspace workspace() {
        return state.snapshot().workspace();
    }

    /** 창 {@code pane} 에 {@code profile} 셸이 {@code dir} 에서 떠 있다(셸이 그 경로를 알렸다). */
    private void running(PaneId pane, ShellProfile profile, WorkingDir dir) {
        TerminalSession session = TerminalSession.start(profile, dir)
                .value()
                .orElseThrow()
                .launched(42)
                .value()
                .orElseThrow();
        state.submit(current -> new Transition<>(
                        current.withSessions(current.sessions().launched(pane, session)), List.of(), true))
                .toCompletableFuture()
                .join();
    }

    private void storeDefault(ShellProfile shell) {
        config.save(AppConfig.defaults().withDefaultProfile(shell.id()));
    }

    @Test
    @DisplayName("셸 목록은 탐지 순서이고 기본 셸은 config 의 defaultProfile 이다")
    void choicesListDetectedShellsAndDefault() {
        // given
        storeDefault(POWERSHELL);

        // when
        ShellChoices choices = panes.choices();

        // then
        assertThat(choices.shells()).containsExactly(UBUNTU, POWERSHELL, CMD);
        assertThat(choices.defaultShell()).contains(POWERSHELL);
        assertThat(choices.isDefault(POWERSHELL)).isTrue();
        assertThat(choices.isDefault(CMD)).isFalse();
        assertThat(choices.others(Optional.of(POWERSHELL))).containsExactly(UBUNTU, CMD);
        assertThat(choices.others(Optional.empty())).containsExactly(UBUNTU, POWERSHELL, CMD);
    }

    @Test
    @DisplayName("기억한 기본 셸이 탐지 목록에 없으면(지운 배포판) 기본 셸이 없다")
    void defaultMissingFromDetected() {
        // given
        config.save(AppConfig.defaults().withDefaultProfile(new ProfileId("wsl:Gone")));

        // when
        ShellChoices choices = panes.choices();

        // then
        assertThat(choices.defaultShell()).isEmpty();
        assertThat(choices.shells()).noneMatch(choices::isDefault);
    }

    @Test
    @DisplayName("새 탭을 셸 골라 열면 맨 뒤의 새 탭에 그 셸 · 그 셸의 시작 경로로 열리고 LayoutChanged 가 한 번 나간다")
    void openTabWithChosenShell() {
        // given
        state.subscribe(events::add);

        // when
        Workspace next = ok(panes.openTab(CMD));

        // then
        assertThat(next.tabs()).hasSize(2);
        assertThat(next.active()).isEqualTo(1);
        assertThat(next.spec(P2)).contains(new PaneSpec(P2, Optional.of(CMD.id()), Optional.empty()));
        assertThat(events).containsExactly(new AppEvent.LayoutChanged(next));
    }

    @Test
    @DisplayName("WSL 창을 PowerShell 로 다시 열면 같은 창 · 배치에서 명세만 바뀌고 /mnt/c/work 는 C:\\work 가 된다")
    void reopenTranslatesPath() {
        // given
        Workspace before = ok(panes.split(Orientation.ROW));
        running(P1, UBUNTU, new WorkingDir.At(MNT_WORK));
        state.subscribe(events::add);

        // when
        Reopened reopened = ok(panes.reopen(P1, POWERSHELL));

        // then
        PaneSpec expected = new PaneSpec(P1, Optional.of(POWERSHELL.id()), Optional.of(C_WORK));
        assertThat(reopened).isEqualTo(new Reopened(expected, Optional.empty()));
        assertThat(workspace().spec(P1)).contains(expected);
        assertThat(workspace().tabs()).isEqualTo(before.tabs());
        assertThat(events).containsExactly(new AppEvent.LayoutChanged(workspace()));
    }

    @Test
    @DisplayName("바꿀 수 없는 경로(/home/me → PowerShell)면 그 셸의 시작 경로(→ 홈)에서 열고 그 경로를 알린다")
    void reopenUntranslatablePathFallsBackHome() {
        // given
        running(P1, UBUNTU, new WorkingDir.At(LINUX_HOME));

        // when
        Reopened reopened = ok(panes.reopen(P1, POWERSHELL));

        // then
        assertThat(reopened.spec()).isEqualTo(new PaneSpec(P1, Optional.of(POWERSHELL.id()), Optional.empty()));
        assertThat(reopened.unreachable()).contains(LINUX_HOME);
    }

    @Test
    @DisplayName("홈에서 뜬 셸(경로를 모름)을 다시 열면 새 셸의 시작 경로에서 열고 알릴 것이 없다")
    void reopenFromHome() {
        // given
        running(P1, UBUNTU, new WorkingDir.Home());

        // when
        Reopened reopened = ok(panes.reopen(P1, CMD));

        // then
        assertThat(reopened)
                .isEqualTo(new Reopened(new PaneSpec(P1, Optional.of(CMD.id()), Optional.empty()), Optional.empty()));
    }

    @Test
    @DisplayName("세션이 없는 창(셸이 뜨지 않은 복원 창)은 명세의 경로를 바꿔 쓴다")
    void reopenWithoutSessionUsesSpecDir() {
        // given — 오른쪽에 /mnt/c/work 를 Ubuntu 로 연 창 p2(셸은 아직 없다)
        ok(panes.open(MNT_WORK, Optional.of(UBUNTU.id()), Optional.of(OpenPlacement.RIGHT)));

        // when
        Reopened reopened = ok(panes.reopen(P2, CMD));

        // then
        assertThat(reopened.spec()).isEqualTo(new PaneSpec(P2, Optional.of(CMD.id()), Optional.of(C_WORK)));
        assertThat(reopened.unreachable()).isEmpty();
    }

    @Test
    @DisplayName("없는 창(그사이 닫힘)을 다시 열려 하면 UnknownPane 이고 상태 · 이벤트는 그대로다")
    void reopenUnknownPane() {
        // given
        Workspace before = workspace();
        state.subscribe(events::add);

        // when
        Result<Reopened, OpenError> result =
                panes.reopen(P2, CMD).toCompletableFuture().join();

        // then
        assertThat(result.error()).contains(new OpenError.UnknownPane(P2));
        assertThat(workspace()).isEqualTo(before);
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("기본 셸로 지정하면 config 의 defaultProfile 만 바꿔 저장하고, 다음 목록부터 그 셸이 기본이다 — 같은 값이면 쓰지 않는다")
    void makeDefaultSavesConfig() {
        // given
        storeDefault(UBUNTU);
        int savesBefore = config.saves().size();

        // when
        Result<Remembered, ConfigError> first = panes.makeDefault(CMD);
        Result<Remembered, ConfigError> again = panes.makeDefault(CMD);

        // then
        assertThat(first.value()).contains(Remembered.SAVED);
        assertThat(again.value()).contains(Remembered.UNCHANGED);
        assertThat(config.saves()).hasSize(savesBefore + 1);
        assertThat(config.saves().getLast().defaultProfile()).contains(CMD.id());
        assertThat(panes.choices().defaultShell()).contains(CMD);
    }

    @Test
    @DisplayName("기본 셸로 지정한 뒤 새 탭(Ctrl+Shift+T)은 기억한 기본 셸로 뜬다 — 명세는 비어 있고 셸 시작이 config 를 다시 읽는다")
    void makeDefaultAppliesToNextNewTab() {
        // given
        storeDefault(UBUNTU);
        panes.makeDefault(POWERSHELL);

        // when
        Workspace next = ok(panes.create());

        // then
        assertThat(next.spec(P2)).contains(PaneSpec.remembered(P2));
        assertThat(config.load().value().orElseThrow().config().defaultProfile())
                .contains(POWERSHELL.id());
    }

    @Test
    @DisplayName("설정을 읽지 못하면 기본 셸을 저장하지 않고 그 오류를 돌려준다")
    void makeDefaultRefusesUnreadableConfig() {
        // given
        ConfigError broken = new ConfigError.Corrupt("줄 3");
        config.willFailLoad(broken);

        // when
        Result<Remembered, ConfigError> result = panes.makeDefault(CMD);

        // then
        assertThat(result.error()).contains(broken);
        assertThat(config.saves()).isEmpty();
    }

    @Test
    @DisplayName("기본 셸이 없는 목록(설정을 읽지 못함)도 만들 수 있다 — 탐지 목록은 그대로")
    void choicesWithUnreadableConfig() {
        // given
        config.willFailLoad(new ConfigError.Unreadable("잠김"));

        // when
        ShellChoices choices = panes.choices();

        // then
        assertThat(choices.shells()).containsExactly(UBUNTU, POWERSHELL, CMD);
        assertThat(choices.defaultShell()).isEmpty();
        assertThat(choices).isEqualTo(new ShellChoices(List.of(UBUNTU, POWERSHELL, CMD), Optional.empty()));
    }
}
