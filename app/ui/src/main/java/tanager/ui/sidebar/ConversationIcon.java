package tanager.ui.sidebar;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;
import java.util.Optional;
import javax.swing.Icon;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 말풍선 아이콘(시안 B, ADR-0006 개정 #203 — 컬러 이모지 대신 직접 그린다). 묶음 줄 앞 14px, 폴더 줄 오른쪽 12px + 대화 수. 색은 테마
 * 토큰이고 그릴 때 읽는다(테마를 바꿔도 따라간다).
 */
final class ConversationIcon implements Icon {
    private static final float STROKE = 1.3f;
    private static final int COUNT_GAP = 3;

    private final int size;
    private final Optional<String> count;
    private final Font font;
    private final int countWidth;
    private final int ascent;
    private final int textHeight;
    private final int height;

    private ConversationIcon(int size, Optional<String> count, Font font, FontMetrics metrics) {
        this.size = size;
        this.count = Objects.requireNonNull(count, "count");
        this.font = Objects.requireNonNull(font, "font");
        this.countWidth = count.map(c -> COUNT_GAP + metrics.stringWidth(c)).orElse(0);
        this.ascent = metrics.getAscent();
        this.textHeight = metrics.getHeight();
        this.height = Math.max(size, metrics.getHeight());
    }

    /** 묶음 줄 앞의 말풍선. */
    static ConversationIcon group(Font font, FontMetrics metrics) {
        return new ConversationIcon(14, Optional.empty(), font, metrics);
    }

    /** 폴더 줄 오른쪽의 Claude 사용 표시 — 대화가 있으면 그 수를 뒤에 쓴다. {@code metrics} 는 {@code font}(12px)의 것. */
    static ConversationIcon claudeUse(int conversations, Font font, FontMetrics metrics) {
        Optional<String> count = conversations > 0 ? Optional.of(Integer.toString(conversations)) : Optional.empty();
        return new ConversationIcon(12, count, font, metrics);
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(ThemeColors.get(ColorToken.MUTED));
            g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            float top = y + (height - size) / 2f;
            float pad = size * 0.1f;
            float w = size - 2 * pad;
            float h = size * 0.62f;
            g2.draw(new RoundRectangle2D.Float(x + pad, top + pad, w, h, size * 0.35f, size * 0.35f));
            // 왼쪽 아래로 꼬리
            Path2D tail = new Path2D.Float();
            tail.moveTo(x + pad + w * 0.25f, top + pad + h);
            tail.lineTo(x + pad + w * 0.15f, top + size - pad);
            tail.lineTo(x + pad + w * 0.5f, top + pad + h);
            g2.draw(tail);
            if (count.isPresent()) {
                g2.setFont(font);
                g2.drawString(count.get(), x + size + COUNT_GAP, y + (height - textHeight) / 2 + ascent);
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return size + countWidth;
    }

    @Override
    public int getIconHeight() {
        return height;
    }
}
