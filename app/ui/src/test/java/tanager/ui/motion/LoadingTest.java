package tanager.ui.motion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 준비 중 표시의 판정(#387): 시작 뒤 지난 시간 → 단계, 단계 · 애니메이션 설정 → 모양. */
class LoadingTest {
    private static final Instant T0 = Instant.parse("2026-12-04T00:00:00Z");
    private static final Motion ON = new Motion(Duration.ofMillis(180), true);
    private static final Motion OFF = new Motion(Duration.ofMillis(180), false);
    private static final Motion ZERO = new Motion(Duration.ZERO, true);

    @ParameterizedTest(name = "{0}ms 지남 → {1}")
    @CsvSource({"0, READING", "9999, READING", "10000, SLOW", "60000, SLOW", "-500, READING"})
    @DisplayName("10초가 지나면 '아직 읽는 중'이다 — 시계가 거꾸로 가도 읽는 중이다")
    void stageByElapsed(long millis, Loading.Stage expected) {
        // when
        Loading.Stage stage = Loading.stage(T0, T0.plusMillis(millis));

        // then
        assertThat(stage).isEqualTo(expected);
    }

    @Test
    @DisplayName("애니메이션이 켜져 있으면 돌고, 끄거나 전환 시간이 0 이면 돌지 않고 글자만이다 — 단계는 그대로다")
    void lookByMotion() {
        // then
        assertThat(Loading.look(Loading.Stage.READING, ON)).isEqualTo(new Loading.Look(Loading.Stage.READING, true));
        assertThat(Loading.look(Loading.Stage.SLOW, ON)).isEqualTo(new Loading.Look(Loading.Stage.SLOW, true));
        assertThat(Loading.look(Loading.Stage.READING, OFF)).isEqualTo(new Loading.Look(Loading.Stage.READING, false));
        assertThat(Loading.look(Loading.Stage.SLOW, OFF)).isEqualTo(new Loading.Look(Loading.Stage.SLOW, false));
        assertThat(Loading.look(Loading.Stage.READING, ZERO).spins()).isFalse();
    }

    @ParameterizedTest(name = "{0}ms 지남 → {1}ms 뒤")
    @CsvSource({"0, 10000", "2500, 7500", "10000, 0", "12000, 0"})
    @DisplayName("'아직 읽는 중'으로 바뀔 때까지 남은 시간 — 이미 지났으면 0")
    void untilSlow(long elapsed, long remaining) {
        // then
        assertThat(Loading.untilSlow(T0, T0.plusMillis(elapsed))).isEqualTo(Duration.ofMillis(remaining));
    }
}
