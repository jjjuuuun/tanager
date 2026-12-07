package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ChooseShellUseCase;
import tanager.application.port.in.OpenError;
import tanager.application.port.in.Remembered;
import tanager.application.port.in.Reopened;
import tanager.application.port.in.ShellChoices;
import tanager.application.port.out.ConfigError;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.workspace.PaneSpec;
import tanager.domain.workspace.TabError;
import tanager.domain.workspace.Workspace;
import tanager.ui.i18n.NoticeText;
import tanager.ui.notice.Notice;

/** 셸 고르기 동작을 유스케이스로 잇는다(#270) — 블로킹 호출은 백그라운드, 결과 · 알림은 UI 에서. */
class ShellActionsTest {
    private static final ShellProfile POWERSHELL = new ShellProfile(
            new ProfileId("powershell"),
            "Windows PowerShell",
            ShellKind.WINDOWS_POWERSHELL,
            new ShellEnvironment.Windows(),
            new LaunchTemplate("powershell.exe", List.of()),
            IntegrationMode.NONE);
    private static final PaneId P1 = new PaneId("p1");
    private static final WorkspacePath LINUX_HOME = WorkspacePath.of(new ShellEnvironment.Wsl("Ubuntu"), "/home/me")
            .value()
            .orElseThrow();
    private static final PaneSpec REOPENED = new PaneSpec(P1, Optional.of(POWERSHELL.id()), Optional.empty());

    private final FakeShells useCase = new FakeShells();
    private final List<String> threads = new ArrayList<>();
    private final Executor background = task -> {
        threads.add("background");
        task.run();
    };
    private final Executor ui = task -> {
        threads.add("ui");
        task.run();
    };
    private final List<Notice> notices = new ArrayList<>();
    private final List<String> applied = new ArrayList<>();
    private final ShellActions actions = new ShellActions(useCase, background, ui, notices::add);

    @Test
    @DisplayName("다시 열기가 되면 UI 에서 그 창에 새 명세를 넘기고, 경로를 바꿀 수 있었으면 알림이 없다")
    void reopenAppliesOnUi() {
        // given
        useCase.reopenReply = Result.ok(new Reopened(REOPENED, Optional.empty()));

        // when
        actions.reopen(P1, POWERSHELL, (pane, reopened) -> applied.add(threads.getLast() + " " + pane.value()));

        // then
        assertThat(useCase.calls).containsExactly("reopen p1 powershell");
        assertThat(applied).containsExactly("ui p1");
        assertThat(notices).isEmpty();
    }

    @Test
    @DisplayName("새 셸에서 열 수 없는 경로였으면 홈에서 열었다고 정보 단계로 알린다 — 경로는 구조화해 넘긴다(#391)")
    void reopenUnreachableNotifies() {
        // given
        useCase.reopenReply = Result.ok(new Reopened(REOPENED, Optional.of(LINUX_HOME)));

        // when
        actions.reopen(P1, POWERSHELL, (pane, reopened) -> applied.add(pane.value()));

        // then
        assertThat(applied).containsExactly("p1");
        assertThat(notices)
                .containsExactly(Notice.info("Windows PowerShell 에서는 /home/me 폴더를 열 수 없어 홈 폴더에서 열었다")
                        .at("/home/me"));
    }

    @Test
    @DisplayName("그사이 닫힌 창이면 창에 넘기지 않고 이유를 알린다")
    void reopenErrorNotifies() {
        // given
        OpenError gone = new OpenError.UnknownPane(P1);
        useCase.reopenReply = Result.err(gone);

        // when
        actions.reopen(P1, POWERSHELL, (pane, reopened) -> applied.add(pane.value()));

        // then
        assertThat(applied).isEmpty();
        assertThat(notices).containsExactly(Notice.warning(NoticeText.DEFAULT.of(gone)));
    }

    @Test
    @DisplayName("기본 셸로 지정은 백그라운드에서 저장하고 UI 에서 다음 창부터 쓴다고 정보 단계로 알린다 — 성공은 ⚠ 가 아니다(#391)")
    void makeDefaultNotifiesSaved() {
        // when
        actions.makeDefault(POWERSHELL);

        // then
        assertThat(useCase.calls).containsExactly("makeDefault powershell");
        assertThat(threads).containsExactly("background", "ui");
        assertThat(notices).containsExactly(Notice.info("기본 셸을 Windows PowerShell(으)로 정했다 — 다음에 여는 창부터 적용된다"));
    }

    @Test
    @DisplayName("이미 기본 셸이어도 같은 알림이다 — 파일은 건드리지 않았다")
    void makeDefaultUnchanged() {
        // given
        useCase.defaultReply = Result.ok(Remembered.UNCHANGED);

        // when
        actions.makeDefault(POWERSHELL);

        // then
        assertThat(notices).containsExactly(Notice.info("기본 셸을 Windows PowerShell(으)로 정했다 — 다음에 여는 창부터 적용된다"));
    }

    @Test
    @DisplayName("저장하지 못하면 그 이유를 알린다")
    void makeDefaultFailureNotifies() {
        // given
        ConfigError broken = new ConfigError.Corrupt("줄 3");
        useCase.defaultReply = Result.err(broken);

        // when
        actions.makeDefault(POWERSHELL);

        // then
        assertThat(notices)
                .containsExactly(
                        Notice.warning("Windows PowerShell 을(를) 기본 셸로 저장하지 못했다 — " + NoticeText.DEFAULT.of(broken)));
    }

    @Test
    @DisplayName("셸 목록은 백그라운드에서 읽어 UI 에 넘기고, 읽다 예외가 나면 빈 목록을 넘긴다")
    void choicesOnUi() {
        // given
        ShellChoices listed = new ShellChoices(List.of(POWERSHELL), Optional.of(POWERSHELL.id()));
        useCase.choices = Optional.of(listed);
        List<ShellChoices> received = new ArrayList<>();

        // when
        actions.choices(received::add);
        useCase.choices = Optional.empty();
        actions.choices(received::add);

        // then
        assertThat(threads).containsExactly("background", "ui", "background", "ui");
        assertThat(received).containsExactly(listed, new ShellChoices(List.of(), Optional.empty()));
    }

    @Test
    @DisplayName("새 탭을 그 셸로 연다")
    void openTab() {
        // when
        actions.openTab(POWERSHELL);

        // then
        assertThat(useCase.calls).containsExactly("openTab powershell");
    }

    private static final class FakeShells implements ChooseShellUseCase {
        final List<String> calls = new ArrayList<>();
        Result<Reopened, OpenError> reopenReply = Result.ok(new Reopened(REOPENED, Optional.empty()));
        Result<Remembered, ConfigError> defaultReply = Result.ok(Remembered.SAVED);
        Optional<ShellChoices> choices = Optional.empty();

        @Override
        public ShellChoices choices() {
            return choices.orElseThrow(() -> new IllegalStateException("목록을 읽지 못했다"));
        }

        @Override
        public CompletionStage<Result<Workspace, TabError>> openTab(ShellProfile shell) {
            calls.add("openTab " + shell.id().value());
            return CompletableFuture.completedFuture(Result.ok(Workspace.initial()));
        }

        @Override
        public CompletionStage<Result<Reopened, OpenError>> reopen(PaneId pane, ShellProfile shell) {
            calls.add("reopen " + pane.value() + " " + shell.id().value());
            return CompletableFuture.completedFuture(reopenReply);
        }

        @Override
        public Result<Remembered, ConfigError> makeDefault(ShellProfile shell) {
            calls.add("makeDefault " + shell.id().value());
            return defaultReply;
        }
    }
}
