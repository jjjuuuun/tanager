package tanager.ui.brand;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.theme.LogoColors;
import tanager.ui.theme.SoftTheme;

/** 창 · 작업 표시줄 · Alt+Tab 아이콘(#114): 화면 배율 100 ~ 250% 의 크기를 모두 준다. */
class AppIconTest {
    @Test
    @DisplayName("크기는 16 · 20 · 24 · 32 · 40 · 48 · 64 · 256 이다")
    void sizes() {
        assertThat(AppIcon.SIZES).containsExactly(16, 20, 24, 32, 40, 48, 64, 256);
    }

    @Test
    @DisplayName("크기마다 그 크기의 정사각형 그림 하나")
    void images_oneSquarePerSize() {
        // when
        List<BufferedImage> images = AppIcon.images();

        // then
        assertThat(images).hasSameSizeAs(AppIcon.SIZES);
        for (int i = 0; i < images.size(); i++) {
            assertThat(images.get(i).getWidth()).isEqualTo(AppIcon.SIZES.get(i));
            assertThat(images.get(i).getHeight()).isEqualTo(AppIcon.SIZES.get(i));
        }
    }

    @Test
    @DisplayName("앱 아이콘은 UI 테마와 상관없이 다크(Midnight) 색이다")
    void images_darkColors() {
        // given
        int mark = LogoColors.of(SoftTheme.DARK).mark().getRGB();
        BufferedImage large = AppIcon.images().getLast();

        // when
        boolean found = false;
        for (int y = 0; y < large.getHeight() && !found; y++) {
            for (int x = 0; x < large.getWidth() && !found; x++) {
                found = large.getRGB(x, y) == mark;
            }
        }

        // then
        assertThat(found).isTrue();
    }
}
