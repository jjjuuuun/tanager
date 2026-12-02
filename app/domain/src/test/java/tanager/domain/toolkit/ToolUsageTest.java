package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ShellEnvironment;

/** AI 도구 사용률 값(FR-TK-11, #326). */
class ToolUsageTest {
    private static final Instant NOW = Instant.parse("2026-12-02T00:00:00Z");
    private static final ProviderId CLAUDE = new ProviderId("claude-code");

    private static UsageLimit limit(UsageLimit.Window window, double ratio, long resetInSeconds) {
        return new UsageLimit(window, ratio, Optional.of(NOW.plusSeconds(resetInSeconds)));
    }

    private static ToolUsage usage(UsageLimit... limits) {
        return new ToolUsage(CLAUDE, new ShellEnvironment.Windows(), NOW, List.of(limits));
    }

    @Test
    @DisplayName("두 한도 중 높은 비율을 고르고, 초기화 시각이 지난 한도는 지금 값이 아니라 뺀다")
    void highestSkipsPassedLimits() {
        // given
        UsageLimit fiveHour = limit(UsageLimit.Window.FIVE_HOUR, 0.9, 60);
        UsageLimit weekly = limit(UsageLimit.Window.SEVEN_DAY, 0.4, 3600);

        // when · then
        assertThat(usage(fiveHour, weekly).highest(NOW)).hasValue(0.9);
        assertThat(usage(fiveHour, weekly).highest(NOW.plusSeconds(60))).hasValue(0.4);
        assertThat(usage(fiveHour, weekly).highest(NOW.plusSeconds(3600))).isEmpty();
    }

    @Test
    @DisplayName("초기화 시각을 모르는 한도는 지난 것으로 보지 않는다")
    void unknownResetNeverPasses() {
        assertThat(new UsageLimit(UsageLimit.Window.FIVE_HOUR, 0.5, Optional.empty()).passed(Instant.MAX))
                .isFalse();
    }

    @Test
    @DisplayName("비율은 0~1, 한도는 하나 이상이고 기간이 겹치지 않는다")
    void rejectsBadValues() {
        assertThatThrownBy(() -> limit(UsageLimit.Window.FIVE_HOUR, 1.01, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> limit(UsageLimit.Window.FIVE_HOUR, Double.NaN, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> usage()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        usage(limit(UsageLimit.Window.FIVE_HOUR, 0.1, 0), limit(UsageLimit.Window.FIVE_HOUR, 0.2, 0)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
