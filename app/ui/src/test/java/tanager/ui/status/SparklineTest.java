package tanager.ui.status;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.monitor.UsageLevel;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;
import tanager.ui.theme.ThemeColors;

/** CPU · 메모리 이름표 앞의 작은 실시간 그래프(#286). */
class SparklineTest {
    private LookAndFeel previous;

    @BeforeEach
    void setUp() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void tearDown() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    @Test
    @DisplayName("점: 가장 새 표본이 오른쪽 끝이고, 0% 는 아래 · 100% 는 위다")
    void pointsRightAligned() {
        // when: 칸 3개(간격 5px) 중 둘만 찼다
        List<Point> points = Sparkline.points(List.of(0.0, 1.0), 3, 11, 11);

        // then
        assertThat(points).containsExactly(new Point(5, 10), new Point(10, 0));
    }

    @Test
    @DisplayName("점: 이력이 다 차면 왼쪽 끝부터 오른쪽 끝까지 고르게 놓는다")
    void pointsFull() {
        // when
        List<Point> points = Sparkline.points(List.of(0.5, 0.5, 0.5), 3, 11, 11);

        // then
        assertThat(points).containsExactly(new Point(0, 5), new Point(5, 5), new Point(10, 5));
    }

    @Test
    @DisplayName("점: 표본이 없으면 점도 없다")
    void noPoints() {
        assertThat(Sparkline.points(List.of(), 60, 44, 14)).isEmpty();
    }

    @Test
    @DisplayName("선 색은 단계 색(낮음 ok · 보통 text · 높음 warn · 위험 bad)이고 테마가 바뀌면 새 테마 색이다(#295)")
    void lineColor() throws Exception {
        // given
        UsageTrend trend = UsageTrend.empty().with(0.3);
        Sparkline low = new Sparkline(trend, UsageLevel.LOW);

        // then
        assertThat(low.line()).isEqualTo(ThemeColors.get(ColorToken.OK));
        assertThat(new Sparkline(trend, UsageLevel.MODERATE).line()).isEqualTo(ThemeColors.get(ColorToken.TEXT));
        assertThat(new Sparkline(trend, UsageLevel.HIGH).line()).isEqualTo(ThemeColors.get(ColorToken.WARN));
        assertThat(new Sparkline(trend, UsageLevel.CRITICAL).line()).isEqualTo(ThemeColors.get(ColorToken.BAD));

        // when: 테마 바꿈
        java.awt.Color darkOk = ThemeColors.get(ColorToken.OK);
        UIManager.setLookAndFeel(new SoftLightLaf());

        // then
        assertThat(ThemeColors.get(ColorToken.OK)).isNotEqualTo(darkOk);
        assertThat(low.line()).isEqualTo(ThemeColors.get(ColorToken.OK));
    }

    @Test
    @DisplayName("크기는 가로 44px 이고, 그리면 선 색 화소가 있다")
    void paints() {
        // given
        UsageTrend trend = UsageTrend.empty();
        for (int i = 0; i < 60; i++) {
            trend = trend.with(i % 2 == 0 ? 0.2 : 0.8);
        }
        Sparkline sparkline = new Sparkline(trend, UsageLevel.LOW);
        BufferedImage image =
                new BufferedImage(sparkline.getIconWidth(), sparkline.getIconHeight(), BufferedImage.TYPE_INT_ARGB);

        // when
        var g = image.createGraphics();
        sparkline.paintIcon(null, g, 0, 0);
        g.dispose();

        // then
        assertThat(sparkline.getIconWidth()).isEqualTo(44);
        assertThat(sparkline.getIconHeight()).isBetween(12, 16);
        // 부드럽게 그린 가장자리는 투명도만 다르다 — 색 성분만 본다
        java.awt.Color line = sparkline.line();
        boolean found = false;
        for (int x = 0; x < image.getWidth() && !found; x++) {
            for (int y = 0; y < image.getHeight() && !found; y++) {
                java.awt.Color pixel = new java.awt.Color(image.getRGB(x, y), true);
                found = pixel.getAlpha() > 0
                        && pixel.getRed() == line.getRed()
                        && pixel.getGreen() == line.getGreen()
                        && pixel.getBlue() == line.getBlue();
            }
        }
        assertThat(found).isTrue();
    }
}
