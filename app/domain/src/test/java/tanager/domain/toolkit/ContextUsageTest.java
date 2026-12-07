package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 대화 하나의 컨텍스트 사용률(#376). */
class ContextUsageTest {

    @Test
    @DisplayName("퍼센트로 만들고 화면에는 내림한 정수 퍼센트를 보인다 — 99.6% 를 100% 로 보이지 않는다")
    void percentIsFloored() {
        assertThat(ContextUsage.ofPercent(45).percent()).isEqualTo(45);
        assertThat(ContextUsage.ofPercent(45).ratio()).isEqualTo(0.45);
        assertThat(ContextUsage.ofPercent(99.6).percent()).isEqualTo(99);
        assertThat(ContextUsage.ofPercent(29).percent()).isEqualTo(29);
        assertThat(ContextUsage.ofPercent(0).percent()).isZero();
    }

    @Test
    @DisplayName("0~100 밖은 끝으로 맞추고, 수가 아니면 만들지 않는다")
    void clampsAndRejectsNonNumbers() {
        assertThat(ContextUsage.ofPercent(130)).isEqualTo(new ContextUsage(1.0));
        assertThat(ContextUsage.ofPercent(-5)).isEqualTo(new ContextUsage(0.0));
        assertThatThrownBy(() -> ContextUsage.ofPercent(Double.NaN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ContextUsage(Double.POSITIVE_INFINITY))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
