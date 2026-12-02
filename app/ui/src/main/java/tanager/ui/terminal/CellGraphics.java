package tanager.ui.terminal;

import com.formdev.flatlaf.util.Graphics2DProxy;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;

/**
 * JediTerm 이 한 번 그리는 동안 쓰는 그래픽. 상자 그림 · 블록 문자만 가로채 칸에 맞춰 그리고({@link BoxGlyphs}, #321) 나머지는 Swing 이 준 클립 안에서 그대로
 * 넘긴다.
 *
 * <p>JediTerm 3.76 의 그리기는 private 이지만 글자는 모두 칸마다 {@code drawChars} 로 온다. 본문 · 선택 · 찾기 · 커서가 같은 길이라 색은
 * 이미 정해져 있다.
 */
final class CellGraphics extends Graphics2DProxy {
    private static final AffineTransform DEVICE = new AffineTransform();

    private final Graphics2D delegate;
    private final Dimension cell;
    // Swing 이 준 다시 그릴 영역. 화면 밖 이미지처럼 없으면 null
    private final Shape outerClip;
    private final AffineTransform toDevice;
    private final boolean upright;
    private final int light;
    private final BoxGlyphs glyphs;

    /** @param cell 칸 크기(그리는 동안 바뀌지 않는다) */
    CellGraphics(Graphics2D delegate, Dimension cell) {
        super(delegate);
        this.delegate = delegate;
        this.cell = cell;
        this.outerClip = delegate.getClip();
        this.toDevice = delegate.getTransform();
        this.upright = toDevice.getShearX() == 0
                && toDevice.getShearY() == 0
                && toDevice.getScaleX() > 0
                && toDevice.getScaleY() > 0;
        this.light = Math.max(1, (int) Math.round(cell.width * toDevice.getScaleX() / 8));
        this.glyphs = new BoxGlyphs(delegate);
    }

    /**
     * JediTerm 은 글자마다 클립을 새로 걸고 끝에 {@code null} 로 푼다. 그러면 Swing 이 다시 그리라고 한 영역 밖(위에 겹친 팝업 · 손잡이 자리)을
     * 덧칠하므로 늘 바깥 클립 안으로 묶는다.
     */
    @Override
    public void setClip(Shape clip) {
        delegate.setClip(outerClip == null ? clip : outerClip);
        if (outerClip != null && clip != null) {
            delegate.clip(clip);
        }
    }

    @Override
    public void setClip(int x, int y, int width, int height) {
        if (outerClip == null) {
            delegate.setClip(x, y, width, height);
            return;
        }
        delegate.setClip(outerClip);
        delegate.clipRect(x, y, width, height);
    }

    @Override
    public void drawChars(char[] data, int offset, int length, int x, int baseline) {
        if (length != 1 || !upright || !BoxGlyphs.handles(data[offset])) {
            super.drawChars(data, offset, length, x, baseline);
            return;
        }
        // 기준선은 그 줄 칸 안에 있다 — 칸의 위쪽 변은 줄 번호로 되돌린다
        int cellTop = Math.floorDiv(baseline - 1, cell.height) * cell.height;
        int left = deviceX(x);
        int top = deviceY(cellTop);
        int right = deviceX(x + cell.width);
        int bottom = deviceY(cellTop + cell.height);
        // JediTerm 은 줄 간격의 위쪽 절반을 클립으로 잘라 낸다. 블록은 그 자리까지 채워야 윗줄과 이어진다.
        // 클립은 장치 좌표로 기억되므로 변환을 바꾸기 전에 건다
        Shape clip = delegate.getClip();
        delegate.setClip(outerClip);
        delegate.setTransform(DEVICE);
        glyphs.draw(data[offset], left, top, right - left, bottom - top, light);
        delegate.setTransform(toDevice);
        delegate.setClip(clip);
    }

    /**
     * 아무것도 하지 않는다. 원래 그래픽은 Swing 것이고, {@code Graphics.finalize()} 가 이 메서드를 부르므로 넘기면 GC 때 아직 쓰는 그래픽이
     * 죽는다.
     */
    @Override
    public void dispose() {}

    // 칸 배경(fillRect)과 같은 규칙: 픽셀 중심이 안쪽이면 그 칸이다
    private int deviceX(int x) {
        return (int) Math.ceil(x * toDevice.getScaleX() + toDevice.getTranslateX() - 0.5);
    }

    private int deviceY(int y) {
        return (int) Math.ceil(y * toDevice.getScaleY() + toDevice.getTranslateY() - 0.5);
    }
}
