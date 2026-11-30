package tanager.ui.brand;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import tanager.ui.theme.LogoColors;

/** 로고 Y6 를 Java2D 로 그린다(#114). 색은 {@link LogoColors}(테마 파일)에서만 받는다. */
final class Logo {
    /** 이 화소 수 이하면 작은 판으로 그린다. */
    static final int SMALL_MAX = 24;
    /** 칸 둘레에 남기는 빈칸(한 변에 대한 비율). 작은 칸에서도 1px 은 남겨 둥근 모서리가 칸 모서리에 번지지 않게 한다. */
    private static final double MARGIN = 1.0 / 32;

    private static final double MIN_MARGIN = 1;

    private Logo() {}

    /** 실제 화소 크기에 맞는 판. */
    static LogoArt artFor(double devicePixels) {
        return devicePixels <= SMALL_MAX ? LogoArt.SMALL : LogoArt.FULL;
    }

    /**
     * {@code (x, y)} 에 한 변 {@code size}(논리 px)로 그리고 고른 판을 돌려준다. 판은 그래픽에 걸린 화면 배율까지 곱한 실제 화소 크기로 고른다 —
     * 제목 표시줄의 24px 도 150% 화면에서는 36 화소라 원본 판이 낫다.
     *
     * <p>원본 SVG 는 viewBox 둘레에 12% 쯤 빈칸이 있다. 아이콘 칸에서는 그만큼 작아 보이므로 그림이 차지하는 사각형({@link LogoArt#bounds})을
     * 한 변의 1/32(최소 1px)만 남기고 칸 가운데에 맞춘다. 판의 모양 · 비율은 그대로다.
     */
    static LogoArt paint(Graphics2D g, LogoColors colors, double x, double y, double size) {
        double device = size
                * Math.max(
                        Math.abs(g.getTransform().getScaleX()),
                        Math.abs(g.getTransform().getScaleY()));
        LogoArt art = artFor(device);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            Rectangle2D bounds = art.bounds();
            double margin = Math.max(MIN_MARGIN, size * MARGIN);
            double scale = (size - 2 * margin) / Math.max(bounds.getWidth(), bounds.getHeight());
            g2.translate(x + size / 2, y + size / 2);
            g2.scale(scale, scale);
            g2.translate(-bounds.getCenterX(), -bounds.getCenterY());
            List<Color> fills = List.of(colors.back(), colors.middle(), colors.front());
            List<Shape> windows = art.windows();
            for (int i = 0; i < windows.size(); i++) {
                g2.setColor(fills.get(i));
                g2.fill(windows.get(i));
            }
            g2.transform(art.markAt());
            g2.setColor(colors.mark());
            g2.setStroke(art.stroke());
            g2.draw(art.markShape());
        } finally {
            g2.dispose();
        }
        return art;
    }

    /** 한 변 {@code size} 화소의 투명 바탕 그림. */
    static BufferedImage image(int size, LogoColors colors) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            paint(g, colors, 0, 0, size);
        } finally {
            g.dispose();
        }
        return image;
    }
}
