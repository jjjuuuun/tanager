package tanager.ui.chrome;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import javax.swing.JButton;
import javax.swing.UIManager;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 창 구성 A 의 아이콘 버튼(#273). 포커스를 받지 않아 눌러도 키보드 포커스가 터미널에 남는다. 켜짐({@link #setSelected})은 모양마다 다르게 그린다 —
 * 레일은 왼쪽 2px {@code accent} 막대, 패널 토글은 {@code select} 바탕. 크기는 고정이다.
 */
public final class ChromeButton extends JButton {
    private static final int ACCENT_BAR = 2;

    /** 켜짐 표시. */
    public enum Mark {
        /** 표시 없음. */
        NONE,
        /** 왼쪽 2px accent 막대(레일). */
        ACCENT_BAR,
        /** select 바탕(패널 토글). */
        SELECT_FACE
    }

    private final Mark mark;
    private final Dimension size;

    public ChromeButton(ChromeIcon.Shape shape, int iconSize, Dimension size, Mark mark) {
        super(new ChromeIcon(shape, iconSize));
        this.mark = mark;
        this.size = new Dimension(size);
        setFocusable(false);
        setRolloverEnabled(true);
        setMargin(new Insets(0, 0, 0, 0));
        putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(size);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(size);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(size);
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (isSelected() && mark == Mark.SELECT_FACE) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ThemeColors.get(ColorToken.SELECT));
                int arc = UIManager.getInt("Component.arc");
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            } finally {
                g2.dispose();
            }
        }
        super.paintComponent(g);
        if (isSelected() && mark == Mark.ACCENT_BAR) {
            g.setColor(ThemeColors.get(ColorToken.ACCENT));
            g.fillRect(0, 0, ACCENT_BAR, getHeight());
        }
    }
}
