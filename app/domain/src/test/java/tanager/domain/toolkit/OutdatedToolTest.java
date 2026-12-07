package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ShellEnvironment;

/** 최소 버전보다 낮은 AI 도구 판정(#392). */
class OutdatedToolTest {
    private static final ProviderId CLAUDE = new ProviderId("claude-code");
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ToolVersion MINIMUM = new ToolVersion(2, 1, 275);

    @Test
    @DisplayName("깔린 버전이 최소보다 낮으면 필요한 버전과 지금 버전을 담는다")
    void check_lower_isOutdated() {
        // when
        Optional<OutdatedTool> outdated =
                OutdatedTool.check(CLAUDE, WIN, MINIMUM, Optional.of(new ToolVersion(2, 1, 200)));

        // then
        assertThat(outdated).contains(new OutdatedTool(CLAUDE, WIN, MINIMUM, new ToolVersion(2, 1, 200)));
    }

    @Test
    @DisplayName("최소와 같거나 높으면 아무것도 없다")
    void check_sameOrHigher_isFine() {
        assertThat(OutdatedTool.check(CLAUDE, WIN, MINIMUM, Optional.of(MINIMUM)))
                .isEmpty();
        assertThat(OutdatedTool.check(CLAUDE, WIN, MINIMUM, Optional.of(new ToolVersion(2, 1, 337))))
                .isEmpty();
    }

    @Test
    @DisplayName("버전을 모르면 아무것도 없다")
    void check_unknown_isNothing() {
        assertThat(OutdatedTool.check(CLAUDE, WIN, MINIMUM, Optional.empty())).isEmpty();
    }

    @Test
    @DisplayName("지금 버전이 최소보다 낮지 않으면 만들 수 없다")
    void constructor_notLower_rejected() {
        assertThatThrownBy(() -> new OutdatedTool(CLAUDE, WIN, MINIMUM, MINIMUM))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
