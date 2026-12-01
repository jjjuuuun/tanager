package tanager.ui.status;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** CPU · 메모리 그래프의 최근 표본(순수, #286). 상태줄에만 두는 일시 상태다. */
class UsageTrendTest {

    @Test
    @DisplayName("빈 이력에 표본을 더하면 들어온 순서대로 쌓이고, 원래 이력은 그대로다")
    void appends() {
        // given
        UsageTrend empty = UsageTrend.empty();

        // when
        UsageTrend trend = empty.with(0.2).with(0.5);

        // then
        assertThat(trend.values()).containsExactly(0.2, 0.5);
        assertThat(empty.values()).isEmpty();
    }

    @Test
    @DisplayName("최근 60개만 남기고 가장 오래된 것부터 버린다")
    void keepsLatest() {
        // given
        UsageTrend trend = UsageTrend.empty();

        // when
        for (int i = 0; i < 70; i++) {
            trend = trend.with(i / 100.0);
        }

        // then
        assertThat(UsageTrend.CAPACITY).isEqualTo(60);
        assertThat(trend.values()).hasSize(60);
        assertThat(trend.values().getFirst()).isEqualTo(0.10);
        assertThat(trend.values().getLast()).isEqualTo(0.69);
    }

    @Test
    @DisplayName("0~1 밖의 값은 끝으로 자른다")
    void clamps() {
        // when
        UsageTrend trend = UsageTrend.empty().with(-0.5).with(1.5);

        // then
        assertThat(trend.values()).containsExactly(0.0, 1.0);
    }
}
