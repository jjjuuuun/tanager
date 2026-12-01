package tanager.ui.motion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 누르면 한 바퀴 도는 표시(#308). 가짜 박자 · 시계로 sleep 없이 본다. */
class SpinTest {
    private static final Motion ON = new Motion(Duration.ofMillis(180), true);
    private static final Motion OFF = new Motion(Duration.ofMillis(180), false);
    private static final Duration TURN = Duration.ofMillis(600);

    private final ManualTicker ticker = new ManualTicker();
    private final List<Double> angles = new ArrayList<>();
    private final List<Boolean> highlights = new ArrayList<>();

    private Spin spin(Motion motion) {
        return new Spin(() -> motion, () -> TURN, ticker, ticker::nanoTime, new Spin.Face() {
            @Override
            public void turn(double fraction) {
                angles.add(fraction);
            }

            @Override
            public void highlight(boolean on) {
                highlights.add(on);
            }
        });
    }

    @Test
    @DisplayName("일이 금방 끝나도 한 바퀴를 다 돌고 각도 0 에서 멈춘다 — 타이머도 멈춘다")
    void turnsOnceWhenWorkEndsEarly() {
        // given
        Spin spin = spin(ON);

        // when
        boolean started = spin.start();
        spin.finish();
        ticker.advance(300);

        // then — 반 바퀴
        assertThat(started).isTrue();
        assertThat(spin.active()).isTrue();
        assertThat(angles).last().isEqualTo(0.5);

        // when
        ticker.advance(300);

        // then
        assertThat(angles).last().isEqualTo(0.0);
        assertThat(spin.active()).isFalse();
        assertThat(ticker.running()).isFalse();
        assertThat(highlights).isEmpty();
    }

    @Test
    @DisplayName("일이 한 바퀴보다 길면 끝날 때까지 돌고, 끝난 뒤 그 바퀴가 다 돌면 멈춘다")
    void keepsTurningUntilWorkEnds() {
        // given
        Spin spin = spin(ON);
        spin.start();

        // when — 한 바퀴가 지나도 일이 안 끝났다
        ticker.advance(600);
        ticker.advance(300);

        // then
        assertThat(spin.active()).isTrue();
        assertThat(angles).last().isEqualTo(0.5);

        // when — 1.5 바퀴에서 끝난다 → 두 바퀴째 끝(1200ms)에서 멈춘다
        spin.finish();
        ticker.advance(200);

        // then
        assertThat(spin.active()).isTrue();

        // when
        ticker.advance(100);

        // then
        assertThat(spin.active()).isFalse();
        assertThat(angles).last().isEqualTo(0.0);
        assertThat(ticker.running()).isFalse();
    }

    @Test
    @DisplayName("도는 중에 다시 시작하면 무시한다(false) — 처음부터 다시 돌지 않는다")
    void ignoresStartWhileActive() {
        // given
        Spin spin = spin(ON);
        spin.start();
        ticker.advance(300);

        // when
        boolean again = spin.start();
        spin.finish();
        ticker.advance(300);

        // then
        assertThat(again).isFalse();
        assertThat(ticker.starts()).isEqualTo(1);
        assertThat(spin.active()).isFalse();
    }

    @Test
    @DisplayName("애니메이션을 끄면 돌지 않고 한 바퀴 시간 동안 강조했다가 돌아온다")
    void highlightsInsteadWhenMotionOff() {
        // given
        Spin spin = spin(OFF);

        // when
        spin.start();
        spin.finish();
        ticker.advance(300);

        // then
        assertThat(spin.active()).isTrue();
        assertThat(highlights).containsExactly(true);

        // when
        ticker.advance(300);

        // then
        assertThat(spin.active()).isFalse();
        assertThat(highlights).containsExactly(true, false);
        assertThat(angles).allMatch(angle -> angle == 0.0);
        assertThat(ticker.running()).isFalse();
    }

    @Test
    @DisplayName("돌지 않을 때 끝내기는 아무 일도 하지 않는다")
    void finishWhenIdleDoesNothing() {
        // given
        Spin spin = spin(ON);

        // when
        spin.finish();

        // then
        assertThat(spin.active()).isFalse();
        assertThat(angles).isEmpty();
        assertThat(ticker.starts()).isZero();
    }
}
