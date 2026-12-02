package tanager.domain.toolkit;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * AI 도구 요금제의 사용 한도 하나(FR-TK-11, #326). 불변식: 0 ≤ ratio ≤ 1.
 *
 * @param window 한도가 걸리는 기간
 * @param ratio 쓴 비율
 * @param resetsAt 다시 0 이 되는 시각. 모르면 empty
 */
public record UsageLimit(Window window, double ratio, Optional<Instant> resetsAt) {

    /** 한도 기간. */
    public enum Window {
        FIVE_HOUR,
        SEVEN_DAY
    }

    public UsageLimit {
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(resetsAt, "resetsAt");
        if (!(ratio >= 0 && ratio <= 1)) {
            throw new IllegalArgumentException("사용 비율은 0 이상 1 이하여야 한다: " + ratio);
        }
    }

    /** 초기화 시각이 지났는가 — 지난 기간의 값이라 지금 사용률이 아니다. */
    public boolean passed(Instant now) {
        return resetsAt.isPresent() && !resetsAt.get().isAfter(now);
    }
}
