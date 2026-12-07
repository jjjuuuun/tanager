package tanager.ui.motion;

import java.time.Duration;
import java.util.Objects;
import java.util.function.DoubleConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import javax.swing.UIManager;

/**
 * 멈출 때까지 계속 도는 표시(#387 — 사이드바의 대화 준비 중 원호). {@link Spin} 은 눌린 버튼이 적어도 한 바퀴를 돌고 멈추지만, 이것은 {@link #stop}
 * 하면 바로 각도 0 이고 곧바로 다시 {@link #start} 할 수 있다. 한 바퀴 시간은 {@link Spin} 과 같은 테마 토큰({@value Spin#TURN_KEY}).
 *
 * <p>애니메이션이 꺼져 있으면({@link Motion#instant()}) 박자를 켜지 않는다 — 부르는 쪽이 글자로 그린다. {@link Motion} 은 시작할 때마다 새로
 * 읽는다. EDT 에서만 쓴다.
 */
public final class Loop {
    private final Supplier<Motion> motion;
    private final Supplier<Duration> turn;
    private final Ticker ticker;
    private final LongSupplier nanoTime;
    private final DoubleConsumer face;
    private boolean running;
    private long startedAt;
    private long turnNanos;

    /**
     * 한 바퀴 시간은 설치된 테마에서, 박자는 Swing 타이머 · 시스템 시계로.
     *
     * @param face 각도(0..1 바퀴)를 받아 다시 그린다. 멈추면 0
     */
    public Loop(Supplier<Motion> motion, DoubleConsumer face) {
        this(
                motion,
                () -> Duration.ofMillis(Math.max(0, UIManager.getInt(Spin.TURN_KEY))),
                new SwingTicker(),
                System::nanoTime,
                face);
    }

    Loop(Supplier<Motion> motion, Supplier<Duration> turn, Ticker ticker, LongSupplier nanoTime, DoubleConsumer face) {
        this.motion = Objects.requireNonNull(motion, "motion");
        this.turn = Objects.requireNonNull(turn, "turn");
        this.ticker = Objects.requireNonNull(ticker, "ticker");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
        this.face = Objects.requireNonNull(face, "face");
    }

    /** 돌기 시작한다. 이미 돌면 그대로 이어 돈다. 애니메이션이 꺼졌거나 한 바퀴 시간이 0 이면 아무 일도 없다. */
    public void start() {
        if (running) {
            return;
        }
        long nanos = turn.get().toNanos();
        if (motion.get().instant() || nanos <= 0) {
            return;
        }
        running = true;
        turnNanos = nanos;
        startedAt = nanoTime.getAsLong();
        ticker.start(this::tick);
    }

    /** 멈추고 각도 0 으로. 돌지 않으면 아무 일도 없다. */
    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        ticker.stop();
        face.accept(0);
    }

    /** 도는 중인가. */
    public boolean running() {
        return running;
    }

    private void tick() {
        if (running) {
            long elapsed = nanoTime.getAsLong() - startedAt;
            face.accept((elapsed % turnNanos) / (double) turnNanos);
        }
    }
}
