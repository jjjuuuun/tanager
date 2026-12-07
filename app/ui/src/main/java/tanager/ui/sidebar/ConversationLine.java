package tanager.ui.sidebar;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javax.swing.JComponent;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 대화 줄 하나를 그리는 렌더러 부품(시안 B, ADR-0006 개정 #203 · #322): 실행 중이면 맨 앞에 {@code ok} 점, 그 창의 Claude Code 가 입력을
 * 기다리면 그 옆에 {@code warn} 점(#375), 왼쪽 요약(한 줄, 끝 말줄임), 오른쪽 날짜(12px {@code muted}). 검색에 맞은
 * 부분은 {@code select} 바탕 + {@code accent} 밑줄이고, 맞은 곳이 뒤에 있으면 앞을 잘라 보이게 한다. 글자 계산은 {@link ConversationText}
 * 가 하고 여기서는 그리기만 한다.
 */
final class ConversationLine extends JComponent {
    private static final int PAD_LEFT = 2;
    private static final int PAD_RIGHT = 8;
    private static final int GAP = 8;
    private static final float DATE_POINTS = 12f;
    private static final int DOT = 8;
    private static final int DOT_GAP = 6;
    // 초록 점과 기다림 점 사이
    private static final int DOTS_GAP = 3;

    private ConversationText.Line line = new ConversationText.Line("", Optional.empty());
    private String date = "";
    private int width = -1;
    private boolean running;
    private boolean awaiting;

    /**
     * 다음에 그릴 줄. {@code width} 는 줄이 차지할 폭(모르면 음수 — 글자에 맞춘다), {@code running} 이면 앞에 초록 점을, {@code awaiting} 이면 그
     * 옆에 경고색 점을 찍는다.
     */
    void show(
            String summary,
            String date,
            Optional<ConversationText.Highlight> highlight,
            boolean running,
            boolean awaiting,
            Font font,
            int width) {
        this.running = running;
        this.awaiting = awaiting;
        this.line = ConversationText.revealMatch(new ConversationText.Line(summary, highlight));
        this.date = Objects.requireNonNull(date, "date");
        this.width = width;
        setFont(font);
    }

    private Font dateFont() {
        return getFont().deriveFont(DATE_POINTS);
    }

    // 글자가 시작하는 자리. 점이 없는 줄은 자리를 비워 두지 않는다 — 좁은 사이드바에서 요약이 더 보이게
    private int textX() {
        if (!running && !awaiting) {
            return PAD_LEFT;
        }
        return (awaiting ? awaitingX() : PAD_LEFT) + DOT + DOT_GAP;
    }

    private int awaitingX() {
        return running ? PAD_LEFT + DOT + DOTS_GAP : PAD_LEFT;
    }

    /** 초록 점의 가운데(테스트용). */
    Point runningDot() {
        return new Point(PAD_LEFT + DOT / 2, getHeight() / 2);
    }

    /** 기다림 점의 가운데(테스트용). 점이 없어도 찍힐 자리다. */
    Point awaitingDot() {
        return new Point(awaitingX() + DOT / 2, getHeight() / 2);
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics text = getFontMetrics(getFont());
        FontMetrics small = getFontMetrics(dateFont());
        int natural = textX() + text.stringWidth(line.text()) + GAP + small.stringWidth(date) + PAD_RIGHT;
        return new Dimension(width > 0 ? width : natural, text.getHeight() + 4);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Object hints = Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
            if (hints instanceof Map<?, ?> map) {
                g2.addRenderingHints(map);
            } else {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            }
            Font small = dateFont();
            FontMetrics dateMetrics = g2.getFontMetrics(small);
            FontMetrics metrics = g2.getFontMetrics(getFont());
            int dateWidth = dateMetrics.stringWidth(date);
            int room = getWidth() - textX() - GAP - dateWidth - PAD_RIGHT;
            ConversationText.Line shown = ConversationText.fit(line, room, metrics::stringWidth);
            int baseline = (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent();
            if (running || awaiting) {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            }
            if (running) {
                g2.setColor(ThemeColors.get(ColorToken.OK));
                g2.fillOval(PAD_LEFT, (getHeight() - DOT) / 2, DOT, DOT);
            }
            if (awaiting) {
                g2.setColor(ThemeColors.get(ColorToken.WARN));
                g2.fillOval(awaitingX(), (getHeight() - DOT) / 2, DOT, DOT);
            }
            if (shown.highlight().isPresent()) {
                ConversationText.Highlight h = shown.highlight().get();
                int x = textX() + metrics.stringWidth(shown.text().substring(0, h.start()));
                int w = metrics.stringWidth(shown.text().substring(h.start(), h.end()));
                g2.setColor(ThemeColors.get(ColorToken.SELECT));
                g2.fillRoundRect(x - 1, baseline - metrics.getAscent(), w + 2, metrics.getHeight(), 4, 4);
                g2.setColor(ThemeColors.get(ColorToken.ACCENT));
                g2.fillRect(x, baseline + 2, w, 1);
            }
            g2.setFont(getFont());
            g2.setColor(getForeground());
            g2.drawString(shown.text(), textX(), baseline);
            g2.setFont(small);
            g2.setColor(ThemeColors.get(ColorToken.MUTED));
            int dateBaseline = (getHeight() - dateMetrics.getHeight()) / 2 + dateMetrics.getAscent();
            g2.drawString(date, getWidth() - PAD_RIGHT - dateWidth, dateBaseline);
        } finally {
            g2.dispose();
        }
    }
}
