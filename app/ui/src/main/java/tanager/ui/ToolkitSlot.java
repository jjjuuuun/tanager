package tanager.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import tanager.domain.workspace.PanelState;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Animator;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 도구함 패널이 놓이는 오른쪽 자리(Ctrl+Shift+K, #217). 보이기 · 숨기기는 패널을 오른쪽으로 밀어 넣고 빼는 전환이고, 왼쪽 경계를 끌어 폭을 {@value
 * #MIN_WIDTH} ~ {@value #MAX_WIDTH} 로 바꾼다(ADR-0006 개정 #203).
 *
 * <p>{@link SidebarSlot} 과 같은 원칙: 전환 · 끌기 중에는 자리 폭을 바꾸지 않는다 — 터미널 창들과 셸 크기가 프레임마다 바뀌지 않게. 끄는 동안은
 * 강조색 선으로 미리 보이고 놓을 때 한 번만 바꾼다. EDT 에서만 쓴다.
 */
final class ToolkitSlot {
    static final int MIN_WIDTH = 200;
    static final int MAX_WIDTH = 400;
    // 왼쪽 경계의 끌 수 있는 폭
    private static final int GRIP = 4;
    private static final int PREVIEW = 2;

    private final JPanel slot = new JPanel(new SlideLayout());
    private final JComponent panel;
    private final JComponent grip = new JPanel();
    private final Animator slide;
    private int width;
    private double shownFraction;
    private boolean shown;
    private Runnable onResized = () -> {};

    /** 저장된 표시 여부 · 폭으로(#180). 접혀 있으면 전환 없이 숨긴 채 시작한다. */
    ToolkitSlot(JComponent panel, Supplier<Motion> motion, PanelState state) {
        this.panel = Objects.requireNonNull(panel, "panel");
        Objects.requireNonNull(state, "state");
        this.width = Math.clamp(state.width(), MIN_WIDTH, MAX_WIDTH);
        this.shown = state.visible();
        this.shownFraction = shown ? 1 : 0;
        this.slide = new Animator(motion, shownFraction, this::reveal);
        slot.setOpaque(false);
        grip.setOpaque(false);
        grip.setCursor(Cursor.getPredefinedCursor(Cursor.W_RESIZE_CURSOR));
        grip.setToolTipText(Msg.TOOLKIT_RESIZE.text());
        new GripDrag().install(grip);
        // 손잡이가 패널 위에 오도록 먼저 넣는다(앞 컴포넌트가 위에 그려진다)
        slot.add(grip);
        slot.add(panel);
        slot.setVisible(shown);
        applyWidth();
    }

    /** 메인 창에 놓을 컴포넌트. */
    JComponent component() {
        return slot;
    }

    /** 끌기를 놓아 폭이 바뀌었을 때(기록할 때). */
    void onResized(Runnable action) {
        this.onResized = Objects.requireNonNull(action, "action");
    }

    /** 보이는 쪽으로 가고 있거나 보이는가. */
    boolean shown() {
        return shown;
    }

    /** 저장할 표시 여부 · 폭. */
    PanelState state() {
        return new PanelState(shown, width);
    }

    void toggle() {
        if (shown) {
            hide();
        } else {
            show();
        }
    }

    void show() {
        shown = true;
        if (!slot.isVisible()) {
            slot.setVisible(true);
            revalidateWindow();
        }
        slide.animateTo(1);
    }

    void hide() {
        shown = false;
        slide.animateTo(0, () -> {
            slot.setVisible(false);
            revalidateWindow();
        });
    }

    /** 패널이 보이는 비율(0..1)을 정하고 다시 놓는다. 자리 크기는 그대로다. */
    void reveal(double fraction) {
        shownFraction = fraction;
        slot.doLayout();
        slot.repaint();
    }

    /** 폭을 바꾼다(범위로 줄임). 바뀌었으면 창을 한 번 다시 놓고 알린다. */
    void resizeTo(int next) {
        int clamped = Math.clamp(next, MIN_WIDTH, MAX_WIDTH);
        if (clamped == width) {
            return;
        }
        width = clamped;
        applyWidth();
        revalidateWindow();
        onResized.run();
    }

    /** 왼쪽 경계를 {@code dx} 만큼 끈 뒤의 폭 — 왼쪽(음수)으로 끌면 넓어진다. 범위로 줄인다. */
    static int dragged(int startWidth, int dx) {
        return Math.clamp((long) startWidth - dx, MIN_WIDTH, MAX_WIDTH);
    }

    private void applyWidth() {
        panel.setPreferredSize(new Dimension(width, panel.getPreferredSize().height));
    }

    private void revalidateWindow() {
        Container parent = slot.getParent();
        if (parent != null) {
            parent.revalidate();
            parent.repaint();
        } else {
            slot.revalidate();
        }
    }

    /** 선호 크기는 패널 그대로, 패널은 보이는 비율만큼 왼쪽 끝부터 드러낸다(오른쪽으로 빠진다). */
    private final class SlideLayout implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {}

        @Override
        public void removeLayoutComponent(Component comp) {}

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return panel.getPreferredSize();
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(0, 0);
        }

        @Override
        public void layoutContainer(Container parent) {
            int slotWidth = parent.getWidth();
            int hidden = slotWidth - (int) Math.round(slotWidth * shownFraction);
            panel.setBounds(hidden, 0, slotWidth, parent.getHeight());
            grip.setBounds(hidden, 0, GRIP, parent.getHeight());
        }
    }

    /** 경계 끌기: 누른 곳에서 얼마나 옮겼는지로 폭을 정하고, 끄는 동안은 창 위 층에 미리보기 선만 그린다. */
    private final class GripDrag extends MouseAdapter {
        private int startX;
        private int startWidth;
        private Optional<Preview> preview = Optional.empty();

        void install(JComponent target) {
            target.addMouseListener(this);
            target.addMouseMotionListener(this);
        }

        @Override
        public void mousePressed(MouseEvent e) {
            if (!SwingUtilities.isLeftMouseButton(e)) {
                return;
            }
            startX = e.getXOnScreen();
            startWidth = width;
            JRootPane root = SwingUtilities.getRootPane(slot);
            if (root != null) {
                Preview line = new Preview();
                root.getLayeredPane().add(line, JLayeredPane.DRAG_LAYER);
                preview = Optional.of(line);
                place(e);
            }
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            place(e);
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            preview.ifPresent(line -> {
                Container layer = line.getParent();
                layer.remove(line);
                layer.repaint();
            });
            preview = Optional.empty();
            resizeTo(dragged(startWidth, e.getXOnScreen() - startX));
        }

        // 미리보기 선은 새 폭이 될 자리(자리 오른쪽 끝에서 새 폭만큼 왼쪽)에 놓는다
        private void place(MouseEvent e) {
            preview.ifPresent(line -> {
                int next = dragged(startWidth, e.getXOnScreen() - startX);
                Container layer = line.getParent();
                Point right = SwingUtilities.convertPoint(slot, slot.getWidth(), 0, layer);
                line.setBounds(right.x - next, right.y, PREVIEW, slot.getHeight());
                layer.repaint();
            });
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
