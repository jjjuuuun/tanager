package tanager.ui.usage;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Objects;
import javax.swing.JComponent;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/** 사용률 막대 하나. 색은 그릴 때 토큰에서 읽는다. */
final class UsageBar extends JComponent {
    private static final int WIDTH = 200;
    private static final int HEIGHT = 8;

    private final double ratio;
    private final ColorToken color;

    UsageBar(double ratio, ColorToken color) {
        this.ratio = ratio;
        this.color = Objects.requireNonNull(color, "color");
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(WIDTH, HEIGHT);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int y = (getHeight() - HEIGHT) / 2;
            g2.setColor(ThemeColors.get(ColorToken.BORDER));
            g2.fillRoundRect(0, y, getWidth(), HEIGHT, HEIGHT, HEIGHT);
            int filled = (int) Math.round(getWidth() * ratio);
            if (filled > 0) {
                g2.setColor(ThemeColors.get(color));
                g2.fillRoundRect(0, y, Math.max(HEIGHT, filled), HEIGHT, HEIGHT, HEIGHT);
            }
        } finally {
            g2.dispose();
        }
    }
}
