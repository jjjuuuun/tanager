package tanager.ui.notice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 새 알림이 오면 아이콘이 몇 번 깜빡인다(#391). 애니메이션을 껐으면 깜빡이지 않고 색만 바뀐다. */
class BlinkTest {
    @Test
    @DisplayName("움직임이 켜져 있으면 주의 색으로 시작해 세 번 켜졌다 꺼지고 주의 색으로 끝난다")
    void blinksThreeTimesEndingLit() {
        assertThat(Blink.frames(false)).containsExactly(true, false, true, false, true, false, true);
    }

    @Test
    @DisplayName("애니메이션 줄이기면 깜빡임 프레임이 없다 — 바로 주의 색이다")
    void reducedMotionHasNoFrames() {
        assertThat(Blink.frames(true)).isEmpty();
    }
}
