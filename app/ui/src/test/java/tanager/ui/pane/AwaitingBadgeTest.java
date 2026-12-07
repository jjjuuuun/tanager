package tanager.ui.pane;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.StartFailure;
import tanager.application.port.in.StartRequest;
import tanager.application.port.in.StartSessionUseCase;
import tanager.application.port.in.StartedSession;
import tanager.application.port.out.TerminalSize;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.TerminalSession;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.LayoutAction;
import tanager.ui.motion.Motion;
import tanager.ui.notice.Notice;
import tanager.ui.tabs.TabTitle;
import tanager.ui.terminal.TerminalSettings;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;

/** 창 머리줄의 기다림 표시(#375). Claude Code 가 입력을 기다리는 창에만 보인다. */
class AwaitingBadgeTest {
    private LookAndFeel previous;

    @BeforeEach
    void installTheme() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    @Test
    @DisplayName("처음에는 숨어 있고, 켜면 경고색 글자와 설명 툴팁으로 보인다")
    void showsWarnTextWhenOn() {
        // given
        AwaitingBadge badge = new AwaitingBadge();
        assertThat(badge.component().isVisible()).isFalse();

        // when
        badge.show(true);

        // then
        assertThat(badge.component().isVisible()).isTrue();
        assertThat(badge.component().getText()).contains(Msg.PANE_AWAITING_INPUT.text());
        assertThat(badge.component().getToolTipText()).isEqualTo(Html.tooltip(Msg.PANE_AWAITING_INPUT_TIP.text()));
        assertThat(badge.component().getForeground()).isEqualTo(ThemeColors.get(ColorToken.WARN));
    }

    @Test
    @DisplayName("끄면 다시 숨는다")
    void hidesWhenOff() {
        // given
        AwaitingBadge badge = new AwaitingBadge();
        badge.show(true);

        // when
        badge.show(false);

        // then
        assertThat(badge.component().isVisible()).isFalse();
    }

    @Test
    @DisplayName("테마를 바꾸면 새 테마의 경고색이다")
    void followsTheme() throws Exception {
        // given
        AwaitingBadge badge = new AwaitingBadge();

        // when
        UIManager.setLookAndFeel(new SoftLightLaf());
        Themed.recolor(badge.component());

        // then
        assertThat(badge.component().getForeground()).isEqualTo(ThemeColors.get(ColorToken.WARN));
    }

    @Test
    @DisplayName("창 컨트롤러의 awaitingInput 이 머리줄 표시를 켜고 끈다")
    void paneControllerTogglesBadge() {
        // given
        PaneController controller = onEdt(() -> new PaneController(
                new PaneId("p1"),
                Runnable::run,
                Runnable::run,
                new NoSessions(),
                List::<ShellProfile>of,
                new TerminalSettings(TerminalFontSet.fallback(), JediTermColors.current()),
                () -> new Motion(Duration.ZERO, false),
                new QuietHost()));
        try {
            // when
            onEdt(() -> {
                controller.awaitingInput(true);
                return null;
            });

            // then
            assertThat(onEdt(() -> controller.awaitingBadge().isVisible())).isTrue();
            assertThat(onEdt(() -> SwingUtilities.isDescendingFrom(controller.awaitingBadge(), controller.component())))
                    .isTrue();

            // when
            onEdt(() -> {
                controller.awaitingInput(false);
                return null;
            });

            // then
            assertThat(onEdt(() -> controller.awaitingBadge().isVisible())).isFalse();
        } finally {
            onEdt(() -> {
                controller.shutdown();
                return null;
            });
        }
    }

    private static <T> T onEdt(ThrowingSupplier<T> body) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(body.get());
                } catch (Throwable e) {
                    failure.set(e);
                }
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    // 이 테스트는 셸을 띄우지 않는다
    private static final class NoSessions implements StartSessionUseCase {
        @Override
        public Result<StartedSession, StartFailure> start(StartRequest request) {
            throw new AssertionError("셸을 띄우지 않는다");
        }

        @Override
        public Result<StartedSession, StartFailure> restart(PaneId pane, TerminalSession exited, TerminalSize size) {
            throw new AssertionError("셸을 띄우지 않는다");
        }
    }

    private static final class QuietHost implements PaneController.Host {
        @Override
        public void viewChanged(TabTitle.Auto tabTitle, String status) {}

        @Override
        public void notify(List<Notice> messages) {}

        @Override
        public void removed() {}

        @Override
        public void focusGained() {}

        @Override
        public void layoutRequested(LayoutAction action) {}

        @Override
        public void menuRequested(Optional<ShellProfile> shell, Component invoker, int x, int y) {}
    }
}
