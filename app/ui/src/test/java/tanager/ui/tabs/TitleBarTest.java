package tanager.ui.tabs;

import static org.assertj.core.api.Assertions.assertThat;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JTextField;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import javax.swing.border.Border;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.chrome.ChromeButton;
import tanager.ui.keys.Keymap;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.ThemeColors;

/**
 * 제목 표시줄 한 줄의 배치(#273, ADR-0006 개정 창 구성 A · #287): 로고 44 → 메뉴 5개 → (가운데 고정) 찾기 상자 380 → 창 버튼 앞 8. 패널 토글 · 탭은
 * 제목 표시줄에 없고 "Tanager" 글자도 그리지 않는다. 막대 폭 1142 = 창 1280 − 창 버튼 138.
 */
class TitleBarTest {
    private static final int BAR = 1142;
    private static final int MENUS = 300;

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

    private record Parts(JMenuBar bar, List<JMenu> menus, TitleSearch search) {}

    private static Parts parts(int width) {
        List<JMenu> menus = new ArrayList<>();
        for (String title : List.of("파일(F)", "편집(E)", "보기(V)", "터미널(T)", "도움말(H)")) {
            menus.add(new JMenu(title));
        }
        TitleSearch search = new TitleSearch(new JTextField(), Keymap.defaults());
        JMenuBar bar = new TitleBar(List.copyOf(menus), search).menuBar();
        bar.setSize(width, TitleBar.HEIGHT);
        bar.doLayout();
        return new Parts(bar, menus, search);
    }

    @Test
    @DisplayName("메뉴가 짧으면 찾기 380 은 가운데, 메뉴는 로고 44 뒤에 놓인다")
    void searchSitsInTheMiddle() {
        // when
        TitleBar.Placement at = TitleBar.place(BAR, BAR / 2, MENUS, 380);

        // then
        assertThat(at.menus()).isEqualTo(new TitleBar.Span(44, MENUS));
        assertThat(at.search()).isEqualTo(new TitleBar.Span(BAR / 2 - 190, 380));
    }

    @Test
    @DisplayName("메뉴가 가운데로 밀고 들어오면 찾기는 메뉴 끝 + 8 로 비켜난다")
    void menusPushSearchRight() {
        // when
        TitleBar.Placement at = TitleBar.place(BAR, BAR / 2, 500, 380);

        // then
        assertThat(at.search().x()).isEqualTo(44 + 500 + 8);
    }

    @Test
    @DisplayName("가운데가 오른쪽으로 치우쳐도 찾기는 창 버튼 앞 8 + 끌 곳 8 을 남긴다(#287 — 패널 토글이 없다)")
    void searchNeverCoversCaptionButtons() {
        // when
        TitleBar.Placement at = TitleBar.place(BAR, BAR, MENUS, 380);

        // then
        assertThat(at.search().end()).isEqualTo(BAR - 8 - 8);
    }

    @Test
    @DisplayName("창 폭 1280 이면 메뉴 5개 · 찾기 380×28 이 이 순서로 겹치지 않고 놓이고, 막대 안에 패널 토글이 없다(#287)")
    void wideBarPlacesEverything() {
        // when
        Parts parts = parts(1280);

        // then
        Rectangle last = parts.menus().getLast().getBounds();
        Rectangle search = parts.search().component().getBounds();
        assertThat(parts.menus().getFirst().getX()).isEqualTo(44);
        for (int i = 1; i < parts.menus().size(); i++) {
            Rectangle before = parts.menus().get(i - 1).getBounds();
            assertThat(parts.menus().get(i).getX()).isEqualTo(before.x + before.width);
        }
        assertThat(search.width).isEqualTo(380);
        assertThat(search.height).isEqualTo(28);
        assertThat(search.y).isEqualTo((TitleBar.HEIGHT - 28) / 2);
        assertThat(search.x).isGreaterThanOrEqualTo(last.x + last.width + 8);
        assertThat(search.x + search.width).isLessThanOrEqualTo(1280 - 8 - 8);
        List<String> buttons = new ArrayList<>();
        collectButtons(parts.bar(), buttons);
        assertThat(buttons).isEmpty();
    }

    @Test
    @DisplayName("메뉴 칸은 높이 28 로 세로 가운데에 놓인다")
    void menuCellsAre28High() {
        // when
        Parts parts = parts(1280);

        // then
        assertThat(parts.menus()).allSatisfy(menu -> {
            assertThat(menu.getHeight()).isEqualTo(28);
            assertThat(menu.getY()).isEqualTo((TitleBar.HEIGHT - 28) / 2);
        });
    }

