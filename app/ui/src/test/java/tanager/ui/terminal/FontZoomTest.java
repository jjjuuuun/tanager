package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 터미널 글자 임시 배율(#273, 보기 › 글자 크게 Ctrl+Alt+= · 작게 Ctrl+Alt+- · 원래 크기 Ctrl+Alt+0). 설정의 크기 값은 바꾸지 않는다. */
class FontZoomTest {

    @Test
    @DisplayName("처음은 0 단계 — 설정 크기 그대로다")
    void startsAtConfigSize() {
        assertThat(FontZoom.NONE.size(14)).isEqualTo(14);
    }

    @Test
    @DisplayName("크게는 1pt, 작게는 1pt 씩 — 원래 크기는 0 단계로")
    void stepsByOnePoint() {
        // when
        FontZoom bigger = FontZoom.NONE.bigger(14).bigger(14);
        FontZoom smaller = FontZoom.NONE.smaller(14);

        // then
        assertThat(bigger.size(14)).isEqualTo(16);
        assertThat(smaller.size(14)).isEqualTo(13);
        assertThat(bigger.reset()).isEqualTo(FontZoom.NONE);
    }

    @Test
    @DisplayName("설정 범위 8 ~ 32 를 넘지 않는다 — 끝에서 더 눌러도 단계가 쌓이지 않는다")
    void clampsToConfigRange() {
        // when
        FontZoom up = FontZoom.NONE;
        for (int i = 0; i < 40; i++) {
            up = up.bigger(30);
        }
        FontZoom down = FontZoom.NONE;
        for (int i = 0; i < 40; i++) {
            down = down.smaller(10);
        }

        // then
        assertThat(up.size(30)).isEqualTo(32);
        assertThat(up.smaller(30).size(30)).isEqualTo(31);
        assertThat(down.size(10)).isEqualTo(8);
        assertThat(down.bigger(10).size(10)).isEqualTo(9);
    }
}
