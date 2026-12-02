package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CellGraphicsTest {
    @Test
    @DisplayName("감싼 그래픽이 버려져도(Graphics.finalize → dispose) 원래 그래픽은 계속 그린다 — 주인은 Swing 이다")
    void disposingTheWrapperKeepsTheDelegateAlive() {
        // given
        BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        Graphics2D delegate = image.createGraphics();
        CellGraphics wrapper = new CellGraphics(delegate, new Dimension(2, 2));

        // when
        wrapper.dispose();
        delegate.setColor(Color.WHITE);
        delegate.fillRect(0, 0, 4, 4);

        // then
        assertThat(image.getRGB(1, 1)).isEqualTo(Color.WHITE.getRGB());
    }

    @Test
    @DisplayName("상자 문자를 그린 뒤 변환 · 클립 · 힌트가 그대로다")
    void drawingRestoresGraphicsState() {
        // given
        BufferedImage image = new BufferedImage(60, 60, BufferedImage.TYPE_INT_RGB);
        Graphics2D delegate = image.createGraphics();
        delegate.scale(1.5, 1.5);
        delegate.setClip(4, 6, 20, 20);
        var transform = delegate.getTransform();
        var clip = delegate.getClip().getBounds();
        var stroke = delegate.getStroke();
        var composite = delegate.getComposite();
        CellGraphics wrapper = new CellGraphics(delegate, new Dimension(7, 21));

        // when
        wrapper.drawChars("╭╳▒─".toCharArray(), 0, 1, 4, 16);
        wrapper.drawChars("╭╳▒─".toCharArray(), 1, 1, 4, 16);
        wrapper.drawChars("╭╳▒─".toCharArray(), 2, 1, 4, 16);

        // then
        assertThat(delegate.getTransform()).isEqualTo(transform);
        assertThat(delegate.getClip().getBounds()).isEqualTo(clip);
        assertThat(delegate.getStroke()).isEqualTo(stroke);
        assertThat(delegate.getComposite()).isEqualTo(composite);
    }
}
