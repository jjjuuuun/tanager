package tanager.ui.sidebar;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.util.Objects;
import java.util.Optional;
import javax.swing.Icon;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 대화를 처음 읽는 중 표시(#387) — 폴더 · 환경 줄 오른쪽에 말풍선 대신 놓는다. 도는 모양(4분의 3 원호, {@code turn} 바퀴만큼 돌린다) 또는
 * 애니메이션을 껐을 때의 작은 글자. 색은 테마 토큰이고 그릴 때 읽는다.
 */
final class LoadingIcon implements Icon {
    private static final int SIZE = 12;
    private static final float STROKE = 1.5f;
    private static final double SWEEP = 270;

    private final double turn;
    private final Optional<String> text;
    private final Optional<Font> font;
    private final int width;
    private final int height;
    private final int ascent;

    private LoadingIcon(double turn, Optional<String> text, Optional<Font> font, int width, int height, int ascent) {
        this.turn = turn;
        this.text = text;
        this.font = font;
        this.width = width;
        this.height = height;
        this.ascent = ascent;
    }

    /** {@code turn}(0..1 바퀴)만큼 돌린 원호. */
    static LoadingIcon spinning(double turn) {
        return new LoadingIcon(turn, Optional.empty(), Optional.empty(), SIZE, SIZE, 0);
    }

    /** 글자만. {@code metrics} 는 {@code font}(12px)의 것. */
    static LoadingIcon text(String text, Font font, FontMetrics metrics) {
        Objects.requireNonNull(text, "text");
        return new LoadingIcon(
                0,
                Optional.of(text),
                Optional.of(font),
                metrics.stringWidth(text),
                Math.max(SIZE, metrics.getHeight()),
                metrics.getAscent());
    }

    /** 글자로 그리면 그 글자(테스트 · 접근성). 도는 모양이면 empty. */
    Optional<String> text() {
        return text;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(ThemeColors.get(ColorToken.MUTED));
            if (text.isPresent()) {
                g2.setFont(font.orElseThrow());
                g2.drawString(text.get(), x, y + (height - ascent) / 2 + ascent - 1);
                return;
            }
            g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double pad = STROKE + 0.5;
            double start = 90 - turn * 360;
            g2.draw(new Arc2D.Double(x + pad, y + pad, SIZE - 2 * pad, SIZE - 2 * pad, start, -SWEEP, Arc2D.OPEN));
        } finally {
            g2.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return width;
    }

    @Override
    public int getIconHeight() {
        return height;
    }
}
