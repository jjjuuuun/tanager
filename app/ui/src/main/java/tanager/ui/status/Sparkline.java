package tanager.ui.status;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.Icon;
import tanager.domain.monitor.UsageLevel;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * CPU · 메모리 이름표 앞의 작은 실시간 그래프(#286). 세로는 0~100% 고정이라 작업 관리자처럼 높이가 곧 사용률이다. 가장 새 표본이 오른쪽 끝이고, 이력이
 * 덜 찼으면 왼쪽이 비어 있다. 색은 그릴 때마다 테마 토큰에서 읽는다 — 바닥선 = border, 선 · 옅은 채움 = accent(경고면 warn).
 */
final class Sparkline implements Icon {
    private static final int WIDTH = 44;
    private static final int HEIGHT = 14;
    private static final float AREA_ALPHA = 0.25f;
    private static final float STROKE = 1.5f;

    private final UsageTrend trend;
    private final UsageLevel level;

    Sparkline(UsageTrend trend, UsageLevel level) {
        this.trend = Objects.requireNonNull(trend, "trend");
        this.level = Objects.requireNonNull(level, "level");
    }

    UsageTrend trend() {
        return trend;
    }

    /** 선 색(지금 테마). */
    Color line() {
        return ThemeColors.get(level == UsageLevel.WARN ? ColorToken.WARN : ColorToken.ACCENT);
    }

    /**
     * 표본 → 점(순수). {@code capacity} 칸을 {@code width} 에 고르게 놓고 가장 새 표본을 오른쪽 끝에 둔다. y 는 0% 가 아래(height - 1), 100% 가
     * 위(0)다.
     */
    static List<Point> points(List<Double> values, int capacity, int width, int height) {
        List<Point> points = new ArrayList<>(values.size());
        double step = capacity > 1 ? (double) (width - 1) / (capacity - 1) : 0;
        int last = values.size() - 1;
        for (int i = 0; i <= last; i++) {
            int x = (int) Math.round((width - 1) - (last - i) * step);
            int y = (int) Math.round((height - 1) * (1 - values.get(i)));
            points.add(new Point(x, y));
        }
        return List.copyOf(points);
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.translate(x, y);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(ThemeColors.get(ColorToken.BORDER));
            g2.drawLine(0, HEIGHT - 1, WIDTH - 1, HEIGHT - 1);
            List<Point> points = points(trend.values(), UsageTrend.CAPACITY, WIDTH, HEIGHT);
            if (points.size() < 2) {
                return;
            }
            Color color = line();
            Polygon area = new Polygon();
            area.addPoint(points.getFirst().x, HEIGHT - 1);
            for (Point p : points) {
                area.addPoint(p.x, p.y);
            }
            area.addPoint(points.getLast().x, HEIGHT - 1);
            g2.setColor(color);
            g2.setComposite(AlphaComposite.SrcOver.derive(AREA_ALPHA));
            g2.fillPolygon(area);
            g2.setComposite(AlphaComposite.SrcOver);
            g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int[] xs = new int[points.size()];
            int[] ys = new int[points.size()];
            for (int i = 0; i < xs.length; i++) {
                xs[i] = points.get(i).x;
                ys[i] = points.get(i).y;
            }
            g2.drawPolyline(xs, ys, xs.length);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return WIDTH;
    }

    @Override
    public int getIconHeight() {
        return HEIGHT;
    }
}
