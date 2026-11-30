package tanager.ui.chrome;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 창 구성 A 의 아이콘(#273, ADR-0006 개정 공통 규칙 "아이콘 (16px 선 1.5)"). 글꼴 · 이모지에 기대지 않게 Java2D 로 그린다({@code HeaderIcon}
 * · {@code ToolkitIcon} 과 같은 방식). 색은 테마 토큰 — 버튼이 눌린(켜진) 상태거나 마우스를 올리면 {@code text}, 아니면 {@code muted}. 패널 토글은
 * 켜지면 패널 쪽을 채운다.
 */
public final class ChromeIcon implements Icon {
    private static final float STROKE = 1.5f;

    /** 모양. */
    public enum Shape {
        /** ◧ 왼쪽 패널. */
        PANEL_LEFT,
        /** ◨ 오른쪽 패널. */
        PANEL_RIGHT,
        /** 작업 폴더(레일). */
        FOLDERS,
        /** 도구함(레일). */
        TOOLKIT,
        /** ⚙ 설정. */
        GEAR,
        /** ⋯ 더 보기. */
        MORE,
        /** ▾ 목록 열기. */
        CHEVRON_DOWN,
        /** « 왼쪽으로 접기. */
        COLLAPSE_LEFT,
        /** » 오른쪽으로 접기. */
        COLLAPSE_RIGHT
    }

    private final Shape shape;
    private final int size;

    public ChromeIcon(Shape shape, int size) {
        this.shape = Objects.requireNonNull(shape, "shape");
        this.size = size;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        boolean hot = c instanceof AbstractButton button
                && (button.isSelected() || button.getModel().isRollover());
        boolean on = c instanceof AbstractButton button && button.isSelected();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setColor(ThemeColors.get(hot ? ColorToken.TEXT : ColorToken.MUTED));
            g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.translate(x, y);
            g2.scale(size / 16.0, size / 16.0);
            paint(g2, on);
        } finally {
            g2.dispose();
        }
    }

    // 16×16 좌표에서 그린다
    private void paint(Graphics2D g, boolean on) {
        switch (shape) {
            case PANEL_LEFT -> panel(g, on, true);
            case PANEL_RIGHT -> panel(g, on, false);
            case FOLDERS -> {
                Path2D folder = new Path2D.Float();
                folder.moveTo(2, 4);
                folder.lineTo(6.5f, 4);
                folder.lineTo(8, 5.5f);
                folder.lineTo(14, 5.5f);
                folder.lineTo(14, 13);
                folder.lineTo(2, 13);
                folder.closePath();
                g.draw(folder);
            }
            case TOOLKIT -> {
                g.draw(new RoundRectangle2D.Float(2, 5.5f, 12, 7.5f, 2, 2));
                g.draw(new Line2D.Float(6, 5.5f, 6, 3.5f));
                g.draw(new Line2D.Float(6, 3.5f, 10, 3.5f));
                g.draw(new Line2D.Float(10, 3.5f, 10, 5.5f));
                g.draw(new Line2D.Float(2, 9, 14, 9));
            }
            case GEAR -> {
                g.draw(new Ellipse2D.Float(5.5f, 5.5f, 5, 5));
                for (int i = 0; i < 8; i++) {
                    double angle = Math.PI / 4 * i;
                    float cx = 8 + (float) (Math.cos(angle) * 4.5);
                    float cy = 8 + (float) (Math.sin(angle) * 4.5);
                    float ox = 8 + (float) (Math.cos(angle) * 6.5);
                    float oy = 8 + (float) (Math.sin(angle) * 6.5);
                    g.draw(new Line2D.Float(cx, cy, ox, oy));
                }
            }
            case MORE -> {
                for (int i = 0; i < 3; i++) {
                    g.fill(new Ellipse2D.Float(2.5f + i * 4.5f, 7, 2, 2));
                }
            }
            case CHEVRON_DOWN -> {
                g.draw(new Line2D.Float(4.5f, 6.5f, 8, 10));
                g.draw(new Line2D.Float(8, 10, 11.5f, 6.5f));
            }
            case COLLAPSE_LEFT -> {
                chevron(g, 8.5f, -1);
                chevron(g, 12.5f, -1);
            }
            case COLLAPSE_RIGHT -> {
                chevron(g, 3.5f, 1);
                chevron(g, 7.5f, 1);
            }
        }
    }

    private static void panel(Graphics2D g, boolean on, boolean left) {
        g.draw(new RoundRectangle2D.Float(2, 3, 12, 10, 3, 3));
        float edge = left ? 6.5f : 9.5f;
        g.draw(new Line2D.Float(edge, 3, edge, 13));
        if (on) {
            g.fill(left ? new Rectangle2D.Float(2.5f, 3.5f, 4, 9) : new Rectangle2D.Float(9.5f, 3.5f, 4, 9));
        }
    }

    // 꺾쇠 하나: x 에서 시작해 direction 쪽으로 뾰족하다
    private static void chevron(Graphics2D g, float x, int direction) {
        float tip = x + 3 * direction;
        g.draw(new Line2D.Float(direction > 0 ? x : x, 4.5f, tip, 8));
        g.draw(new Line2D.Float(tip, 8, x, 11.5f));
    }

    @Override
    public int getIconWidth() {
        return size;
    }

    @Override
    public int getIconHeight() {
        return size;
    }
}
