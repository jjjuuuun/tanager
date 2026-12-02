package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import com.formdev.flatlaf.ui.FlatTitlePane;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Insets;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JRootPane;
import javax.swing.JToolTip;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tanager.application.port.out.ThemeMode;
import tanager.ui.keys.Keymap;
import tanager.ui.theme.SoftTheme;
import tanager.ui.theme.Spacing;

/**
 * 여백 훑기(#306): "끝내기 대화상자처럼 텍스트가 박스 끝에 걸려 있는 경우가 더 있다" — 앱이 띄우는 대화 상자 · 팝업 · 툴팁을 두 테마에서 실제로 만들어
 * 안쪽 여백이 공통 기준({@link Spacing}) 이상인지 본다. 화면에 띄우지 않으므로 headless 로 돈다.
 */
class PaddingSweepTest {
    private static final AppMenus.State STATE =
            new AppMenus.State(Optional.of(SidebarView.FOLDERS), true, ThemeMode.SYSTEM);
    private LookAndFeel previous;

    @BeforeEach
    void remember() {
        previous = UIManager.getLookAndFeel();
    }

    @AfterEach
    void restore() {
        onEdt(() -> {
            UIManager.setLookAndFeel(previous);
            return null;
        });
    }

    private void install(SoftTheme theme) {
        onEdt(() -> {
            UIManager.setLookAndFeel(theme.lookAndFeel());
            return null;
        });
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("메뉴 막대 · 레일 · 창 머리 ⋯ · 우클릭 메뉴(AppMenuBar.fill 로 채운 팝업): 팝업 위아래와 항목 좌우가 기준 이상이다")
    void appMenusArePadded(SoftTheme theme) {
        // given
        install(theme);

        // when 메뉴 막대의 모든 메뉴를 팝업으로 채운다(레일 테마 버튼 · ⋯ 메뉴도 같은 fill 과 JMenuItem 을 쓴다)
        List<JPopupMenu> popups = onEdt(() -> {
            AppMenuBar bar = new AppMenuBar(() -> AppMenus.menus(Keymap.defaults(), STATE), new NoHandler());
            List<JPopupMenu> filled = new ArrayList<>();
            for (AppMenus.Menu menu : AppMenus.menus(Keymap.defaults(), STATE)) {
                JPopupMenu popup = new JPopupMenu();
                bar.fill(popup, menu.entries());
                filled.add(popup);
            }
            return filled;
        });

        // then
        assertThat(popups).isNotEmpty();
        for (JPopupMenu popup : popups) {
            Insets outer = onEdt(popup::getInsets);
            assertThat(outer.top).as("팝업 위").isGreaterThanOrEqualTo(Spacing.POPUP_Y.px());
            assertThat(outer.bottom).as("팝업 아래").isGreaterThanOrEqualTo(Spacing.POPUP_Y.px());
            for (Component child : popup.getComponents()) {
                if (child instanceof JMenuItem item) {
                    assertRow(item.getText(), onEdt(item::getInsets));
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("직접 만드는 팝업 항목(셸 고르기 · 사이드바/도구함 우클릭 · 상태줄 체크 · 하위 메뉴)도 같은 기준이다")
    void plainMenuItemsArePadded(SoftTheme theme) {
        // given
        install(theme);

        // when
        List<JMenuItem> items = onEdt(
                () -> List.of(new JMenuItem("PowerShell"), new JMenu("Ubuntu"), new JCheckBoxMenuItem("CPU", true)));

        // then
        for (JMenuItem item : items) {
            assertRow(item.getText(), onEdt(item::getInsets));
        }
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("툴팁(상태줄 · 레일 · 머리 아이콘 · 도구함 · 설정 키 · 사이드바 손잡이): 안쪽 여백이 기준 이상이다")
    void tooltipsArePadded(SoftTheme theme) {
        // given
        install(theme);

        // when
        Insets insets = onEdt(() -> {
            JToolTip tip = new JToolTip();
            tip.setTipText("<html>CPU 23%<br>코어 8개</html>");
            return tip.getInsets();
        });

        // then
        assertThat(insets.left).isGreaterThanOrEqualTo(Spacing.TOOLTIP_X.px());
        assertThat(insets.right).isGreaterThanOrEqualTo(Spacing.TOOLTIP_X.px());
        assertThat(insets.top).isGreaterThanOrEqualTo(Spacing.TOOLTIP_Y.px());
        assertThat(insets.bottom).isGreaterThanOrEqualTo(Spacing.TOOLTIP_Y.px());
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("JOptionPane 대화 상자(단축키 · 정보 · 시작 실패 · 별칭): 본문 네 변이 기준 이상이다")
    void optionPanesArePadded(SoftTheme theme) {
        // given
        install(theme);

        // when
        Insets insets = onEdt(() -> new JOptionPane("Tanager", JOptionPane.INFORMATION_MESSAGE).getInsets());

        // then
        assertThat(insets.top).isGreaterThanOrEqualTo(Spacing.DIALOG.px());
        assertThat(insets.left).isGreaterThanOrEqualTo(Spacing.DIALOG.px());
        assertThat(insets.bottom).isGreaterThanOrEqualTo(Spacing.DIALOG.px());
        assertThat(insets.right).isGreaterThanOrEqualTo(Spacing.DIALOG.px());
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("확인 대화 상자(끝내기 · 잊기 · 되돌리기): 네 변이 기준과 같다")
    void confirmDialogIsPadded(SoftTheme theme) {
        // given
        install(theme);

        // when
        JComponent content = onEdt(() -> new ConfirmDialog("Tanager 를 끝낼까요?", ConfirmDialog.Kind.WARNING).content());

        // then
        int pad = Spacing.DIALOG.px();
        Insets insets = onEdt(content::getInsets);
        assertThat(insets).isEqualTo(new Insets(pad, pad, pad, pad));
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName(
            "대화 상자 제목 표시줄(확인 · 설정 · 별칭 · 파일 고르기 — FlatLaf 가 JDialog 마다 만드는 FlatTitlePane): 제목이 왼쪽 끝에서 떨어지고 세로 가운데다(#308)")
    void dialogTitleBarIsPadded(SoftTheme theme) {
        // given
        install(theme);

        // when — 화면 없이 JDialog 를 띄울 수 없어 FlatRootPaneUI 가 대화 상자에 붙이는 제목 표시줄을 직접 만든다
        Insets insets = onEdt(() -> {
            FlatTitlePane pane = new FlatTitlePane(new JRootPane());
            Component title = ((BorderLayout) pane.getLayout()).getLayoutComponent(BorderLayout.CENTER);
            assertThat(title).isInstanceOf(JLabel.class);
            return ((JLabel) title).getInsets();
        });

        // then
        assertThat(insets.left).as("제목 왼쪽").isGreaterThanOrEqualTo(Spacing.TITLE_X.px());
        assertThat(insets.top).as("위아래 같음 = 세로 가운데").isEqualTo(insets.bottom);
    }

    private static void assertRow(String text, Insets insets) {
        assertThat(insets.left).as(text + " 왼쪽").isGreaterThanOrEqualTo(Spacing.ROW_X.px());
        assertThat(insets.right).as(text + " 오른쪽").isGreaterThanOrEqualTo(Spacing.ROW_X.px());
        assertThat(insets.top).as(text + " 위").isGreaterThanOrEqualTo(Spacing.ROW_Y.px());
        assertThat(insets.bottom).as(text + " 아래").isGreaterThanOrEqualTo(Spacing.ROW_Y.px());
    }

    private static final class NoHandler implements AppMenuBar.Handler {
        @Override
        public void command(AppMenus.Command command) {}

        @Override
        public void fillShells(JMenu submenu) {}
    }

    private static <T> T onEdt(Callable<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(action.call());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        }
        return result.get();
    }
}
