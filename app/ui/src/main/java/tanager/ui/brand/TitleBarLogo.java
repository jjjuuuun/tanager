package tanager.ui.brand;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.swing.JComponent;
import tanager.ui.theme.LogoColors;

/**
 * 제목 표시줄 왼쪽 로고 칸(ADR-0006 개정 시안 A, #114): 폭 44 에 로고 24×24 를 왼쪽 10 · 위 8 에 그린다. 색은 그릴 때마다 지금 테마에서 읽어 테마를
 * 바꾸면 다시 그리기만 하면 된다. EDT 에서만 쓴다.
 */
public final class TitleBarLogo extends JComponent {
    /** 칸 폭. */
    public static final int SLOT_WIDTH = 44;

    private static final int LOGO_LEFT = 10;
    private static final int LOGO_TOP = 8;
    private static final int LOGO_SIZE = 24;

    public TitleBarLogo(int height) {
        Dimension size = new Dimension(SLOT_WIDTH, height);
        setPreferredSize(size);
        setMinimumSize(size);
        setMaximumSize(size);
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Logo.paint((Graphics2D) g, LogoColors.current(), LOGO_LEFT, LOGO_TOP, LOGO_SIZE);
    }

    /** 칸 안의 로고 자리. */
    static Rectangle logoBounds() {
        return new Rectangle(LOGO_LEFT, LOGO_TOP, LOGO_SIZE, LOGO_SIZE);
    }
}
