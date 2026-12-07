package tanager.ui.sidebar;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javax.swing.JComponent;
import tanager.domain.history.RunningTask;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 일 줄 하나를 그리는 렌더러 부품(#378): 대화 줄보다 들여, 종류 표시(서브에이전트는 {@code accent} 점, 명령은 {@code muted} 네모), 이름(한 줄,
 * 끝 말줄임), 자리가 남으면 서브에이전트 종류({@code muted}), 오른쪽 끝에 경과 시간(12px {@code muted}). 글자는 {@code drawString} 으로 그린다 —
 * 이름이 {@code <html>} 로 시작해도 HTML 로 해석하지 않는다. "그 밖에 N개" 줄은 종류 표시 없이 흐리게 그린다.
 */
final class TaskLine extends JComponent {
    // 대화 줄의 글자(점 · 간격 뒤)와 비슷한 자리에서 시작해 그 대화 아래임을 보인다
    private static final int INDENT = 16;
    private static final int PAD_RIGHT = 8;
    private static final int GAP = 8;
    private static final int MARK = 6;
    private static final int MARK_GAP = 6;
    private static final float SMALL_POINTS = 12f;

    private String label = "";
    private Optional<String> type = Optional.empty();
    private Optional<RunningTask.Kind> kind = Optional.empty();
    private String elapsed = "";
    private int width = -1;

    /** 다음에 그릴 일 줄. {@code elapsed} 는 이미 줄인 경과 시간(모르면 빈 글자), {@code width} 는 줄 폭(모르면 음수). */
    void show(RunningTask task, String elapsed, Font font, int width) {
        Objects.requireNonNull(task, "task");
        this.label = task.label();
        this.type = task.type();
        this.kind = Optional.of(task.kind());
        this.elapsed = Objects.requireNonNull(elapsed, "elapsed");
        this.width = width;
        setFont(font);
    }

    /** 다음에 그릴 "그 밖에 N개" 줄. */
    void showMore(String text, Font font, int width) {
        this.label = Objects.requireNonNull(text, "text");
        this.type = Optional.empty();
        this.kind = Optional.empty();
        this.elapsed = "";
        this.width = width;
        setFont(font);
    }

    /** 지금 그릴 이름(테스트용). */
    String label() {
        return label;
    }

    /** 지금 그릴 경과 시간(테스트용). */
    String elapsed() {
        return elapsed;
    }

    private Font smallFont() {
        return getFont().deriveFont(SMALL_POINTS);
    }

    private int textX() {
        return INDENT + MARK + MARK_GAP;
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics text = getFontMetrics(getFont());
        FontMetrics small = getFontMetrics(smallFont());
        int natural = textX() + text.stringWidth(label) + GAP + small.stringWidth(elapsed) + PAD_RIGHT;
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
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Font small = smallFont();
            FontMetrics smallMetrics = g2.getFontMetrics(small);
            FontMetrics metrics = g2.getFontMetrics(getFont());
            int elapsedWidth = smallMetrics.stringWidth(elapsed);
            int room = getWidth() - textX() - (elapsed.isEmpty() ? 0 : GAP + elapsedWidth) - PAD_RIGHT;
            String shown = ConversationText.fit(
                            new ConversationText.Line(label, Optional.empty()), room, metrics::stringWidth)
                    .text();
            int baseline = (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent();
            int markY = (getHeight() - MARK) / 2;
            kind.ifPresent(k -> {
                switch (k) {
                    case SUBAGENT -> {
                        g2.setColor(ThemeColors.get(ColorToken.ACCENT));
                        g2.fillOval(INDENT, markY, MARK, MARK);
                    }
                    case COMMAND -> {
                        g2.setColor(ThemeColors.get(ColorToken.MUTED));
                        g2.drawRoundRect(INDENT, markY, MARK - 1, MARK - 1, 2, 2);
                    }
                }
            });
            g2.setFont(getFont());
            g2.setColor(getForeground());
            g2.drawString(shown, textX(), baseline);
            int smallBaseline = (getHeight() - smallMetrics.getHeight()) / 2 + smallMetrics.getAscent();
            g2.setFont(small);
            g2.setColor(ThemeColors.get(ColorToken.MUTED));
            // 이름을 다 그리고도 자리가 남으면 서브에이전트 종류를 붙인다
            int afterLabel = textX() + metrics.stringWidth(shown) + GAP;
            if (type.isPresent()
                    && shown.equals(label)
                    && afterLabel + smallMetrics.stringWidth(type.get()) <= textX() + room) {
                g2.drawString(type.get(), afterLabel, smallBaseline);
            }
            if (!elapsed.isEmpty()) {
                g2.drawString(elapsed, getWidth() - PAD_RIGHT - elapsedWidth, smallBaseline);
            }
        } finally {
            g2.dispose();
        }
    }
}
