package tanager.ui.toolkit;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;
import javax.swing.Icon;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 도구함 패널의 인라인 벡터 아이콘(ADR-0006 개정 #203 — 컬러 이모지 대신). 글꼴에 기대지 않고 직접 그린다. 색은 테마 토큰이고 그릴 때 읽는다(테마를
 * 바꿔도 따라간다).
 */
public final class ToolkitIcon implements Icon {
    private static final float STROKE = 1.4f;

    /** 그릴 모양. */
    public enum Shape {
        SKILL,
        AGENT,
        MEMORY,
        MCP,
        HOOK,
        REFRESH,
        OPEN_FILE,
        COPY,
        CHECK,
        PLUG,
        WARN,
        CHEVRON_RIGHT,
        CHEVRON_DOWN
    }

    private final Shape shape;
    private ColorToken color;
    private final int size;
    // 도는 표시(읽는 중)의 각도 — REFRESH 만 쓴다
    private double turn;

    public ToolkitIcon(Shape shape, ColorToken color, int size) {
        this.shape = Objects.requireNonNull(shape, "shape");
        this.color = Objects.requireNonNull(color, "color");
        this.size = size;
    }

    /** 섹션 머리의 14px 종류 아이콘. */
    static ToolkitIcon of(ToolkitSection section) {
        Shape shape = switch (section) {
            case SKILL -> Shape.SKILL;
            case AGENT -> Shape.AGENT;
            case MEMORY -> Shape.MEMORY;
            case MCP -> Shape.MCP;
            case HOOK -> Shape.HOOK;
        };
        return new ToolkitIcon(shape, ColorToken.MUTED, 14);
    }

    /** 도는 표시의 각도(0..1 바퀴). */
    public void turn(double fraction) {
        this.turn = fraction;
    }

    /** 지금 각도(0..1 바퀴). */
    double turn() {
        return turn;
    }

    /** 색 토큰을 바꾼다(애니메이션을 껐을 때 도는 대신 강조, #308). */
    public void color(ColorToken next) {
        this.color = Objects.requireNonNull(next, "next");
    }

    /** 그리는 모양. */
    Shape shape() {
        return shape;
    }

