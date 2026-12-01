package tanager.domain.monitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** /proc/stat 누적 틱 두 표본의 차이로 잰 WSL CPU 사용률(FR-MON-02, #295). */
class CpuTicksTest {

    @Test
    @DisplayName("사용률 = (총 틱 증가 − 쉰 틱 증가) ÷ 총 틱 증가")
    void loadFromDifference() {
        // given
        CpuTicks before = new CpuTicks(10_000, 8_000);
        CpuTicks after = new CpuTicks(10_400, 8_300);

        // when / then: 400 틱 중 100 틱 일함
        assertThat(after.loadSince(before))
                .hasValueSatisfying(load -> assertThat(load).isCloseTo(0.25, within(1e-9)));
    }

    @Test
    @DisplayName("다 쉬었으면 0, 하나도 안 쉬었으면 1 이다")
    void bounds() {
        CpuTicks before = new CpuTicks(1_000, 500);

        assertThat(new CpuTicks(1_200, 700).loadSince(before)).contains(0.0);
        assertThat(new CpuTicks(1_200, 500).loadSince(before)).contains(1.0);
    }

    @Test
    @DisplayName("틱이 늘지 않았거나 줄었으면(VM 재시작) 값이 없다")
    void unknownWithoutProgress() {
        CpuTicks before = new CpuTicks(10_000, 8_000);

        assertThat(before.loadSince(before)).isEmpty();
        assertThat(new CpuTicks(500, 400).loadSince(before)).isEmpty();
        assertThat(new CpuTicks(10_100, 7_900).loadSince(before)).isEmpty();
    }

    @Test
    @DisplayName("불변식: 0 ≤ idle ≤ total")
    void invariants() {
        assertThatIllegalArgumentException().isThrownBy(() -> new CpuTicks(10, 11));
        assertThatIllegalArgumentException().isThrownBy(() -> new CpuTicks(10, -1));
    }
}
