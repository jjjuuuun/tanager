package tanager.ui.motion;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 준비 중 표시의 판정(#387). 읽기를 시작한 뒤 {@link #SLOW_AFTER} 가 지나면 '아직 읽는 중'이고, 애니메이션을 끄면(전환 시간 0 포함) 돌지 않고
 * 글자만 보인다. 순수 — 시각은 부르는 쪽이 준다. 글자 · 색은 그리는 쪽이 단계에 맞춰 고른다.
 */
public final class Loading {
    /** 이보다 빨리 끝나면 읽는 중 글자를 보이지 않는다 — 깜빡임 방지(도구함의 진행 표시와 같은 150ms, NFR-07). */
    public static final Duration SHOW_AFTER = Duration.ofMillis(150);

    /** 이만큼 지나면 '아직 읽는 중'으로 바꾼다. */
    public static final Duration SLOW_AFTER = Duration.ofSeconds(10);

    /** 읽는 중의 단계. */
    public enum Stage {
        /** 읽는 중. */
        READING,
        /** {@link #SLOW_AFTER} 넘게 읽는 중. */
        SLOW
    }

    /**
     * 보일 모양.
     *
     * @param stage 단계
     * @param spins 도는 표시를 그리는가. false 면 글자만
     */
    public record Look(Stage stage, boolean spins) {
        public Look {
            Objects.requireNonNull(stage, "stage");
        }
    }

    private Loading() {}

    /** {@code since} 에 시작한 읽기의 {@code now} 단계. */
    public static Stage stage(Instant since, Instant now) {
        return untilSlow(since, now).isZero() ? Stage.SLOW : Stage.READING;
    }

    /** {@code stage} 를 {@code motion} 에서 보일 모양. */
    public static Look look(Stage stage, Motion motion) {
        return new Look(stage, !motion.instant());
    }

    /** '아직 읽는 중'으로 바뀔 때까지 남은 시간. 이미 바뀌었으면 0. */
    public static Duration untilSlow(Instant since, Instant now) {
        Duration left = Duration.between(now, since.plus(SLOW_AFTER));
        return left.isNegative() ? Duration.ZERO : left;
    }
}