    @Test
    @DisplayName("창 폭 1000 이면 찾기는 32×28 돋보기다")
    void narrowBarPlacesMagnifier() {
        // when
        Parts parts = parts(1000);

        // then
        Rectangle search = parts.search().component().getBounds();
        assertThat(search.width).isEqualTo(32);
        assertThat(search.height).isEqualTo(28);
    }

    @Test
    @DisplayName("제목 표시줄에는 'Tanager' 글자 · 탭 · 설정 글자 버튼이 없다")
    void noTitleTextTabsOrSettingsButton() {
        // when
        Parts parts = parts(1280);

        // then
        List<String> texts = new ArrayList<>();
        collectTexts(parts.bar(), texts);
        assertThat(texts).noneMatch(text -> text.contains("Tanager"));
        assertThat(texts).noneMatch(text -> text.contains("설정"));
        assertThat(hasTabBar(parts.bar())).isFalse();
    }

    @Test
    @DisplayName("빈 곳(로고 칸 · 메뉴와 찾기 사이 · 찾기와 창 버튼 사이)은 창을 끄는 제목 표시줄이다")
    void emptyAreasAreCaption() {
        // given
        Parts parts = parts(1280);
        Rectangle last = parts.menus().getLast().getBounds();
        Rectangle search = parts.search().component().getBounds();

        // then
        assertThat(caption(parts.bar().getComponentAt(10, 20))).isTrue();
        assertThat(caption(parts.bar().getComponentAt((last.x + last.width + search.x) / 2, 20)))
                .isTrue();
        assertThat(caption(parts.bar().getComponentAt((search.x + search.width + 1280) / 2, 20)))
                .isTrue();
    }

    @Test
    @DisplayName("메뉴 막대에 가로 글루가 있어 FlatLaf 가 막대를 창 버튼까지 늘린다")
    void hasHorizontalGlue() {
        // when
        Parts parts = parts(1280);

        // then
        boolean glue = false;
        for (Component child : parts.bar().getComponents()) {
            glue |= child instanceof Box.Filler && child.getMaximumSize().width >= Short.MAX_VALUE;
        }
        assertThat(glue).isTrue();
    }

    @Test
    @DisplayName("FlatLaf 제목 표시줄은 창 제목 글자를 그리지 않는다 — 창 제목은 작업 표시줄 · Alt+Tab 용으로만 남는다(#287)")
    void windowTitleIsNotPainted() {
        // given
        JRootPane root = new JRootPane();

        // when
        TitleBar.hideWindowTitle(root);

        // then
        assertThat(root.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE))
                .isEqualTo(Boolean.FALSE);
    }

    @Test
    @DisplayName("제목 표시줄 아래 경계선은 1px border 토큰이다")
    void underlineIsOnePixelBorder() {
        // given
        Border line = TitleBar.underline();
        JPanel host = new JPanel();
        host.setSize(20, 10);

        // when
        Insets insets = line.getBorderInsets(host);
        BufferedImage image = new BufferedImage(20, 10, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        line.paintBorder(host, g, 0, 0, 20, 10);
        g.dispose();

        // then
        assertThat(insets).isEqualTo(new Insets(1, 0, 0, 0));
        assertThat(image.getRGB(5, 0))
                .isEqualTo(ThemeColors.get(ColorToken.BORDER).getRGB());
        assertThat(image.getRGB(5, 1)).isZero();
    }

    private static void collectTexts(Container container, List<String> texts) {
        for (Component child : container.getComponents()) {
            if (child instanceof JLabel label && label.getText() != null) {
                texts.add(label.getText());
            }
            if (child instanceof AbstractButton button && !(button instanceof JMenu) && button.getText() != null) {
                texts.add(button.getText());
            }
            if (child instanceof Container nested) {
                collectTexts(nested, texts);
            }
        }
    }

    // 크롬 버튼(패널 토글 ◧ ◨ 이 이것이었다)
    private static void collectButtons(Container container, List<String> buttons) {
        for (Component child : container.getComponents()) {
            if (child instanceof ChromeButton) {
                buttons.add(child.getClass().getName());
            }
            if (child instanceof Container nested && !(child instanceof JMenu)) {
                collectButtons(nested, buttons);
            }
        }
    }

    private static boolean hasTabBar(Container container) {
        for (Component child : container.getComponents()) {
            if (child.getClass().getName().startsWith(TabBar.class.getName())) {
                return true;
            }
            if (child instanceof Container nested && hasTabBar(nested)) {
                return true;
            }
        }
        return false;
    }

    private static boolean caption(Component component) {
        return component instanceof JComponent c
                && Boolean.TRUE.equals(c.getClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION));
    }
}
