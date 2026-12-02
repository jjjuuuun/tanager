package tanager.domain.toolkit;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import tanager.domain.history.ShellEnvironment;

/**
 * 한 환경에서 읽은 AI 도구의 사용률(FR-TK-11, #326). 저장하지 않는다. 불변식: 한도가 하나 이상이고 기간이 겹치지 않는다.
 *
 * @param env 값을 읽은 환경
 * @param at 도구가 이 값을 남긴 시각("N분 전 기준")
 * @param limits 한도들
 */
public record ToolUsage(ProviderId provider, ShellEnvironment env, Instant at, List<UsageLimit> limits) {
    public ToolUsage {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(env, "env");
        Objects.requireNonNull(at, "at");
        limits = List.copyOf(limits);
        if (limits.isEmpty()) {
            throw new IllegalArgumentException("사용 한도가 하나도 없다");
        }
        Set<UsageLimit.Window> seen = EnumSet.noneOf(UsageLimit.Window.class);
        for (UsageLimit limit : limits) {
            if (!seen.add(limit.window())) {
                throw new IllegalArgumentException("같은 기간의 한도가 두 번 있다: " + limit.window());
            }
        }
    }

    /** 초기화 시각이 지나지 않은 한도 중 가장 높은 비율. 모두 지났으면 empty. */
    public OptionalDouble highest(Instant now) {
        return limits.stream()
                .filter(limit -> !limit.passed(now))
                .mapToDouble(UsageLimit::ratio)
                .max();
    }
}
