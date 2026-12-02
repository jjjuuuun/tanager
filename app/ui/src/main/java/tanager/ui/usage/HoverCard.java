package tanager.ui.usage;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Objects;
import java.util.Optional;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import tanager.ui.theme.Themed;

/**
 * 아이콘에 마우스를 올리거나 누르면 그 오른쪽에 뜨는 카드(#326). 툴팁과 달리 카드 안의 단추를 누를 수 있게 마우스가 카드로 옮겨 가도 남고, 둘 다 벗어나면
 * 잠깐 뒤 사라진다. 창의 {@code JLayeredPane} 에 얹는다 — 메뉴 팝업을 쓰면 터미널의 첫 클릭 · Esc 를 먹는다. 포커스를 옮기지 않는다. EDT 에서만 쓴다.
 */
final class HoverCard {
    private static final int SHOW_DELAY = 250;
    private static final int WATCH_INTERVAL = 150;
    /** 아이콘과 카드 사이. 마우스가 지나는 동안 사라지지 않게 좁다. */
    private static final int GAP = 4;

    private final JComponent owner;
    private final JComponent card;
    private final Runnable beforeShow;
    private final Timer showTimer;
    private final Timer watch;
    private int outside;
    private Object styledWith = UIManager.getLookAndFeel();

    /** @param beforeShow 띄우기 직전에 부른다(시각 글자를 새로 쓰게) */
    HoverCard(JComponent owner, JComponent card, Runnable beforeShow) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.card = Objects.requireNonNull(card, "card");
        this.beforeShow = Objects.requireNonNull(beforeShow, "beforeShow");
        this.showTimer = new Timer(SHOW_DELAY, e -> show());
        showTimer.setRepeats(false);
        this.watch = new Timer(WATCH_INTERVAL, e -> hideWhenLeft());
        // 카드 뒤(터미널)로 마우스 일이 새지 않게 — Swing 은 듣는 컴포넌트가 없으면 아래로 보낸다
        card.addMouseListener(new MouseAdapter() {});
        owner.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (!shown()) {
                    showTimer.restart();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                showTimer.stop();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                showTimer.stop();
                show();
            }
        });
    }

    boolean shown() {
        return card.getParent() != null;
    }

    void show() {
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
        root.getLayeredPane().add(card, JLayeredPane.POPUP_LAYER);
        place();
        outside = 0;
        watch.start();
    }

    /** 내용이 바뀌었다 — 떠 있으면 크기 · 자리를 다시 맞춘다. */
    void place() {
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

    void hide() {
        watch.stop();
        if (card.getParent() instanceof JLayeredPane layers) {
            Rectangle covered = card.getBounds();
            layers.remove(card);
            layers.repaint(covered);
        }
    }

    // 두 번 잇따라 밖이면 벗어난 것이다 — 아이콘과 카드 사이를 지나는 순간에 사라지지 않게
    private void hideWhenLeft() {
        Optional<Point> mouse = Optional.ofNullable(MouseInfo.getPointerInfo()).map(PointerInfo::getLocation);
        boolean inside = mouse.isPresent() && (over(owner, mouse.get()) || over(card, mouse.get()));
        outside = inside ? 0 : outside + 1;
        if (outside >= 2 || !owner.isShowing()) {
            hide();
        }
    }

    private static boolean over(Component component, Point screen) {
        if (!component.isShowing()) {
            return false;
        }
        Point local = new Point(screen);
        SwingUtilities.convertPointFromScreen(local, component);
        return component.contains(local);
    }
}
