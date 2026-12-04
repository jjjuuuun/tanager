package tanager.ui.chrome;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;
import java.util.Optional;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 창 구성 A 의 아이콘(#273, ADR-0006 개정 공통 규칙 "아이콘 (16px 선 1.5)"). 글꼴 · 이모지에 기대지 않게 Java2D 로 그린다({@code HeaderIcon}
 * · {@code ToolkitIcon} 과 같은 방식). 색은 테마 토큰 — 버튼이 눌린(켜진) 상태거나 마우스를 올리면 {@code text}, 아니면 {@code muted}.
 */
public final class ChromeIcon implements Icon {
    private static final float STROKE = 1.5f;

    /** 모양. */
    public enum Shape {
        /** 작업 폴더(레일). */
        FOLDERS,
        /** 도구함(레일). */
        TOOLKIT,
        /** 해 — 라이트 테마(레일 테마 버튼, #302). */
        SUN,
        /** 달 — 다크 테마(레일 테마 버튼, #302). */
        MOON,
        /** 산출물 — 새로 만든 문서(레일, #330). */
        ARTIFACTS,
        /** Claude 데이터 — 쌓인 원통(레일, #330). */
        DATA,
        /** 사용률 계기판(레일, #326). */
        USAGE,
        /** 종 — 알림(레일, #391). */
        BELL,
        /** ⚠ 주의 단계 알림(레일 · 알림 카드, #391). */
        WARNING,
        /** ⓘ 정보 알림(알림 카드, #391). */
        INFO,
        /** ⋯ 더 보기. */
        MORE,
        /** ▾ 목록 열기. */
        CHEVRON_DOWN,
        /** « 왼쪽으로 접기. */
        COLLAPSE_LEFT
    }

    private final Shape shape;
    private final int size;
    private final Optional<ColorToken> tint;

    public ChromeIcon(Shape shape, int size) {
        this(shape, size, Optional.empty());
    }

    /** @param tint 늘 이 색으로 그린다(사용률 단계, #326). 비면 켜짐 · 마우스에 따라 {@code text} · {@code muted} */
    public ChromeIcon(Shape shape, int size, Optional<ColorToken> tint) {
        this.shape = Objects.requireNonNull(shape, "shape");
        this.size = size;
        this.tint = Objects.requireNonNull(tint, "tint");
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        boolean hot = c instanceof AbstractButton button
                && (button.isSelected() || button.getModel().isRollover());
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setColor(ThemeColors.get(tint.orElse(hot ? ColorToken.TEXT : ColorToken.MUTED)));
            g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.translate(x, y);
            g2.scale(size / 16.0, size / 16.0);
            paint(g2);
        } finally {
            g2.dispose();
        }
    }

    // 16×16 좌표에서 그린다
    private void paint(Graphics2D g) {
        switch (shape) {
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
            case SUN -> {
                g.draw(new Ellipse2D.Float(5, 5, 6, 6));
                for (int i = 0; i < 8; i++) {
                    double angle = Math.PI / 4 * i;
                    float cx = 8 + (float) (Math.cos(angle) * 5);
                    float cy = 8 + (float) (Math.sin(angle) * 5);
                    float ox = 8 + (float) (Math.cos(angle) * 6.8);
                    float oy = 8 + (float) (Math.sin(angle) * 6.8);
                    g.draw(new Line2D.Float(cx, cy, ox, oy));
                }
            }
            case MOON -> {
                // 초승달: 큰 원에서 오른쪽 위로 비킨 원을 뺀 모양
                Area moon = new Area(new Ellipse2D.Float(2.5f, 2.5f, 11, 11));
                moon.subtract(new Area(new Ellipse2D.Float(6, 0.5f, 10, 10)));
                g.draw(moon);
            }
            case ARTIFACTS -> {
                // 모서리를 접은 문서와 그 안의 +
                Path2D page = new Path2D.Float();
                page.moveTo(3.5f, 2);
                page.lineTo(9.5f, 2);
                page.lineTo(12.5f, 5);
                page.lineTo(12.5f, 14);
                page.lineTo(3.5f, 14);
                page.closePath();
                g.draw(page);
                g.draw(new Line2D.Float(8, 7, 8, 11.5f));
                g.draw(new Line2D.Float(5.75f, 9.25f, 10.25f, 9.25f));
            }
            case DATA -> {
                g.draw(new Ellipse2D.Float(3, 2, 10, 4));
                g.draw(new Line2D.Float(3, 4, 3, 12));
                g.draw(new Line2D.Float(13, 4, 13, 12));
                g.draw(new Arc2D.Float(3, 6, 10, 4, 180, 180, Arc2D.OPEN));
                g.draw(new Arc2D.Float(3, 10, 10, 4, 180, 180, Arc2D.OPEN));
            }
            case USAGE -> {
                // 계기판: 위쪽 반원 눈금과 바늘
                g.draw(new Arc2D.Float(2, 3.5f, 12, 12, -20, 220, Arc2D.OPEN));
                g.draw(new Line2D.Float(8, 9.5f, 11, 6.5f));
                g.fill(new Ellipse2D.Float(7, 8.5f, 2, 2));
            }
            case BELL -> {
                Path2D bell = new Path2D.Float();
                bell.moveTo(3, 12);
                bell.lineTo(4.5f, 10);
                bell.lineTo(4.5f, 7);
                bell.curveTo(4.5f, 4.5f, 6, 3, 8, 3);
                bell.curveTo(10, 3, 11.5f, 4.5f, 11.5f, 7);
                bell.lineTo(11.5f, 10);
                bell.lineTo(13, 12);
                bell.closePath();
                g.draw(bell);
                g.draw(new Arc2D.Float(6.5f, 12, 3, 2.5f, 180, 180, Arc2D.OPEN));
            }
            case WARNING -> {
                Path2D triangle = new Path2D.Float();
                triangle.moveTo(8, 2);
                triangle.lineTo(14.5f, 13.5f);
                triangle.lineTo(1.5f, 13.5f);
                triangle.closePath();
                g.draw(triangle);
                g.draw(new Line2D.Float(8, 6.5f, 8, 9.5f));
                g.fill(new Ellipse2D.Float(7.25f, 10.75f, 1.5f, 1.5f));
            }
            case INFO -> {
                g.draw(new Ellipse2D.Float(2, 2, 12, 12));
                g.fill(new Ellipse2D.Float(7.25f, 4.5f, 1.5f, 1.5f));
                g.draw(new Line2D.Float(8, 7.5f, 8, 11.5f));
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
        }
    }

    // 꺾쇠 하나: x 에서 시작해 direction 쪽으로 뾰족하다
    private static void chevron(Graphics2D g, float x, int direction) {
        float tip = x + 3 * direction;
        g.draw(new Line2D.Float(direction > 0 ? x : x, 4.5f, tip, 8));
        g.draw(new Line2D.Float(tip, 8, x, 11.5f));
    }

    /** 늘 쓰는 색. 비면 상태에 따라 바뀐다. */
    public Optional<ColorToken> tint() {
        return tint;
    }

    /** 그리는 모양. */
    public Shape shape() {
        return shape;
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
