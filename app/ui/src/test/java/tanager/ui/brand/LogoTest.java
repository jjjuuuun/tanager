package tanager.ui.brand;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.ui.theme.LogoColors;
import tanager.ui.theme.SoftTheme;

/** 로고 Y6 를 크기별로 그린다(#114). 작은 크기(16 ~ 24px)는 따로 다듬은 판이다. */
class LogoTest {
    private static final LogoColors DARK = LogoColors.of(SoftTheme.DARK);

    private static Set<Integer> opaqueColors(BufferedImage image) {
        Set<Integer> colors = new HashSet<>();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                if (argb >>> 24 == 0xFF) {
                    colors.add(argb & 0xFFFFFF);
                }
            }
        }
        return colors;
    }

    private static int rgb(Color color) {
        return color.getRGB() & 0xFFFFFF;
    }

    @ParameterizedTest
    @ValueSource(ints = {16, 20, 24})
    @DisplayName("24px 이하는 작은 판으로 그린다")
    void artFor_small(int pixels) {
        assertThat(Logo.artFor(pixels)).isEqualTo(LogoArt.SMALL);
    }

    @ParameterizedTest
    @ValueSource(ints = {25, 32, 36, 48, 256})
    @DisplayName("24px 보다 크면 원본 판으로 그린다")
    void artFor_full(int pixels) {
        assertThat(Logo.artFor(pixels)).isEqualTo(LogoArt.FULL);
    }

    @Test
    @DisplayName("작은 판은 획이 더 굵고 꺾쇠가 더 크다")
    void smallArt_thickerStrokeLargerChevron() {
        assertThat(LogoArt.SMALL.markStroke()).isGreaterThan(LogoArt.FULL.markStroke());
        assertThat(LogoArt.SMALL.chevronDepth()).isGreaterThan(LogoArt.FULL.chevronDepth());
    }

    @Test
    @DisplayName("원본 판의 꺾쇠는 세로획에서 오른쪽으로 16 나간다")
    void fullArt_chevronDepth() {
        assertThat(LogoArt.FULL.chevronDepth()).isEqualTo(16.0);
        assertThat(LogoArt.FULL.markStroke()).isEqualTo(6.5);
    }

    @ParameterizedTest
    @ValueSource(ints = {16, 24, 32, 64, 256})
    @DisplayName("정사각형 투명 그림이고 모서리는 비어 있다")
    void image_squareTransparentCorners(int size) {
        // when
        BufferedImage image = Logo.image(size, DARK);

        // then
        assertThat(image.getWidth()).isEqualTo(size);
        assertThat(image.getHeight()).isEqualTo(size);
        assertThat(image.getColorModel().hasAlpha()).isTrue();
        assertThat(image.getRGB(0, 0) >>> 24).isZero();
        assertThat(image.getRGB(size - 1, 0) >>> 24).isZero();
        assertThat(image.getRGB(0, size - 1) >>> 24).isZero();
        assertThat(image.getRGB(size - 1, size - 1) >>> 24).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {16, 24, 32, 48, 256})
    @DisplayName("그림 둘레의 빈칸을 잘라 칸을 거의 채운다(한 변의 1/32 만 남긴다)")
    void image_fillsCanvas(int size) {
        // given
        BufferedImage image = Logo.image(size, DARK);
        int minX = size;
        int minY = size;
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (image.getRGB(x, y) >>> 24 > 0) {
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
        }

        // then — 긴 변이 칸의 90% 이상이고 가운데에 놓인다
        int span = Math.max(maxX - minX, maxY - minY) + 1;
        assertThat(span).isGreaterThanOrEqualTo((int) Math.floor(size * 0.9));
        assertThat(Math.abs(minX - (size - 1 - maxX))).as("좌우 여백 차").isLessThanOrEqualTo(Math.max(1, size / 32));
        assertThat(Math.abs(minY - (size - 1 - maxY))).as("위아래 여백 차").isLessThanOrEqualTo(Math.max(1, size / 32));
    }

    @Test
    @DisplayName("창 세 장과 한 획 t 의 색이 모두 보인다")
    void image_containsAllColors() {
        // when
        Set<Integer> colors = opaqueColors(Logo.image(256, DARK));

        // then
        assertThat(colors).contains(rgb(DARK.back()), rgb(DARK.middle()), rgb(DARK.front()), rgb(DARK.mark()));
    }

    @Test
    @DisplayName("16px 에서도 한 획 t 가 남는다")
    void image_smallKeepsMark() {
        // when
        BufferedImage image = Logo.image(16, DARK);

        // then — 색이 꽉 찬 화소가 아니어도 t 색 쪽으로 기운 화소가 있어야 한다
        int markish = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                Color c = new Color(image.getRGB(x, y), true);
                if (c.getAlpha() == 255 && c.getBlue() > 150) {
                    markish++;
                }
            }
        }
        assertThat(markish).isGreaterThanOrEqualTo(6);
    }

    @Test
    @DisplayName("화면 배율이 곱해진 그래픽에서는 실제 화소 크기로 판을 고른다")
    void paint_scaledGraphics_usesDevicePixels() {
        // given — 24 논리 px 를 150% 로 그리면 36 화소다
        BufferedImage scaled = new BufferedImage(36, 36, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = scaled.createGraphics();
        g.scale(1.5, 1.5);

        // when
        LogoArt art = Logo.paint(g, DARK, 0, 0, 24);
        g.dispose();

        // then
        assertThat(art).isEqualTo(LogoArt.FULL);
    }
}
