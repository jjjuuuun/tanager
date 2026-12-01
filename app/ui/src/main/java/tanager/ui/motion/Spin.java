package tanager.ui.motion;

import java.time.Duration;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import javax.swing.UIManager;

/**
 * 누르면 한 바퀴 도는 표시(#308 — "누르면 반응해서 한바퀴 돌아야 하는거 아니야?"). {@link #start} 하면 아이콘을 한 바퀴({@value #TURN_KEY},
 * ms) 돌린다. 일이 그보다 오래 걸리면 {@link #finish} 할 때까지 계속 돌다가, 끝난 뒤 그 바퀴가 다 돌면 각도 0 에서 멈춘다 — 일이 금방 끝나도
 * 적어도 한 바퀴는 돈다.
 *
 * <p>OS · 설정이 애니메이션을 껐으면 돌지 않고 같은 시간 동안 {@link Face#highlight 강조}했다가 돌아온다. {@link Motion} 은 시작할 때마다
 * 새로 읽는다. 멈추면 박자(Swing 타이머)도 멈춘다.
 *
 * <p>EDT 에서만 쓴다.
 */
public final class Spin {
    /** 테마 파일의 한 바퀴 시간 키(ms). */
    public static final String TURN_KEY = "Tanager.motion.spin";

    /** 도는 것을 그리는 쪽. */
    public interface Face {
        /** 각도(0..1 바퀴). 멈추면 0. */
        void turn(double fraction);

        /** 애니메이션이 꺼져 있을 때 도는 대신 켜고 끈다. */
        void highlight(boolean on);
    }

    private final Supplier<Motion> motion;
    private final Supplier<Duration> turn;
    private final Ticker ticker;
    private final LongSupplier nanoTime;
    private final Face face;
    private boolean active;
    private boolean still;
    private long startedAt;
    private long turnNanos;
    // 멈출 시각(시작부터 ns). 일이 끝나기 전에는 없다(-1)
    private long stopAt = -1;

    /** 한 바퀴 시간은 설치된 테마({@value #TURN_KEY})에서, 박자는 Swing 타이머 · 시스템 시계로. */
    public Spin(Supplier<Motion> motion, Face face) {
        this(
                motion,
                () -> Duration.ofMillis(Math.max(0, UIManager.getInt(TURN_KEY))),
                new SwingTicker(),
                System::nanoTime,
                face);
    }

    Spin(Supplier<Motion> motion, Supplier<Duration> turn, Ticker ticker, LongSupplier nanoTime, Face face) {
        this.motion = Objects.requireNonNull(motion, "motion");
        this.turn = Objects.requireNonNull(turn, "turn");
        this.ticker = Objects.requireNonNull(ticker, "ticker");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
        this.face = Objects.requireNonNull(face, "face");
    }

    /** 돌기 시작한다. 이미 도는 중이면 아무 일도 하지 않고 false(두 번 눌러도 한 번). */
    public boolean start() {
        if (active) {
            return false;
        }
        active = true;
        still = motion.get().instant();
        turnNanos = turn.get().toNanos();
        startedAt = nanoTime.getAsLong();
        stopAt = -1;
        if (still) {
            face.highlight(true);
        }
        ticker.start(this::tick);
        return true;
    }

    /** 일이 끝났다 — 지금 바퀴(적어도 첫 바퀴)를 마저 돌고 멈춘다. 돌지 않으면 아무 일도 없다. */
    public void finish() {
        if (!active || stopAt >= 0) {
            return;
        }
        long elapsed = nanoTime.getAsLong() - startedAt;
        long turns = turnNanos <= 0 ? 0 : Math.max(1, Math.ceilDiv(elapsed, turnNanos));
        stopAt = turns * turnNanos;
        if (elapsed >= stopAt) {
            stop();
        }
    }

    /** 도는(애니메이션을 껐으면 강조한) 중인가. */
    public boolean active() {
        return active;
    }

    private void tick() {
        if (!active) {
            return;
        }
        long elapsed = nanoTime.getAsLong() - startedAt;
        if (stopAt >= 0 && elapsed >= stopAt) {
            stop();
            return;
        }
        if (!still && turnNanos > 0) {
            face.turn((elapsed % turnNanos) / (double) turnNanos);
        }
    }

    private void stop() {
        active = false;
        ticker.stop();
        face.turn(0);
        if (still) {
            face.highlight(false);
        }
    }
}
