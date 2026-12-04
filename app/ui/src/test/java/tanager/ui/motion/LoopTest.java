package tanager.ui.motion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 끝날 때까지 도는 준비 중 표시(#387). 가짜 박자 · 시계로 sleep 없이 본다. */
class LoopTest {
    private static final Motion ON = new Motion(Duration.ofMillis(180), true);
    private static final Motion OFF = new Motion(Duration.ofMillis(180), false);
    private static final Duration TURN = Duration.ofMillis(600);

    private final ManualTicker ticker = new ManualTicker();
    private final List<Double> angles = new ArrayList<>();

    private Loop loop(Motion motion) {
        return new Loop(() -> motion, () -> TURN, ticker, ticker::nanoTime, angles::add);
    }

    @Test
    @DisplayName("멈출 때까지 바퀴를 거듭 돌고, 멈추면 바로 각도 0 이며 박자도 멈춘다")
    void turnsUntilStopped() {
        // given
        Loop loop = loop(ON);

        // when
        loop.start();
        ticker.advance(300);
        ticker.advance(600);

        // then — 한 바퀴 반
        assertThat(loop.running()).isTrue();
        assertThat(angles).containsExactly(0.5, 0.5);

        // when
        loop.stop();

        // then
        assertThat(loop.running()).isFalse();
        assertThat(ticker.running()).isFalse();
        assertThat(angles).last().isEqualTo(0.0);
    }

    @Test
    @DisplayName("멈춘 바로 뒤에 다시 시작해도 돈다 — 읽기가 끝나자마자 다른 읽기가 시작되는 경우")
    void restartsRightAfterStop() {
        // given
        Loop loop = loop(ON);
        loop.start();
        ticker.advance(100);

        // when
        loop.stop();
        loop.start();
        ticker.advance(150);

        // then
        assertThat(loop.running()).isTrue();
        assertThat(ticker.running()).isTrue();
        assertThat(angles).last().isEqualTo(0.25);
    }

    @Test
    @DisplayName("두 번 시작해도 처음 시각에서 이어 돈다")
    void startTwiceKeepsPhase() {
        // given
        Loop loop = loop(ON);
        loop.start();
        ticker.advance(150);

        // when
        loop.start();
        ticker.advance(150);

        // then
        assertThat(angles).last().isEqualTo(0.5);
        assertThat(ticker.starts()).isEqualTo(1);
    }

    @Test
    @DisplayName("애니메이션을 끄면 박자를 켜지 않는다 — 부르는 쪽이 글자로 그린다")
    void motionOffDoesNotTick() {
        // given
        Loop loop = loop(OFF);

        // when
        loop.start();
        ticker.advance(300);

        // then
        assertThat(loop.running()).isFalse();
        assertThat(ticker.running()).isFalse();
        assertThat(angles).isEmpty();
    }
}
