package tanager.ui.pane;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.border.EmptyBorder;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 창 머리줄의 "입력 대기" 표시(#375): 경고색 점 + 글자. Claude Code 가 이 창에서 입력을 기다릴 때(일을 마침 · 권한 확인)만 보인다. 색은 테마 토큰
 * {@code warn} 이라 테마를 바꾸면 따라 바뀐다. EDT 에서만 쓴다.
 */
final class AwaitingBadge {
    private static final int DOT = 7;
    private static final int GAP = 4;
    private static final int RIGHT = 8;

    private final JLabel label = new JLabel(Msg.PANE_AWAITING_INPUT.text(), new Dot(), JLabel.LEADING);

    AwaitingBadge() {
        label.setIconTextGap(GAP);
        label.setBorder(new EmptyBorder(0, 0, 0, RIGHT));
        label.setToolTipText(Html.tooltip(Msg.PANE_AWAITING_INPUT_TIP.text()));
        Themed.foreground(label, ColorToken.WARN);
        label.setVisible(false);
    }

    /** 머리줄에 놓을 부품. */
    JLabel component() {
        return label;
    }

    /** 기다리면 보이고, 아니면 숨는다. */
    void show(boolean awaiting) {
        if (label.isVisible() != awaiting) {
            label.setVisible(awaiting);
            label.revalidate();
            label.repaint();
        }
    }

    // 글자색(경고색)과 같은 점 — 글꼴에 ● 가 없어도 같게 보이게 직접 그린다
    private static final class Dot implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(c.getForeground());
                g2.fillOval(x, y, DOT, DOT);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return DOT;
        }

        @Override
        public int getIconHeight() {
            return DOT;
        }
    }
}
