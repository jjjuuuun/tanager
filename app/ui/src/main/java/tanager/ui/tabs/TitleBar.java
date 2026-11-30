package tanager.ui.tabs;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.Window;
import java.util.List;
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
 * 제목 표시줄 한 줄(#273, ADR-0006 개정 창 구성 A): 로고 칸 {@value #LOGO_SLOT} → 메뉴 단어 → (창 가운데) 찾기 상자 → 패널 토글 → 창 버튼 앞
 * {@value #CAPTION_GAP}. 탭은 터미널 영역 위 탭 줄로 내려갔고, "Tanager" 글자는 OS 창 제목(작업 표시줄 · Alt+Tab)에만 남는다. FlatLaf 창
 * 장식이 이 메뉴 막대를 제목 표시줄 안에 끼우고, 가로 글루가 있어 막대를 창 버튼까지 늘린다.
 *
 * <p>찾기 상자는 창 가운데에 둔다. 메뉴가 밀고 들어오면 오른쪽으로 비켜나고, 토글 앞 {@value #SEARCH_GAP} 은 늘 남긴다. 빈 곳은 모두 창을 끄는
 * 제목 표시줄이다. EDT 에서만 만진다.
 */
public final class TitleBar {
    /** 제목 표시줄 높이. */
    public static final int HEIGHT = 40;
    /** 로고 칸 폭(로고 Y6, #114). */
    static final int LOGO_SLOT = TitleBarLogo.SLOT_WIDTH;
    /** 찾기 상자 양옆에 늘 비워 두는 끌 곳. */
    static final int SEARCH_GAP = 8;
    /** 패널 토글과 창 버튼 사이. */
    static final int CAPTION_GAP = 8;
    /** 메뉴 칸 높이. */
    static final int MENU_HEIGHT = 28;

    /** 가로 한 구간(막대 좌표). */
    record Span(int x, int width) {
        int end() {
            return x + width;
        }
    }

    /** 메뉴 · 찾기 · 토글의 자리. */
    record Placement(Span menus, Span search, Span toggles) {}

    private final List<JComponent> menus;
    private final TitleSearch search;
    private final JComponent toggles;
    private final JComponent logo = logo();
    private final JComponent beforeSearch = glue();
    private final JComponent afterSearch = glue();
    private final JComponent reserve = captionSpace(CAPTION_GAP);

    /** @param menus 메뉴 단어(왼쪽부터) */
    public TitleBar(List<JComponent> menus, TitleSearch search, JComponent toggles) {
        this.menus = List.copyOf(menus);
        this.search = Objects.requireNonNull(search, "search");
        this.toggles = Objects.requireNonNull(toggles, "toggles");
    }

    /** 창의 메뉴 막대로 놓을 제목 표시줄. 한 번 부른다. */
    public JMenuBar menuBar() {
        JMenuBar bar = new JMenuBar();
        bar.setOpaque(false);
        bar.setBorder(new EmptyBorder(0, 0, 0, 0));
        bar.setLayout(new Layout());
        bar.add(logo);
        for (JComponent menu : menus) {
            bar.add(menu);
        }
        bar.add(beforeSearch);
        bar.add(search.component());
        bar.add(afterSearch);
        bar.add(toggles);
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
    static Placement place(int width, int center, int menusWidth, int searchWidth, int togglesWidth) {
        Span menuSpan = new Span(LOGO_SLOT, menusWidth);
        Span toggleSpan = new Span(width - CAPTION_GAP - togglesWidth, togglesWidth);
        int searchMax = toggleSpan.x() - SEARCH_GAP - searchWidth;
        // 가운데가 먼저, 그다음 토글 앞 끌 곳, 마지막으로 메뉴 끝 + 끌 곳(가장 강하다)
        int searchX = Math.max(menuSpan.end() + SEARCH_GAP, Math.min(center - searchWidth / 2, searchMax));
        return new Placement(menuSpan, new Span(searchX, searchWidth), toggleSpan);
    }

    // 로고 칸도 빈칸처럼 창을 끌 수 있다
    private static JComponent logo() {
        TitleBarLogo logo = new TitleBarLogo(HEIGHT);
        logo.putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        return logo;
    }

    // 창을 끌 수 있는 고정 폭 빈칸
    private static JComponent captionSpace(int width) {
        JComponent space = (JComponent) Box.createRigidArea(new Dimension(width, HEIGHT));
        space.putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        return space;
    }

    // FlatLaf 는 최대 폭이 끝없는 Box.Filler 가 있으면 메뉴 막대를 창 버튼까지 늘린다
    private static JComponent glue() {
        JComponent glue = (JComponent) Box.createHorizontalGlue();
        glue.putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        return glue;
    }

    private int menusWidth() {
        int width = 0;
        for (JComponent menu : menus) {
            width += menu.getPreferredSize().width;
        }
        return width;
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
                    + menusWidth()
                    + SEARCH_GAP
                    + search.component().getPreferredSize().width
                    + SEARCH_GAP
                    + toggles.getPreferredSize().width
                    + CAPTION_GAP;
            Insets in = parent.getInsets();
            return new Dimension(width + in.left + in.right, HEIGHT + in.top + in.bottom);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return preferredLayoutSize(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            int width = parent.getWidth();
            search.fit(Optional.ofNullable(SwingUtilities.getWindowAncestor(parent))
                    .map(Window::getWidth)
                    .orElse(width));
            Dimension toggleSize = toggles.getPreferredSize();
            Placement at = place(
                    width, center(parent), menusWidth(), search.component().getPreferredSize().width, toggleSize.width);
            logo.setBounds(0, 0, LOGO_SLOT, HEIGHT);
            int x = at.menus().x();
            int menuY = (HEIGHT - MENU_HEIGHT) / 2;
            for (JComponent menu : menus) {
                int menuWidth = menu.getPreferredSize().width;
                menu.setBounds(x, menuY, menuWidth, MENU_HEIGHT);
                x += menuWidth;
            }
            beforeSearch.setBounds(
                    at.menus().end(), 0, at.search().x() - at.menus().end(), HEIGHT);
            search.component()
                    .setBounds(
                            at.search().x(),
                            (HEIGHT - TitleSearch.HEIGHT) / 2,
                            at.search().width(),
                            TitleSearch.HEIGHT);
            afterSearch.setBounds(
                    at.search().end(), 0, at.toggles().x() - at.search().end(), HEIGHT);
            toggles.setBounds(
                    at.toggles().x(),
                    (HEIGHT - toggleSize.height) / 2,
                    at.toggles().width(),
                    toggleSize.height);
            reserve.setBounds(at.toggles().end(), 0, CAPTION_GAP, HEIGHT);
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
