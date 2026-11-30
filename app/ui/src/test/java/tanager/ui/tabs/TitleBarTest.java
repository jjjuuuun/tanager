package tanager.ui.tabs;

import static org.assertj.core.api.Assertions.assertThat;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JMenuBar;
import javax.swing.JPanel;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import javax.swing.border.Border;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.TabId;
import tanager.ui.keys.Keymap;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.ThemeColors;

/**
 * 제목 표시줄 한 줄의 배치(#255, ADR-0006 개정 시안 A): 로고 44 · 탭 · 끌 곳 8 · 검색 · 설정 · 끌 곳 48. 검색은 창 가운데에 두되 탭이 밀면
 * 오른쪽으로 비켜나고, 탭이 넘쳐도 검색 · 설정 · 끌 곳은 가려지지 않는다. 막대 폭 1142 = 창 1280 − 창 버튼 138.
 */
class TitleBarTest {
    private static final Motion INSTANT = new Motion(Duration.ZERO, false);
    private static final int BAR = 1142;
    private static final int SETTINGS = 100;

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

    private static final TabBar.Actions NO_ACTIONS = new TabBar.Actions() {
        @Override
        public void select(TabId tab) {}

        @Override
        public void close(TabId tab) {}

        @Override
        public void rename(TabId tab, Optional<String> name) {}

        @Override
        public void move(TabId tab, int toIndex) {}

        @Override
        public void create() {}

        @Override
        public void movePane(PaneId pane, TabId tab) {}

        @Override
        public void movePaneToNewTab(PaneId pane) {}

        @Override
        public void editingEnded() {}
    };

    private record Parts(JMenuBar bar, TabBar tabs, TitleSearch search, JButton settings) {}

    private static Parts parts(int tabCount, int width) {
        TabBar tabs = new TabBar(NO_ACTIONS, () -> INSTANT);
        List<TabBar.Entry> entries = new ArrayList<>();
        for (int i = 0; i < tabCount; i++) {
            entries.add(new TabBar.Entry(new TabId("t" + i), new TabTitle.Auto("pwsh", Optional.of("work" + i))));
        }
        tabs.show(entries, 0);
        TitleSearch search = new TitleSearch(text -> {}, Keymap.defaults());
        JButton settings = new JButton();
        settings.setPreferredSize(new java.awt.Dimension(SETTINGS, TabBar.HEIGHT));
        JMenuBar bar = new TitleBar(tabs, search, settings).menuBar();
        bar.setSize(width, TabBar.HEIGHT);
        bar.doLayout();
        return new Parts(bar, tabs, search, settings);
    }

    @Test
    @DisplayName("탭이 짧으면 검색 280 은 가운데, 탭은 로고 44 뒤, 설정은 끌 곳 48 앞이다")
    void searchSitsInTheMiddle() {
        // when
        TitleBar.Placement at = TitleBar.place(BAR, BAR / 2, 300, 280, SETTINGS);

        // then
        assertThat(at.tabs()).isEqualTo(new TitleBar.Span(44, 300));
        assertThat(at.search()).isEqualTo(new TitleBar.Span(BAR / 2 - 140, 280));
        assertThat(at.settings()).isEqualTo(new TitleBar.Span(BAR - 48 - SETTINGS, SETTINGS));
    }

    @Test
    @DisplayName("탭이 가운데로 밀고 들어오면 검색은 탭 끝 + 8 로 비켜난다")
    void tabsPushSearchRight() {
        // when
        TitleBar.Placement at = TitleBar.place(BAR, BAR / 2, 500, 280, SETTINGS);

        // then
        assertThat(at.tabs()).isEqualTo(new TitleBar.Span(44, 500));
        assertThat(at.search().x()).isEqualTo(44 + 500 + 8);
    }

    @Test
    @DisplayName("탭이 넘치면 탭 영역만 줄어든다 — 검색은 설정 바로 앞, 설정 · 끌 곳 48 은 그대로다")
    void overflowShrinksOnlyTabs() {
        // when
        TitleBar.Placement at = TitleBar.place(BAR, BAR / 2, 5000, 280, SETTINGS);

        // then
        int settingsX = BAR - 48 - SETTINGS;
        assertThat(at.settings()).isEqualTo(new TitleBar.Span(settingsX, SETTINGS));
        assertThat(at.search()).isEqualTo(new TitleBar.Span(settingsX - 280, 280));
        assertThat(at.tabs()).isEqualTo(new TitleBar.Span(44, settingsX - 280 - 8 - 44));
    }