    /** 지금 색 토큰. */
    ColorToken color() {
        return color;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setColor(ThemeColors.get(color));
            g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.translate(x, y);
            float s = size;
            float pad = s * 0.15f;
            float span = s - 2 * pad;
            switch (shape) {
                case SKILL -> {
                    // 번개
                    Path2D bolt = new Path2D.Float();
                    bolt.moveTo(pad + span * 0.6f, pad);
                    bolt.lineTo(pad + span * 0.2f, pad + span * 0.55f);
                    bolt.lineTo(pad + span * 0.5f, pad + span * 0.55f);
                    bolt.lineTo(pad + span * 0.4f, pad + span);
                    bolt.lineTo(pad + span * 0.8f, pad + span * 0.42f);
                    bolt.lineTo(pad + span * 0.5f, pad + span * 0.42f);
                    bolt.closePath();
                    g2.draw(bolt);
                }
                case AGENT -> {
                    g2.draw(new Ellipse2D.Float(pad + span * 0.3f, pad, span * 0.4f, span * 0.4f));
                    g2.draw(new Arc2D.Float(pad, pad + span * 0.5f, span, span, 0, 180, Arc2D.OPEN));
                }
                case MEMORY -> {
                    g2.draw(new RoundRectangle2D.Float(pad + span * 0.12f, pad, span * 0.76f, span, 3, 3));
                    for (int line = 1; line <= 3; line++) {
                        float y0 = pad + span * line / 4f;
                        g2.draw(new Line2D.Float(pad + span * 0.3f, y0, pad + span * 0.7f, y0));
                    }
                }
                case MCP -> {
                    // 플러그
                    g2.draw(new RoundRectangle2D.Float(
                            pad + span * 0.2f, pad + span * 0.3f, span * 0.6f, span * 0.4f, 3, 3));
                    g2.draw(new Line2D.Float(pad + span * 0.38f, pad, pad + span * 0.38f, pad + span * 0.3f));
                    g2.draw(new Line2D.Float(pad + span * 0.62f, pad, pad + span * 0.62f, pad + span * 0.3f));
                    g2.draw(new Line2D.Float(pad + span * 0.5f, pad + span * 0.7f, pad + span * 0.5f, pad + span));
                }
                case HOOK -> {
                    g2.draw(new Line2D.Float(pad + span * 0.6f, pad, pad + span * 0.6f, pad + span * 0.6f));
                    g2.draw(new Arc2D.Float(
                            pad + span * 0.2f, pad + span * 0.3f, span * 0.4f, span * 0.6f, 180, 180, Arc2D.OPEN));
                }
                case REFRESH -> refresh(g2, pad, span);
                case OPEN_FILE -> {
                    g2.draw(new RoundRectangle2D.Float(pad, pad + span * 0.2f, span * 0.8f, span * 0.8f, 3, 3));
                    g2.draw(new Line2D.Float(pad + span * 0.45f, pad + span * 0.55f, pad + span, pad));
                    g2.draw(new Line2D.Float(pad + span * 0.65f, pad, pad + span, pad));
                    g2.draw(new Line2D.Float(pad + span, pad, pad + span, pad + span * 0.35f));
                }
                case COPY -> {
                    g2.draw(new RoundRectangle2D.Float(pad, pad + span * 0.3f, span * 0.7f, span * 0.7f, 3, 3));
                    g2.draw(new RoundRectangle2D.Float(pad + span * 0.3f, pad, span * 0.7f, span * 0.7f, 3, 3));
                }
                case CHECK -> {
                    // ✓ — 경로 복사의 복사됨 표시(#312)
                    Path2D tick = new Path2D.Float();
                    tick.moveTo(pad + span * 0.1f, pad + span * 0.55f);
                    tick.lineTo(pad + span * 0.4f, pad + span * 0.85f);
                    tick.lineTo(pad + span * 0.95f, pad + span * 0.2f);
                    g2.draw(tick);
                }
                case PLUG -> plug(g2, pad, span);
                case WARN -> {
                    Path2D triangle = new Path2D.Float();
                    triangle.moveTo(pad + span / 2, pad);
                    triangle.lineTo(pad + span, pad + span);
                    triangle.lineTo(pad, pad + span);
                    triangle.closePath();
                    g2.fill(triangle);
                }
                case CHEVRON_RIGHT -> {
                    Path2D chevron = new Path2D.Float();
                    chevron.moveTo(pad + span * 0.35f, pad + span * 0.2f);
                    chevron.lineTo(pad + span * 0.65f, pad + span * 0.5f);
                    chevron.lineTo(pad + span * 0.35f, pad + span * 0.8f);
                    g2.draw(chevron);
                }
                case CHEVRON_DOWN -> {
                    Path2D chevron = new Path2D.Float();
                    chevron.moveTo(pad + span * 0.2f, pad + span * 0.35f);
                    chevron.lineTo(pad + span * 0.5f, pad + span * 0.65f);
                    chevron.lineTo(pad + span * 0.8f, pad + span * 0.35f);
                    g2.draw(chevron);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    // ↻(#302 의견 C — "C 모양 원호만 보여 새로고침 같지 않다"): 오른쪽에서 시계 방향으로 270° 돌아 위쪽에서 끝나는 원호 + 그 끝에서 진행 방향을
    // 가리키는 채운 삼각 화살촉. 오른쪽 위 사분면이 비어 화살표로 읽힌다. 읽는 중에는 통째로 돈다(turn)
    private void refresh(Graphics2D g2, float pad, float span) {
        double end = Math.toRadians(90 - turn * 360);
        g2.draw(new Arc2D.Float(pad, pad, span, span, (float) Math.toDegrees(end) - 90, -270, Arc2D.OPEN));
        double radius = span / 2;
        double cx = pad + radius;
        double cy = pad + radius;
        // 끝점과 시계 방향 접선(화면 좌표, y 아래)
        double ex = cx + radius * Math.cos(end);
        double ey = cy - radius * Math.sin(end);
        double dx = Math.sin(end);
        double dy = Math.cos(end);
        double length = span * 0.42;
        double half = span * 0.24;
        Path2D head = new Path2D.Double();
        head.moveTo(ex + dx * length * 0.6, ey + dy * length * 0.6);
        head.lineTo(ex - dx * length * 0.4 - dy * half, ey - dy * length * 0.4 + dx * half);
        head.lineTo(ex - dx * length * 0.4 + dy * half, ey - dy * length * 0.4 - dx * half);
        head.closePath();
        g2.fill(head);
    }

    // 플러그(#366 연결 방법): 핀 둘 · 아래가 둥근 몸통 · 내려가는 선. 도구함의 MCP 표식과는 뜻이 달라 따로 그린다
    private static void plug(Graphics2D g2, float pad, float span) {
        float top = pad + span * 0.32f;
        g2.draw(new Line2D.Float(pad + span * 0.32f, pad, pad + span * 0.32f, top));
        g2.draw(new Line2D.Float(pad + span * 0.68f, pad, pad + span * 0.68f, top));
        Path2D body = new Path2D.Float();
        body.moveTo(pad + span * 0.1f, top);
        body.lineTo(pad + span * 0.9f, top);
        body.curveTo(
                pad + span * 0.9f, pad + span * 0.86f, pad + span * 0.1f, pad + span * 0.86f, pad + span * 0.1f, top);
        body.closePath();
        g2.draw(body);
        g2.draw(new Line2D.Float(pad + span * 0.5f, pad + span * 0.73f, pad + span * 0.5f, pad + span));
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
