package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static tanager.domain.toolkit.ToolkitFixtures.SOURCE;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 도구함 경고의 불변식(#379). */
class ToolkitWarningTest {

    @Test
    @DisplayName("일부만 읽음 경고는 보인 수가 0 이상이고 전체 수보다 작아야 한다")
    void truncatedCounts() {
        // when
        ToolkitWarning.Truncated truncated = new ToolkitWarning.Truncated(SOURCE, 200, 230);

        // then
        assertThat(truncated.shown()).isEqualTo(200);
        assertThat(truncated.total()).isEqualTo(230);
        assertThatIllegalArgumentException().isThrownBy(() -> new ToolkitWarning.Truncated(SOURCE, -1, 3));
        assertThatIllegalArgumentException().isThrownBy(() -> new ToolkitWarning.Truncated(SOURCE, 3, 3));
    }
}