    @Test
    @DisplayName("가운데가 오른쪽으로 치우쳐도 검색은 설정을 덮지 않는다")
    void searchNeverCoversSettings() {
        // when
        TitleBar.Placement at = TitleBar.place(BAR, BAR, 100, 280, SETTINGS);

        // then
        assertThat(at.search().end()).isEqualTo(at.settings().x());
    }

    @Test
    @DisplayName("창 폭 1280 이면 검색 상자 280×28 이 탭 막대 오른쪽, 끌 곳 앞에 보인다")
    void wideBarPlacesSearchBox() {
        // when
        Parts parts = parts(3, 1280);

        // then
        Rectangle tabs = parts.tabs().component().getBounds();
        Rectangle search = parts.search().component().getBounds();
        Rectangle settings = parts.settings().getBounds();
        assertThat(search.width).isEqualTo(280);
        assertThat(search.height).isEqualTo(28);
        assertThat(search.y).isEqualTo((TabBar.HEIGHT - 28) / 2);
        assertThat(search.x).isGreaterThanOrEqualTo(tabs.x + tabs.width + 8);
        assertThat(search.x + search.width).isLessThanOrEqualTo(settings.x);
        assertThat(settings.x + settings.width).isEqualTo(1280 - 48);
    }

    @Test
    @DisplayName("창 폭 1000 이면 검색은 32×28 돋보기다")
    void narrowBarPlacesMagnifier() {
        // when
        Parts parts = parts(3, 1000);

        // then
        Rectangle search = parts.search().component().getBounds();
        assertThat(search.width).isEqualTo(32);
        assertThat(search.height).isEqualTo(28);
        assertThat(parts.search().button().getParent()).isSameAs(parts.search().component());
    }

    @Test
    @DisplayName("탭이 넘쳐도 검색 상자 · 설정 · 끌 곳 48 은 막대 안에 그대로 보인다")
    void overflowKeepsSearchAndCaptionVisible() {
        // when
        Parts parts = parts(30, 1280);

        // then
        Rectangle tabs = parts.tabs().component().getBounds();
        Rectangle search = parts.search().component().getBounds();
        Rectangle settings = parts.settings().getBounds();
        assertThat(tabs.width).isLessThan(parts.tabs().component().getPreferredSize().width);
        assertThat(parts.tabs().row().overflow()).isTrue();
        assertThat(search.width).isEqualTo(280);
        assertThat(search.x).isEqualTo(tabs.x + tabs.width + 8);
        assertThat(search.x + search.width).isLessThanOrEqualTo(settings.x);
        assertThat(settings.x + settings.width).isEqualTo(1280 - 48);
    }

    @Test
    @DisplayName("빈 곳(로고 칸 · 탭과 검색 사이 · 끌 곳 48)은 창을 끄는 제목 표시줄이다")
    void emptyAreasAreCaption() {
        // given
        Parts parts = parts(3, 1280);
        Rectangle tabs = parts.tabs().component().getBounds();
        Rectangle search = parts.search().component().getBounds();

        // then
        assertThat(caption(parts.bar().getComponentAt(10, 20))).isTrue();
        assertThat(caption(parts.bar().getComponentAt((tabs.x + tabs.width + search.x) / 2, 20)))
                .isTrue();
        assertThat(caption(parts.bar().getComponentAt(1280 - 10, 20))).isTrue();
    }

    @Test
    @DisplayName("메뉴 막대에 가로 글루가 있어 FlatLaf 가 막대를 창 버튼까지 늘린다")
    void hasHorizontalGlue() {
        // when
        Parts parts = parts(1, 1280);

        // then
        boolean glue = false;
        for (Component child : parts.bar().getComponents()) {
            glue |= child instanceof Box.Filler && child.getMaximumSize().width >= Short.MAX_VALUE;
        }
        assertThat(glue).isTrue();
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

    private static boolean caption(Component component) {
        return component instanceof javax.swing.JComponent c
                && Boolean.TRUE.equals(c.getClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION));
    }
}
