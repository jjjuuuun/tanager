package tanager.domain.monitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 사용률 4단계(낮음 · 보통 · 높음 · 위험)의 경계(FR-MON-03, #295). */
class UsageBandsTest {

    @ParameterizedTest(name = "임계값 85% 에서 {0} → {1}")
    @DisplayName("기본 경계는 50% · 75% · 임계값이다")
    @CsvSource({
        "0.0, LOW",
        "0.40, LOW",
        "0.4999, LOW",
        "0.50, MODERATE",
        "0.60, MODERATE",
        "0.75, HIGH",
        "0.80, HIGH",
        "0.85, CRITICAL",
        "0.90, CRITICAL",
        "1.0, CRITICAL"
    })
    void defaultBands(double ratio, UsageLevel expected) {
        assertThat(UsageLevel.of(ratio, 0.85)).isEqualTo(expected);
    }

    @Test
    @DisplayName("임계값이 75% 이하면 높음 경계가 임계값으로 내려와 높음 단계는 비고, 위험이 보통 위에 바로 온다")
    void thresholdBelowHigh() {
        // given
        UsageBands bands = UsageBands.of(0.60);

        // then
        assertThat(bands).isEqualTo(new UsageBands(0.50, 0.60, 0.60));
        assertThat(bands.level(0.55)).isEqualTo(UsageLevel.MODERATE);
        assertThat(bands.level(0.60)).isEqualTo(UsageLevel.CRITICAL);
        assertThat(bands.level(0.70)).isEqualTo(UsageLevel.CRITICAL);
    }

    @Test
    @DisplayName("임계값이 50% 이하면 보통 · 높음 경계도 임계값으로 내려와 낮음 다음이 바로 위험이다")
    void thresholdBelowModerate() {
        // given
        UsageBands bands = UsageBands.of(0.40);

        // then
        assertThat(bands).isEqualTo(new UsageBands(0.40, 0.40, 0.40));
        assertThat(bands.level(0.39)).isEqualTo(UsageLevel.LOW);
        assertThat(bands.level(0.40)).isEqualTo(UsageLevel.CRITICAL);
    }

    @Test
    @DisplayName("어떤 임계값에서도 사용률이 오르면 단계는 내려가지 않는다(뒤집히지 않는다)")
    void monotonicForEveryThreshold() {
        for (int t = 1; t <= 100; t++) {
            UsageLevel previous = UsageLevel.LOW;
            for (int r = 0; r <= 100; r++) {
                UsageLevel level = UsageLevel.of(r / 100.0, t / 100.0);
                assertThat(level).as("임계값 %d%% · 사용률 %d%%", t, r).isGreaterThanOrEqualTo(previous);
                previous = level;
            }
            assertThat(UsageLevel.of(t / 100.0, t / 100.0)).isEqualTo(UsageLevel.CRITICAL);
        }
    }

    @Test
    @DisplayName("단계가 시작하는 비율 — 낮음은 0")
    void starts() {
        UsageBands bands = UsageBands.of(0.90);

        assertThat(bands.start(UsageLevel.LOW)).isZero();
        assertThat(bands.start(UsageLevel.MODERATE)).isEqualTo(0.50);
        assertThat(bands.start(UsageLevel.HIGH)).isEqualTo(0.75);
        assertThat(bands.start(UsageLevel.CRITICAL)).isEqualTo(0.90);
    }

    @Test
    @DisplayName("불변식: 0 < 보통 ≤ 높음 ≤ 위험 ≤ 1")
    void invariants() {
        assertThatIllegalArgumentException().isThrownBy(() -> new UsageBands(0.6, 0.5, 0.9));
        assertThatIllegalArgumentException().isThrownBy(() -> new UsageBands(0.5, 0.95, 0.9));
        assertThatIllegalArgumentException().isThrownBy(() -> new UsageBands(0, 0.5, 0.9));
        assertThatIllegalArgumentException().isThrownBy(() -> new UsageBands(0.5, 0.75, 1.1));
        assertThatIllegalArgumentException().isThrownBy(() -> UsageBands.of(0));
    }

    @Test
    @DisplayName("atMost 는 두 단계 중 낮은 쪽이다")
    void atMost() {
        assertThat(UsageLevel.CRITICAL.atMost(UsageLevel.HIGH)).isEqualTo(UsageLevel.HIGH);
        assertThat(UsageLevel.MODERATE.atMost(UsageLevel.HIGH)).isEqualTo(UsageLevel.MODERATE);
    }
}
