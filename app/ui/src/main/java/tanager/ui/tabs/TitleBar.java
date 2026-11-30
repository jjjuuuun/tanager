package tanager.ui.tabs;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.Window;
import java.util.Objects;
import java.util.Optional;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JMenuBar;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import tanager.ui.brand.TitleBarLogo;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 제목 표시줄 한 줄(#181 · #255, ADR-0006 개정 시안 A): 로고 칸 {@value #LOGO_SLOT} · 탭 막대 · 끌 곳 {@value #SEARCH_GAP} · 검색 · 설정 ·
 * 끌 곳 {@value #CAPTION_RESERVE}. FlatLaf 창 장식이 이 메뉴 막대를 제목 표시줄 안에 끼우고, 가로 글루가 있어 막대를 창 버튼까지 늘린다.
 *
 * <p>검색은 창 가운데에 둔다. 탭이 밀고 들어오면 오른쪽으로 비켜나고, 탭이 넘치면 탭 막대만 줄어든다(‹ › 스크롤) — 검색 · 설정 · 끌 곳 · 창 버튼은
 * 가려지지 않는다. 빈 곳은 모두 창을 끄는 제목 표시줄이다. EDT 에서만 만진다.
 */
public final class TitleBar {
    /** 로고 칸 폭(로고 Y6, #114). */
    static final int LOGO_SLOT = TitleBarLogo.SLOT_WIDTH;
    /** 탭과 검색 사이에 늘 비워 두는 끌 곳. */
    static final int SEARCH_GAP = 8;
    /** 창 버튼 앞에 늘 비워 두는 끌 곳. */
    static final int CAPTION_RESERVE = 48;

    /** 가로 한 구간(막대 좌표). */
    record Span(int x, int width) {
        int end() {
            return x + width;
        }
    }

    /** 탭 막대 · 검색 · 설정의 자리. */
    record Placement(Span tabs, Span search, Span settings) {}

    private final TabBar tabs;
    private final TitleSearch search;
    private final JComponent settings;
    private final JComponent logo = logo();
    private final JComponent beforeSearch = glue();
    private final JComponent afterSearch = glue();
    private final JComponent reserve = captionSpace(CAPTION_RESERVE);

    public TitleBar(TabBar tabs, TitleSearch search, JComponent settings) {
        this.tabs = Objects.requireNonNull(tabs, "tabs");
        this.search = Objects.requireNonNull(search, "search");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    /** 창의 메뉴 막대로 놓을 제목 표시줄. 한 번 부른다. */
    public JMenuBar menuBar() {
        JMenuBar bar = new JMenuBar();
        bar.setOpaque(false);
        bar.setBorder(new EmptyBorder(0, 0, 0, 0));
        bar.setLayout(new Layout());
        bar.add(logo);
        bar.add(tabs.component());
        bar.add(beforeSearch);
        bar.add(search.component());
        bar.add(afterSearch);
        bar.add(settings);
        bar.add(reserve);
        return bar;
    }

    /** 제목 표시줄 아래 1px 경계선 — 본문(콘텐츠 영역) 위 변에 둔다. 창 버튼 아래까지 창 폭 전체에 이어진다. */
    public static Border underline() {
        return Themed.line(1, 0, 0, 0, ColorToken.BORDER);
    }

    /**
     * 폭 {@code width} 의 막대에서 자리를 정한다.
     *
     * @param center 창 가운데(막대 좌표)
     */
    static Placement place(int width, int center, int tabsPreferred, int searchWidth, int settingsWidth) {
        Span settingsSpan = new Span(width - CAPTION_RESERVE - settingsWidth, settingsWidth);
        int searchMax = settingsSpan.x() - searchWidth;
        int tabsWidth = Math.max(0, Math.min(tabsPreferred, searchMax - SEARCH_GAP - LOGO_SLOT));
        Span tabsSpan = new Span(LOGO_SLOT, tabsWidth);
        // 가운데가 먼저, 그다음 설정을 덮지 않기, 마지막으로 탭 끝 + 끌 곳(가장 강하다)
        int searchX = Math.max(tabsSpan.end() + SEARCH_GAP, Math.min(center - searchWidth / 2, searchMax));
        return new Placement(tabsSpan, new Span(searchX, searchWidth), settingsSpan);
    }

    // 로고 칸도 빈칸처럼 창을 끌 수 있다
    private static JComponent logo() {
        TitleBarLogo logo = new TitleBarLogo(TabBar.HEIGHT);
        logo.putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        return logo;
    }

    // 창을 끌 수 있는 고정 폭 빈칸
    private static JComponent captionSpace(int width) {
        JComponent space = (JComponent) Box.createRigidArea(new Dimension(width, TabBar.HEIGHT));
        space.putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        return space;
    }

    // FlatLaf 는 최대 폭이 끝없는 Box.Filler 가 있으면 메뉴 막대를 창 버튼까지 늘린다
    private static JComponent glue() {
        JComponent glue = (JComponent) Box.createHorizontalGlue();
        glue.putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        return glue;
    }

    /** {@link #place} 대로 놓는다. 창 폭은 창에서(없으면 막대 폭), 창 가운데는 루트 기준으로 구한다. */
    private final class Layout implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {}

        @Override
        public void removeLayoutComponent(Component comp) {}

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            int width = LOGO_SLOT
                    + tabs.component().getPreferredSize().width
                    + SEARCH_GAP
                    + search.component().getPreferredSize().width
                    + settings.getPreferredSize().width
                    + CAPTION_RESERVE;
            Insets in = parent.getInsets();
            return new Dimension(width + in.left + in.right, TabBar.HEIGHT + in.top + in.bottom);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return preferredLayoutSize(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            int width = parent.getWidth();
            int height = TabBar.HEIGHT;
            search.fit(Optional.ofNullable(SwingUtilities.getWindowAncestor(parent))
                    .map(Window::getWidth)
                    .orElse(width));
            Placement at = place(
                    width,
                    center(parent),
                    tabs.component().getPreferredSize().width,
                    search.component().getPreferredSize().width,
                    settings.getPreferredSize().width);
            int searchY = (height - TitleSearch.HEIGHT) / 2;
            logo.setBounds(0, 0, LOGO_SLOT, height);
            tabs.component().setBounds(at.tabs().x(), 0, at.tabs().width(), height);
            beforeSearch.setBounds(
                    at.tabs().end(), 0, at.search().x() - at.tabs().end(), height);
            search.component().setBounds(at.search().x(), searchY, at.search().width(), TitleSearch.HEIGHT);
            afterSearch.setBounds(
                    at.search().end(), 0, at.settings().x() - at.search().end(), height);
            settings.setBounds(at.settings().x(), 0, at.settings().width(), height);
            reserve.setBounds(at.settings().end(), 0, CAPTION_RESERVE, height);
        }

        // 막대는 창 왼쪽(아이콘 칸)에서 조금 떨어져 시작한다 — 창 가운데를 막대 좌표로 바꾼다
        private int center(Container parent) {
            JRootPane root = SwingUtilities.getRootPane(parent);
            if (root == null) {
                return parent.getWidth() / 2;
            }
            Point origin = SwingUtilities.convertPoint(parent, 0, 0, root);
            return root.getWidth() / 2 - origin.x;
        }
    }
}
