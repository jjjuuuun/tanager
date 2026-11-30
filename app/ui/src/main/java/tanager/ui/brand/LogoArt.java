package tanager.ui.brand;

import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * 로고 Y6 의 판(#114). 글자는 원본 SVG(docs/brand)와 한 글자도 다르지 않다 — {@code BrandSvgTest} 가 대조한다. 좌표계는 viewBox {@code 0 0
 * 120 120}.
 *
 * <p>겹친 창 세 장(뒤 → 앞)을 같은 경로에 변환만 바꿔 칠하고, 맨 앞 창 위에 한 획 t({@code | > | _})를 둥근 끝 · 둥근 꺾임으로 긋는다.
 */
enum LogoArt {
    /** 사용자가 고른 원본(#114 결정 코멘트 2026-11-27). 25px 이상. */
    FULL(
            "M46 26 L46 40 L62 45 L46 50 L46 70 C46 79 51 83.5 60 83.5 L76 83.5",
            6.5,
            "translate(-14 -16) rotate(-5 60 60) scale(0.72) translate(23 23)",
            "translate(-2 -3) rotate(-1.5 60 60) scale(0.72) translate(23 23)",
            "translate(12 12) rotate(3 60 60) scale(0.72) translate(23 23)",
            "translate(12 12) rotate(3 60 60)"),
    /**
     * 16 ~ 24px 용으로 다듬은 판. 획이 화소 하나보다 가늘어 흐려지지 않게 굵히고, 꺾쇠를 키워 t 의 가로획 자리가 보이게 했다. 창은 기울이지 않는다 —
     * 기울인 변이 작은 크기에서 번져 창 세 장이 한 덩어리로 보인다.
     */
    SMALL(
            "M46 27 L46 38 L67 46 L46 54 L46 69 C46 78 51 82 60 82 L79 82",
            10,
            "translate(-15 -16) scale(0.72) translate(23 23)",
            "translate(-2 -2) scale(0.72) translate(23 23)",
            "translate(12 12) scale(0.72) translate(23 23)",
            "translate(12 12)");

    /** 창 한 장(손으로 그린 듯 모서리 반경이 조금씩 다른 둥근 사각형). 두 판이 같다. */
    static final String WINDOW =
            "M21 15.5 C40 14.6 80 14.4 99.5 15.8 C104.2 16.1 106.6 19 106.8 23.5 C107.6 47 107.4 75 106.5 97"
                    + " C106.3 101.8 103.4 104.6 98.5 104.8 C76 105.6 44 105.5 21.5 104.6 C16.8 104.4 14.1 101.5 13.9 96.8"
                    + " C13 74 13.1 46 13.8 23.2 C14 18.6 16.6 15.7 21 15.5 Z";

    private final String mark;
    private final double markStroke;
    private final List<String> windowTransforms;
    private final String markTransform;
    private final List<Shape> windows;
    private final Shape markShape;
    private final AffineTransform markAt;
    private final Rectangle2D bounds;

    LogoArt(String mark, double markStroke, String back, String middle, String front, String markTransform) {
        this.mark = mark;
        this.markStroke = markStroke;
        this.windowTransforms = List.of(back, middle, front);
        this.markTransform = markTransform;
        List<Shape> shapes = new ArrayList<>();
        for (String transform : windowTransforms) {
            shapes.add(SvgPath.transform(transform).createTransformedShape(SvgPath.parse(WINDOW)));
        }
        this.windows = List.copyOf(shapes);
        this.markShape = SvgPath.parse(mark);
        this.markAt = SvgPath.transform(markTransform);
        Rectangle2D union = markAt.createTransformedShape(stroke().createStrokedShape(markShape))
                .getBounds2D();
        for (Shape window : windows) {
            Rectangle2D.union(union, window.getBounds2D(), union);
        }
        this.bounds = union;
    }

    /** 한 획 t 의 붓(둥근 끝 · 둥근 꺾임). */
    BasicStroke stroke() {
        return new BasicStroke((float) markStroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    }

    /** 창 세 장과 획 굵기까지 넣은 기호가 차지하는 사각형(viewBox 단위). 아이콘은 이 사각형을 칸에 맞춘다. */
    Rectangle2D bounds() {
        return (Rectangle2D) bounds.clone();
    }

    String window() {
        return WINDOW;
    }

    /** 뒤 · 중간 · 앞 창의 변환 글자. */
    List<String> windowTransforms() {
        return windowTransforms;
    }

    String mark() {
        return mark;
    }

    String markTransform() {
        return markTransform;
    }

    /** 한 획 t 의 굵기(viewBox 단위). */
    double markStroke() {
        return markStroke;
    }

    /** 꺾쇠 {@code >} 가 세로획에서 오른쪽으로 나간 길이(셋째 꼭짓점 x − 첫 꼭짓점 x). */
    double chevronDepth() {
        PathIterator it = markShape.getPathIterator(null);
        double[] coords = new double[6];
        List<Double> xs = new ArrayList<>();
        while (!it.isDone() && xs.size() < 3) {
            it.currentSegment(coords);
            xs.add(coords[0]);
            it.next();
        }
        return xs.get(2) - xs.get(0);
    }

    /** 변환을 마친 창 세 장(뒤 → 앞). */
    List<Shape> windows() {
        return windows;
    }

    /** 변환 전 기호 경로. {@link #markTransform} 을 그래픽에 걸고 그어야 SVG 처럼 획 굵기도 같이 변한다. */
    Shape markShape() {
        return markShape;
    }

    AffineTransform markAt() {
        return new AffineTransform(markAt);
    }
}
