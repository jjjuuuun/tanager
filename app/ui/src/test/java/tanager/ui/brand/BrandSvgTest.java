package tanager.ui.brand;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tanager.ui.theme.LogoColors;
import tanager.ui.theme.SoftTheme;

/**
 * {@code docs/brand/} 의 원본 SVG 와 앱이 Java2D 로 그리는 로고가 같은 경로 · 변환 · 획 굵기 · 색이다(#114). 한쪽만 고치면 깨진다.
 */
class BrandSvgTest {
    // Gradle 은 테스트를 모듈 폴더(app/ui)에서 돌린다
    private static final Path BRAND = Path.of("..", "..", "docs", "brand");

    private static String svg(String name) throws IOException {
        return Files.readString(BRAND.resolve(name), StandardCharsets.UTF_8);
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static String hex(java.awt.Color color) {
        return String.format("#%06X", color.getRGB() & 0xFFFFFF);
    }

    private static void assertSameArt(String text, LogoArt art) {
        assertThat(text).contains("d=\"" + art.window() + "\"");
        for (String transform : art.windowTransforms()) {
            assertThat(text).contains("transform=\"" + transform + "\"");
        }
        assertThat(text).contains("d=\"" + art.mark() + "\"");
        assertThat(text).contains("transform=\"" + art.markTransform() + "\"");
        assertThat(text).contains("stroke-width=\"" + number(art.markStroke()) + "\"");
        assertThat(text).contains("viewBox=\"0 0 120 120\"");
    }

    @Test
    @DisplayName("원본 로고 SVG 는 원본 판(FULL)과 같다")
    void logoSvg_matchesFullArt() throws IOException {
        assertSameArt(svg("tanager-logo.svg"), LogoArt.FULL);
    }

    @Test
    @DisplayName("작은 크기 SVG 는 작은 판(SMALL)과 같다")
    void smallSvg_matchesSmallArt() throws IOException {
        assertSameArt(svg("tanager-logo-small.svg"), LogoArt.SMALL);
    }

    @Test
    @DisplayName("창 없는 단독 기호 SVG 는 원본 판의 기호를 옮기고 키운 것이다")
    void markSvg_isStandaloneMark() throws IOException {
        String text = svg("tanager-mark.svg");

        assertThat(text).contains("d=\"" + LogoArt.FULL.mark() + "\"");
        assertThat(text).contains("transform=\"translate(-30 -26) scale(1.35)\"");
        assertThat(text).contains("stroke-width=\"7\"");
    }

    @ParameterizedTest
    @DisplayName("SVG 의 색은 테마 파일의 로고 색과 같다(다크는 기본, 라이트는 prefers-color-scheme)")
    @CsvSource({"tanager-logo.svg", "tanager-logo-small.svg", "tanager-mark.svg"})
    void svgColors_matchThemes(String name) throws IOException {
        // given
        String text = svg(name);
        int light = text.indexOf("prefers-color-scheme: light");

        // then
        assertThat(light).as("라이트 테마 구간").isPositive();
        for (SoftTheme theme : SoftTheme.values()) {
            LogoColors colors = LogoColors.of(theme);
            String part = theme.dark() ? text.substring(0, light) : text.substring(light);
            assertThat(part).as("%s mark", theme).containsIgnoringCase(hex(colors.mark()));
            if (!name.equals("tanager-mark.svg")) {
                assertThat(part)
                        .as("%s 창", theme)
                        .containsIgnoringCase(hex(colors.back()))
                        .containsIgnoringCase(hex(colors.middle()))
                        .containsIgnoringCase(hex(colors.front()));
            }
        }
    }
}
