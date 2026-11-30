package tanager.ui.settings;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Objects;
import javax.swing.JComponent;
import tanager.application.port.out.Theme;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.TerminalSchemes;
import tanager.ui.theme.ThemeColors;

/**
 * 색 구성표 카드 하나(ADR-0006 개정 설정 창 S1 — 200 × (미리보기 64 + 이름 + 종류 + 견본 8칸 12×12), 선택 = 2px {@code accent} + ✓). 미리보기 칸은
 * 구성표의 배경 · 글자색으로 그리고, 나머지는 테마 토큰으로 그린다. 마우스를 올리면 열린 터미널에 미리 보이게 알린다.
 */
final class SchemeCard extends JComponent {
    private static final int WIDTH = 200;
    private static final int PREVIEW = 64;
    private static final int SWATCH = 12;
    private static final int GAP = 4;
    private static final int PAD = 8;
    private static final int ARC = 8;
    private static final int TEXT_ROWS = 2;
    private static final String CHECK = "✓";
    private static final String SAMPLE = "~/work $ ls";

    /** 카드에서 일어난 일. */
    interface Listener {
        void hovered(boolean inside);

        void clicked();
    }

    private final TerminalSchemes.Card card;
    private boolean chosen;

    SchemeCard(TerminalSchemes.Card card, Listener listener) {
        this.card = Objects.requireNonNull(card, "card");
        Objects.requireNonNull(listener, "listener");
        setToolTipText(card.name());
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                listener.hovered(true);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                listener.hovered(false);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                listener.clicked();
            }
        });
    }

    String id() {
        return card.id();
    }

    void chosen(boolean value) {
        if (chosen != value) {
            chosen = value;
            repaint();
        }
    }

    boolean chosen() {
        return chosen;
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        int text = metrics.getHeight() * TEXT_ROWS;
        return new Dimension(WIDTH, PAD + PREVIEW + PAD + text + GAP + SWATCH + PAD);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D paint = (Graphics2D) g.create();
        try {
            paint.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            paint.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int width = getWidth();
            int height = getHeight();
            paint.setColor(ThemeColors.get(ColorToken.SIDEBAR));
            paint.fillRoundRect(0, 0, width - 1, height - 1, ARC, ARC);
            paint.setColor(card.background());
            paint.fillRoundRect(PAD, PAD, width - 2 * PAD, PREVIEW, ARC, ARC);
            Font mono = new Font(Font.MONOSPACED, Font.PLAIN, getFont().getSize());
            paint.setFont(mono);
            paint.setColor(card.foreground());
            FontMetrics metrics = paint.getFontMetrics();
            paint.drawString(SAMPLE, PAD * 2, PAD + metrics.getAscent() + PAD);
            List<Color> swatches = card.swatches();
            // 미리보기 칸 아래쪽에 ANSI 색 막대 — 셸이 칠하는 색이 바탕 위에서 어떻게 보이는지
            int bar = (width - 4 * PAD) / swatches.size();
            for (int i = 0; i < swatches.size(); i++) {
                paint.setColor(swatches.get(i));
                paint.fillRect(PAD * 2 + i * bar, PAD + PREVIEW - PAD - GAP, bar, GAP);
            }
            paint.setFont(getFont());
            metrics = paint.getFontMetrics();
            int y = PAD + PREVIEW + PAD + metrics.getAscent();
            paint.setColor(ThemeColors.get(ColorToken.TEXT));
            paint.drawString(card.name() + (chosen ? "  " + CHECK : ""), PAD, y);
            paint.setColor(ThemeColors.get(ColorToken.MUTED));
            String kind = card.kind() == Theme.DARK
                    ? Msg.SETTINGS_WINDOW_SCHEME_DARK.text()
                    : Msg.SETTINGS_WINDOW_SCHEME_LIGHT.text();
            paint.drawString(kind, PAD, y + metrics.getHeight());
            int swatchY = PAD + PREVIEW + PAD + metrics.getHeight() * TEXT_ROWS + GAP;
            for (int i = 0; i < swatches.size(); i++) {
                paint.setColor(swatches.get(i));
                paint.fillRect(PAD + i * (SWATCH + GAP), swatchY, SWATCH, SWATCH);
            }
            paint.setColor(ThemeColors.get(chosen ? ColorToken.ACCENT : ColorToken.BORDER));
            paint.setStroke(new BasicStroke(chosen ? 2f : 1f));
            paint.drawRoundRect(1, 1, width - 3, height - 3, ARC, ARC);
        } finally {
            paint.dispose();
        }
    }
}
