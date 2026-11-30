package tanager.ui.pane;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 창 머리줄 버튼(#273, ADR-0006 개정 공통 규칙 "창 머리줄 버튼"): 포커스 창과 마우스를 올린 창만 ▥ ▤ ⛶ ⋯ ×, 나머지 창은 ⋯ × 만 — 좁은 창에서도
 * 경로가 보이게.
 */
class HeaderButtonsTest {

    @Test
    @DisplayName("포커스 창은 분할 · 줌 · ⋯ · × 를 모두 보인다")
    void focusedShowsAll() {
        assertThat(HeaderButtons.visible(true, false))
                .containsExactly(
                        HeaderButtons.Button.SPLIT_RIGHT,
                        HeaderButtons.Button.SPLIT_DOWN,
                        HeaderButtons.Button.ZOOM,
                        HeaderButtons.Button.MORE,
                        HeaderButtons.Button.CLOSE);
    }

    @Test
    @DisplayName("마우스를 올린 창도 모두 보인다")
    void hoveredShowsAll() {
        assertThat(HeaderButtons.visible(false, true)).hasSize(5);
    }

    @Test
    @DisplayName("포커스도 마우스도 없는 창은 ⋯ · × 만")
    void othersShowMoreAndClose() {
        assertThat(HeaderButtons.visible(false, false))
                .containsExactly(HeaderButtons.Button.MORE, HeaderButtons.Button.CLOSE);
    }
}
