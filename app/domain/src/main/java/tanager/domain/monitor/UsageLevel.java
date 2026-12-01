package tanager.domain.monitor;

/** 상태줄 항목의 사용률 단계(FR-MON-03, #295). 선언 순서가 곧 심한 정도다. 경계는 {@link UsageBands}. */
public enum UsageLevel {
    /** 보통 경계(50%) 아래. */
    LOW,
    /** 보통 경계 이상, 높음 경계(75%) 아래. */
    MODERATE,
    /** 높음 경계 이상, 임계값 아래. CPU 는 임계값을 넘었어도 지속 시간을 채우기 전이면 여기다. */
    HIGH,
    /** 설정 임계값 이상 — 경고. */
    CRITICAL;

    /** {@code ratio}(0~1)의 단계. 위험 경계는 {@code threshold} 다. */
    public static UsageLevel of(double ratio, double threshold) {
        return UsageBands.of(threshold).level(ratio);
    }

    /** 이 단계와 {@code cap} 중 낮은 쪽. */
    public UsageLevel atMost(UsageLevel cap) {
        return compareTo(cap) <= 0 ? this : cap;
    }
}
