package tanager.application.port.in;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import tanager.domain.monitor.UsageLevel;
import tanager.domain.toolkit.ToolUsage;

/**
 * 사용률 아이콘이 보일 것(FR-TK-11, #326).
 *
 * @param shown 보일 사용률 — 환경이 여럿이면 가장 최근에 남긴 값. 아직 하나도 못 읽었으면 empty
 */
public record UsageReport(Optional<ToolUsage> shown) {
    /** 위험 단계의 경계. 상태줄의 CPU · 디스크 기본 경계와 같다. */
    public static final double CRITICAL = 0.90;

    public UsageReport {
        Objects.requireNonNull(shown, "shown");
    }

    /** 아무것도 읽지 못했다. */
    public static UsageReport none() {
        return new UsageReport(Optional.empty());
    }

    /** 상태줄과 같은 4단계(FR-MON-03). 두 한도 중 높은 쪽이고, 값이 없거나 모두 초기화 시각이 지났으면 empty(회색). */
    public Optional<UsageLevel> level(Instant now) {
        OptionalDouble highest = shown.map(usage -> usage.highest(now)).orElse(OptionalDouble.empty());
        return highest.isPresent() ? Optional.of(level(highest.getAsDouble())) : Optional.empty();
    }

    /** 비율 하나의 단계. */
    public static UsageLevel level(double ratio) {
        return UsageLevel.of(ratio, CRITICAL);
    }
}
