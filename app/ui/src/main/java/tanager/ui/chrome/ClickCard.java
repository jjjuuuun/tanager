package tanager.ui.chrome;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ComponentListener;
import java.awt.event.HierarchyListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Objects;
import java.util.Optional;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.JToolTip;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import tanager.ui.theme.Themed;

/**
 * 아이콘을 누르면 그 오른쪽에 뜨고, 다시 누르거나 카드 밖을 누르면 닫히는 카드(#326, #366). 창의 {@code JLayeredPane} 에 얹는다 — 메뉴 팝업을 쓰면
 * 터미널의 첫 클릭 · Esc 를 먹는다. 닫는 클릭은 듣기만 하고 누른 곳에 그대로 둔다. 포커스를 옮기지 않고 키를 듣지 않는다. 알림 카드(#391)도
 * 같은 동작이라 이것을 쓴다 — 그래서 사용률(usage) · 알림(notice) 어느 쪽에도 두지 않고 레일 단추 곁(chrome)에 둔다. EDT 에서만 쓴다.
 */
public final class ClickCard {
    /** 아이콘과 카드 사이. */
    private static final int GAP = 4;

    private final AbstractButton owner;
    private final JComponent card;
    private final Runnable beforeShow;
    private final AWTEventListener presses = this::pressed;
    private final HierarchyListener disappearing;
    private final ComponentListener resizing;
    private Optional<String> restingTip = Optional.empty();
    private Object styledWith = UIManager.getLookAndFeel();

    /** @param beforeShow 띄우기 직전에 부른다(시각 글자를 새로 쓰게) */
    public ClickCard(AbstractButton owner, JComponent card, Runnable beforeShow) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.card = Objects.requireNonNull(card, "card");
        this.beforeShow = Objects.requireNonNull(beforeShow, "beforeShow");
        // AWT 가 JLayeredPane 의 자식을 돌며 알리는 중이다 — 그 안에서 카드를 빼면 창을 닫을 때 IndexOutOfBoundsException 이 난다
        this.disappearing = e -> {
            if (!owner.isShowing()) {
                SwingUtilities.invokeLater(this::hideIfIconGone);
            }
        };
        this.resizing = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                place();
            }
        };
        // 카드 뒤(터미널)로 마우스 일이 새지 않게 — Swing 은 듣는 컴포넌트가 없으면 아래로 보낸다
        card.addMouseListener(new MouseAdapter() {});
        owner.addActionListener(e -> {
            if (shown()) {
                hide();
            } else {
                show();
            }
        });
    }

    /** 떠 있는가. */
    public boolean shown() {
        return card.getParent() != null;
    }

    /** 띄운다. 이미 떠 있거나 아이콘이 화면에 없으면 아무 일도 없다. */
    public void show() {
        JRootPane root = SwingUtilities.getRootPane(owner);
        if (shown() || root == null || !owner.isShowing()) {
            return;
        }
        if (styledWith != UIManager.getLookAndFeel()) {
            styledWith = UIManager.getLookAndFeel();
            SwingUtilities.updateComponentTreeUI(card);
            Themed.recolor(card);
        }
        beforeShow.run();
        JLayeredPane layers = root.getLayeredPane();
        layers.add(card, JLayeredPane.POPUP_LAYER);
        place();
        Toolkit.getDefaultToolkit().addAWTEventListener(presses, AWTEvent.MOUSE_EVENT_MASK);
        owner.addHierarchyListener(disappearing);
        layers.addComponentListener(resizing);
        // 아이콘 툴팁이 카드 위에 겹치지 않게 떠 있는 동안 쉰다
        restingTip = Optional.ofNullable(owner.getToolTipText());
        owner.setToolTipText(null);
    }

    /** 내용이 바뀌었다 — 떠 있으면 크기 · 자리를 다시 맞춘다. */
    public void place() {
        if (!(card.getParent() instanceof JLayeredPane layers)) {
            return;
        }
        Dimension size = card.getPreferredSize();
        Point icon = SwingUtilities.convertPoint(owner, 0, 0, layers);
        card.setBounds(bounds(
                new Rectangle(icon, owner.getSize()), size, new Dimension(layers.getWidth(), layers.getHeight())));
        card.validate();
        layers.repaint(card.getBounds());
    }

    /** 아이콘 오른쪽, 아래 끝을 맞춘다 — 레일 아래쪽 아이콘이라 위로 자란다. 창 안으로 들인다(순수). */
    static Rectangle bounds(Rectangle icon, Dimension size, Dimension area) {
        int x = Math.max(0, Math.min(icon.x + icon.width + GAP, area.width - size.width));
        int y = Math.max(0, Math.min(icon.y + icon.height - size.height, area.height - size.height));
        return new Rectangle(x, y, size.width, size.height);
    }

    /** 닫는다. 떠 있지 않으면 아무 일도 없다. */
    public void hide() {
        if (!(card.getParent() instanceof JLayeredPane layers)) {
            return;
        }
        Toolkit.getDefaultToolkit().removeAWTEventListener(presses);
        owner.removeHierarchyListener(disappearing);
        layers.removeComponentListener(resizing);
        restingTip.ifPresent(owner::setToolTipText);
        Rectangle covered = card.getBounds();
        layers.remove(card);
        layers.repaint(covered);
    }

    private void hideIfIconGone() {
        if (!owner.isShowing()) {
            hide();
        }
    }

    // 좌표가 아니라 누른 컴포넌트로 가른다 — 카드 위에 겹친 대화 상자를 누른 것은 카드 밖이다. 아이콘은 여기서 닫지 않는다: 누를 때 닫으면
    // 떼면서 버튼 동작이 다시 연다
    private void pressed(AWTEvent event) {
        if (event.getID() != MouseEvent.MOUSE_PRESSED || !(event.getSource() instanceof Component source)) {
            return;
        }
        Component target = tooltipOwner(source).orElse(source);
        if (!SwingUtilities.isDescendingFrom(target, card) && !SwingUtilities.isDescendingFrom(target, owner)) {
            hide();
        }
    }

    // 툴팁은 따로 된 창에 뜰 수 있고 그러면 그 창이 클릭을 받는다 — 툴팁이 설명하는 컴포넌트를 누른 것으로 본다. 아이콘이 든 창 자체는 툴팁 창이 아니다
    private Optional<Component> tooltipOwner(Component source) {
        if (SwingUtilities.isDescendingFrom(owner, source)) {
            return Optional.empty();
        }
        return tooltip(source).map(JToolTip::getComponent);
    }

    private static Optional<JToolTip> tooltip(Component from) {
        if (from instanceof JToolTip tip) {
            return Optional.of(tip);
        }
        if (from instanceof Container container) {
            for (Component child : container.getComponents()) {
                Optional<JToolTip> found = tooltip(child);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }
}
