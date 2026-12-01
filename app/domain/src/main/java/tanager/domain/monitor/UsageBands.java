package tanager.domain.monitor;

/**
 * 사용률 4단계의 경계(순수, FR-MON-03, #295). 보통 · 높음은 고정 {@value #MODERATE} · {@value #HIGH}, 위험은 설정 임계값이다. 임계값이
 * 그보다 낮으면 그 경계를 임계값까지 끌어내린다 — 빈 단계가 생길 뿐 단계가 뒤집히지 않는다.
 *
 * <p>불변식: 0 &lt; moderate ≤ high ≤ critical ≤ 1.
 *
 * @param moderate 보통이 시작하는 비율
 * @param high 높음이 시작하는 비율
 * @param critical 위험이 시작하는 비율(임계값)
 */
public record UsageBands(double moderate, double high, double critical) {
    /** 보통 경계의 기본값. */
    public static final double MODERATE = 0.50;
    /** 높음 경계의 기본값. */
    public static final double HIGH = 0.75;

    public UsageBands {
        if (!(moderate > 0 && moderate <= high && high <= critical && critical <= 1)) {
            throw new IllegalArgumentException(
                    "경계는 0 < 보통 ≤ 높음 ≤ 위험 ≤ 1 이어야 한다: " + moderate + ", " + high + ", " + critical);
        }
    }

    /** 위험 경계가 {@code threshold}(0 초과 1 이하)인 경계. */
    public static UsageBands of(double threshold) {
        double high = Math.min(HIGH, threshold);
        return new UsageBands(Math.min(MODERATE, high), high, threshold);
    }

    /** {@code ratio} 가 든 단계. 경계값은 위 단계다. */
    public UsageLevel level(double ratio) {
        if (ratio >= critical) {
            return UsageLevel.CRITICAL;
        }
        if (ratio >= high) {
            return UsageLevel.HIGH;
        }
        return ratio >= moderate ? UsageLevel.MODERATE : UsageLevel.LOW;
    }

    /** {@code level} 이 시작하는 비율. 낮음은 0. */
    public double start(UsageLevel level) {
        return switch (level) {
            case LOW -> 0;
            case MODERATE -> moderate;
            case HIGH -> high;
            case CRITICAL -> critical;
        };
    }
}
