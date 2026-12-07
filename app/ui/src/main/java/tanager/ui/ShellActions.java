package tanager.ui;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import tanager.application.port.in.ChooseShellUseCase;
import tanager.application.port.in.Reopened;
import tanager.application.port.in.ShellChoices;
import tanager.application.port.out.ConfigError;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.ui.i18n.Msg;
import tanager.ui.i18n.NoticeText;
import tanager.ui.notice.Notice;

/**
 * 셸 고르기 메뉴의 동작을 {@link ChooseShellUseCase} 로 잇는다(#270). 셸 목록 · 기본 셸 저장은 블로킹될 수 있어 {@code background} 에서
 * 부르고, 결과와 알림은 {@code ui} 에서 넘긴다. 다시 열기 · 새 탭은 상태 실행기에 넣기만 해서 EDT 에서 불러도 된다.
 */
final class ShellActions {
    private static final System.Logger LOG = System.getLogger(ShellActions.class.getName());
    private static final ShellChoices NONE = new ShellChoices(List.of(), Optional.empty());

    private final ChooseShellUseCase shells;
    private final Executor background;
    private final Executor ui;
    private final Consumer<Notice> notify;

    ShellActions(ChooseShellUseCase shells, Executor background, Executor ui, Consumer<Notice> notify) {
        this.shells = Objects.requireNonNull(shells, "shells");
        this.background = Objects.requireNonNull(background, "background");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.notify = Objects.requireNonNull(notify, "notify");
    }

    /** 셸 목록을 읽어 {@code onEdt} 에 넘긴다. 읽지 못하면 빈 목록 — 메뉴는 비활성 항목으로 그대로 뜬다. */
    void choices(Consumer<ShellChoices> onEdt) {
        Objects.requireNonNull(onEdt, "onEdt");
        background.execute(() -> {
            ShellChoices choices;
            try {
                choices = shells.choices();
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "셸 목록을 읽지 못했다 — 빈 셸 메뉴를 띄운다", e);
                choices = NONE;
            }
            ShellChoices found = choices;
            ui.execute(() -> onEdt.accept(found));
        });
    }

    /** 맨 뒤의 새 탭에 {@code shell} 을 연다. 새 창은 {@code LayoutChanged} 로 화면에 온다. */
    void openTab(ShellProfile shell) {
        shells.openTab(shell).whenComplete((result, failure) -> {
            if (failure != null) {
                LOG.log(System.Logger.Level.WARNING, "셸을 골라 새 탭을 열지 못했다", failure);
            }
        });
    }

    /**
     * 창 {@code pane} 을 {@code shell} 로 다시 연다. 명세가 바뀌면 {@code onEdt} 로 그 창에 넘기고(옛 셸을 닫고 새 셸을 띄우는 일은 창이
     * 한다), 경로를 새 셸에서 열 수 없었으면 홈에서 열었다고 알린다. 그사이 닫힌 창이면 이유를 알린다.
     */
    void reopen(PaneId pane, ShellProfile shell, BiConsumer<PaneId, Reopened> onEdt) {
        Objects.requireNonNull(pane, "pane");
        Objects.requireNonNull(shell, "shell");
        Objects.requireNonNull(onEdt, "onEdt");
        shells.reopen(pane, shell).whenComplete((result, failure) -> {
            if (failure != null) {
                LOG.log(System.Logger.Level.WARNING, "창을 다른 셸로 다시 열지 못했다", failure);
                return;
            }
            ui.execute(() -> {
                result.value().ifPresent(reopened -> {
                    onEdt.accept(pane, reopened);
                    reopened.unreachable()
                            .ifPresent(path -> notify.accept(
                                    Notice.info(Msg.SHELL_REOPENED_AT_HOME.text(path.path(), shell.name()))
                                            .at(path.path())));
                });
                result.error().ifPresent(error -> notify.accept(PaneOpener.notice(error)));
            });
        });
    }

    /** {@code shell} 을 기본 셸로 저장하고 결과를 알린다. 이미 기본이어도 같은 알림이다. */
    void makeDefault(ShellProfile shell) {
        Objects.requireNonNull(shell, "shell");
        background.execute(() -> {
            Notice message;
            try {
                // 저장한 것은 확인(정보), 저장하지 못한 것은 주의(#391)
                message = shells.makeDefault(shell)
                        .fold(
                                saved -> Notice.info(Msg.SHELL_DEFAULT_SAVED.text(shell.name())),
                                error -> Notice.warning(notSaved(shell, error)));
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "기본 셸을 저장하지 못했다", e);
                return;
            }
            ui.execute(() -> notify.accept(message));
        });
    }

    private static String notSaved(ShellProfile shell, ConfigError error) {
        return Msg.SHELL_DEFAULT_NOT_SAVED.text(shell.name(), NoticeText.DEFAULT.of(error));
    }
}
