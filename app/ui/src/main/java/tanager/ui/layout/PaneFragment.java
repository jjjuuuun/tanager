package tanager.ui.layout;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Optional;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 머리줄을 끄는 동안 마우스를 따라오는 머리줄 조각(#255, ADR-0006 개정 시안 A — "끄는 동안 머리줄은 작은 조각으로 따라온다"). 끌기를 시작할 때 창
 * 위쪽 머리줄을 한 번 찍어 두고, 반투명하게 그린 뒤 강조색 테두리를 두른다. 마우스는 받지 않는다 — 놓을 곳 판정은 화면 좌표로 따로 한다.
 */
final class PaneFragment extends JComponent {
    /** 끌기 손잡이 표시(client property). 머리줄 높이는 창 안에서 가장 바깥 손잡이의 아래 변이다. */
    static final String HANDLE = "tanager.layout.dragHandle";

    private static final float ALPHA = 0.85f;

    private final transient BufferedImage image;

    private PaneFragment(BufferedImage image, int width, int height) {
        this.image = image;
        setOpaque(false);
        setSize(width, height);
    }

    /**
     * 창 {@code pane} 의 머리줄 조각. {@code pressed} 는 누른 손잡이다. 폭은 창 폭과 {@code maxWidth} 중 작은 쪽. 머리줄 높이를 모르거나 창이
     * 비어 있으면 없다.
     */
    static Optional<PaneFragment> of(JComponent pane, Component pressed, int maxWidth) {
        Optional<Component> header = outermostHandle(pane, pressed);
        if (header.isEmpty()) {
            return Optional.empty();
        }
        Component top = header.get();
        int height = SwingUtilities.convertPoint(top.getParent(), 0, top.getY() + top.getHeight(), pane).y;
        int width = Math.min(pane.getWidth(), maxWidth);
        if (width <= 0 || height <= 0) {
            return Optional.empty();
        }
        return Optional.of(new PaneFragment(snapshot(pane, width, height), width, height));
    }

    // pressed 에서 창까지 올라가며 손잡이 표시가 있는 가장 바깥 조상
    private static Optional<Component> outermostHandle(JComponent pane, Component pressed) {
        Optional<Component> found = Optional.empty();
        for (Component c = pressed; c != null && c != pane; c = c.getParent()) {
            if (c instanceof JComponent j && Boolean.TRUE.equals(j.getClientProperty(HANDLE))) {
                found = Optional.of(c);
            }
        }
        return found;
    }

    // 고해상도 화면에서도 흐리지 않게 화면 배율로 찍는다
    private static BufferedImage snapshot(JComponent pane, int width, int height) {
        double scale = Optional.ofNullable(pane.getGraphicsConfiguration())
                .map(GraphicsConfiguration::getDefaultTransform)
                .map(transform -> transform.getScaleX())
                .orElse(1.0);
        BufferedImage image = new BufferedImage(
                (int) Math.ceil(width * scale), (int) Math.ceil(height * scale), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            g.clipRect(0, 0, width, height);
            pane.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    @Override
    public boolean contains(int x, int y) {
        return false;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            int arc = UIManager.getInt("Tanager.pane.arc");
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            Graphics2D face = (Graphics2D) g2.create();
            try {
                face.clip(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), arc, arc));
                face.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ALPHA));
                face.drawImage(image, 0, 0, getWidth(), getHeight(), null);
            } finally {
                face.dispose();
            }
            g2.setColor(ThemeColors.get(ColorToken.ACCENT));
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
        } finally {
            g2.dispose();
        }
    }
}
