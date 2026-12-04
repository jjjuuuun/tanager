package tanager.ui.notice;

import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Objects;
import java.util.Optional;
import javax.swing.Icon;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 레일 알림 아이콘(#391): {@link ChromeIcon} 의 종 · ⚠ 에 안 읽은 수 배지를 오른쪽 위에 얹는다. 배지는 주의 색(warn) 바탕에 header 색 글자 —
 * 두 색의 대비는 {@code SoftThemeTokensTest} 가 지킨다(단계 색 대 header).
 */
public final class NoticeIcon implements Icon {
    private static final int BADGE = 11;
    private static final float BADGE_FONT = 8.5f;

    private final ChromeIcon icon;
    private final Optional<String> badge;

    NoticeIcon(ChromeIcon.Shape shape, int size, Optional<ColorToken> tint, Optional<String> badge) {
        this.icon = new ChromeIcon(shape, size, tint);
        this.badge = Objects.requireNonNull(badge, "badge");
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        icon.paintIcon(c, g, x, y);
        if (badge.isEmpty()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Font font = c.getFont().deriveFont(Font.BOLD, BADGE_FONT);
            FontMetrics metrics = g2.getFontMetrics(font);
            String text = badge.get();
            int width = Math.max(BADGE, metrics.stringWidth(text) + 4);
            // 아이콘 오른쪽 위 모서리에 걸친다 — 버튼 칸(40)이 아이콘(16)보다 넓어 잘리지 않는다
            int left = x + getIconWidth() - BADGE / 2;
            int top = y - BADGE / 3;
            g2.setColor(ThemeColors.get(ColorToken.WARN));
            g2.fillRoundRect(left, top, width, BADGE, BADGE, BADGE);
            g2.setColor(ThemeColors.get(ColorToken.HEADER));
            g2.setFont(font);
            int baseline = top + (BADGE - metrics.getHeight()) / 2 + metrics.getAscent();
            g2.drawString(text, left + (width - metrics.stringWidth(text)) / 2, baseline);
        } finally {
            g2.dispose();
        }
    }

    /** 그리는 모양. */
    public ChromeIcon.Shape shape() {
        return icon.shape();
    }

    /** 늘 쓰는 색 — 안 읽은 알림이 있으면 warn. 비면 흐린 기본 색(마우스를 올리면 text). */
    public Optional<ColorToken> tint() {
        return icon.tint();
    }

    /** 안 읽은 수 배지 글자. */
    public Optional<String> badge() {
        return badge;
    }

    @Override
    public int getIconWidth() {
        return icon.getIconWidth();
    }

    @Override
    public int getIconHeight() {
        return icon.getIconHeight();
    }
}
