package tanager.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Objects;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 레일 · 사이드바 · 메인(탭 줄과 터미널) 영역을 한 줄에 놓고, 사이드바와 메인 영역 사이 경계를 끌어 사이드바 폭을 바꾼다(#294).
 *
 * <p>창 분할 경계 끌기와 같은 원칙(CLAUDE.md "레이아웃"): 끄는 동안은 강조색 선으로 미리 보이고 폭 · 셸 크기는 놓을 때 한 번만 바꾼다. 경계
 * 더블클릭은 기본 폭. 판정 · 제한은 {@link SidebarWidth}. 경계 선 자체는 사이드바 화면의 오른쪽 테두리(테마 {@code border})이고, 끌 수 있는
 * 손잡이는 그 좌우를 덮는 투명한 컴포넌트다. 사이드바가 접혀 있거나 접히는 중이면 손잡이가 없다. EDT 에서만 쓴다.
 */
final class SidebarSplit {
    private static final int PREVIEW = 2;

    private final JComponent rail;
    private final SidebarSlot slot;
    private final JComponent main;
    private final Runnable onResized;
    private final JPanel row = new Row();
    private final JComponent sash = new JPanel();
    private final JComponent preview = new Preview();
    // 끄는 중: 누른 화면 x 와 그때 보이던 폭
    private int startX;
    private int startWidth;
    private boolean dragging;

    /**
     * @param onResized 폭이 바뀌었을 때(놓기 · 더블클릭 · 넓게 · 좁게) — 기록할 때
     */
    SidebarSplit(JComponent rail, SidebarSlot slot, JComponent main, Runnable onResized) {
        this.rail = Objects.requireNonNull(rail, "rail");
        this.slot = Objects.requireNonNull(slot, "slot");
        this.main = Objects.requireNonNull(main, "main");
        this.onResized = Objects.requireNonNull(onResized, "onResized");
        row.setOpaque(false);
        sash.setOpaque(false);
        sash.setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
        sash.setToolTipText(Msg.SIDEBAR_RESIZE.text());
        Drag drag = new Drag();
        sash.addMouseListener(drag);
        sash.addMouseMotionListener(drag);
        preview.setVisible(false);
        // 앞에 넣은 컴포넌트가 위에 그려지고 마우스를 먼저 받는다 — 미리보기 선 · 손잡이가 사이드바 · 메인 영역 위에 온다
        row.add(preview);
        row.add(sash);
        row.add(rail);
        row.add(slot.component());
        row.add(main);
    }

    /** 메인 창에 놓을 컴포넌트. */
    JComponent component() {
        return row;
    }

    /** 보기 메뉴 · 명령 팔레트: 한 칸 넓게. 사이드바가 접혀 있으면 아무 일도 없다. */
    void wider() {
        if (slot.shown()) {
            commit(SidebarWidth.wider(shownWidth(), row.getWidth(), railWidth()));
        }
    }

    /** 보기 메뉴 · 명령 팔레트: 한 칸 좁게. 사이드바가 접혀 있으면 아무 일도 없다. */
    void narrower() {
        if (slot.shown()) {
            commit(SidebarWidth.narrower(shownWidth(), row.getWidth(), railWidth()));
        }
    }

    /** 경계를 끄는 손잡이(테스트). */
    JComponent sash() {
        return sash;
    }

    /** 끄는 동안의 미리보기 선(테스트). */
    JComponent preview() {
        return preview;
    }

    private void commit(int width) {
        if (slot.resize(width)) {
            onResized.run();
        }
    }

    private int railWidth() {
        return rail.getPreferredSize().width;
    }

    // 지금 보이는 사이드바 폭 — 창이 좁으면 저장된 폭보다 좁다
    private int shownWidth() {
        return SidebarWidth.limit(slot.width(), row.getWidth(), railWidth());
    }

    private void placePreview(int width) {
        preview.setBounds(railWidth() + width - PREVIEW / 2, 0, PREVIEW, row.getHeight());
        preview.setVisible(true);
        row.repaint();
    }

    /** 손잡이 끌기: 누른 곳에서 얼마나 옮겼는지로 폭을 정한다. 움직이지 않고 놓으면(클릭) 폭을 그대로 둔다. */
    private final class Drag extends MouseAdapter {
        @Override
        public void mousePressed(MouseEvent e) {
            if (!SwingUtilities.isLeftMouseButton(e)) {
                return;
            }
            startX = e.getXOnScreen();
            startWidth = shownWidth();
            dragging = true;
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            if (dragging) {
                placePreview(next(e));
            }
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            if (!dragging) {
                return;
            }
            dragging = false;
            preview.setVisible(false);
            row.repaint();
            if (e.getXOnScreen() != startX) {
                commit(next(e));
            }
        }

        @Override
        public void mouseClicked(MouseEvent e) {
            if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                commit(SidebarWidth.limit(SidebarWidth.DEFAULT, row.getWidth(), railWidth()));
            }
        }

        private int next(MouseEvent e) {
            return SidebarWidth.dragged(startWidth, e.getXOnScreen() - startX, row.getWidth(), railWidth());
        }
    }

    /** 레일 · 사이드바 · 메인 영역을 왼쪽부터 놓고, 손잡이를 사이드바 오른쪽 경계에 겹친다. */
    private final class Row extends JPanel {
        Row() {
            setLayout(new RowLayout());
        }

        // 손잡이 · 미리보기 선이 다른 컴포넌트와 겹친다
        @Override
        public boolean isOptimizedDrawingEnabled() {
            return false;
        }
    }

    private final class RowLayout implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {}

        @Override
        public void removeLayoutComponent(Component comp) {}

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            Dimension center = main.getPreferredSize();
            int side = slot.component().isVisible() ? slot.width() : 0;
            return new Dimension(railWidth() + side + center.width, center.height);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            Dimension center = main.getMinimumSize();
            int side = slot.component().isVisible() ? SidebarWidth.MIN : 0;
            return new Dimension(railWidth() + side + center.width, center.height);
        }

        @Override
        public void layoutContainer(Container parent) {
            int height = parent.getHeight();
            int railWidth = railWidth();
            // 접히는 전환 중에도 자리 폭은 그대로다(SidebarSlot) — 다 접힌 뒤 자리가 숨으면 0
            int side = slot.component().isVisible() ? shownWidth() : 0;
            rail.setBounds(0, 0, railWidth, height);
            slot.component().setBounds(railWidth, 0, side, height);
            int edge = railWidth + side;
            main.setBounds(edge, 0, Math.max(0, parent.getWidth() - edge), height);
            sash.setVisible(side > 0 && slot.shown());
            Rectangle grip = SidebarWidth.grip(edge, height);
            sash.setBounds(grip);
        }
    }

    /** 끄는 동안의 미리보기 선(2px 강조색). */
    private static final class Preview extends JComponent {
        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(ThemeColors.get(ColorToken.ACCENT));
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }
}
