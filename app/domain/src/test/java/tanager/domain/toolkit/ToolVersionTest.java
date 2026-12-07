package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** AI 도구의 버전 읽기 · 비교(#392). */
class ToolVersionTest {

    @Test
    @DisplayName("claude --version 출력 꼴(버전 + 괄호 안 이름 + 줄바꿈)을 읽는다")
    void parse_claudeOutput_readsVersion() {
        // given
        String output = "2.1.336 (Claude Code)\n";

        // when
        Optional<ToolVersion> version = ToolVersion.parse(output);

        // then
        assertThat(version).contains(new ToolVersion(2, 1, 336));
    }

    @Test
    @DisplayName("이름 없는 버전 · 앞뒤 공백 · CRLF 도 읽는다")
    void parse_bareVersionWithWhitespace_readsVersion() {
        assertThat(ToolVersion.parse("2.1.275")).contains(new ToolVersion(2, 1, 275));
        assertThat(ToolVersion.parse("  \r\n2.0.0 (Claude Code)\r\n")).contains(new ToolVersion(2, 0, 0));
    }

    @Test
    @DisplayName("첫 줄만 본다 — 뒤에 붙은 안내 줄은 무시한다")
    void parse_extraLines_usesFirstLine() {
        assertThat(ToolVersion.parse("2.1.336 (Claude Code)\nUpdate available: 2.1.337\n"))
                .contains(new ToolVersion(2, 1, 336));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "   \n  ",
                "abc",
                "2.1",
                "2.1.x",
                "v2.1.3",
                "2.1.3.4",
                "-1.2.3",
                "2.1.3 (Claude Code) extra",
                "2.1.3 Claude Code",
                "2.1.3 ()",
                "2.1.3 (Claude (Code))",
                "99999999999.1.1",
                "2.1.3-beta",
                "command not found: claude"
            })
    @DisplayName("버전 꼴이 아니면 모름(empty)")
    void parse_oddText_isUnknown(String output) {
        assertThat(ToolVersion.parse(output)).isEmpty();
    }

    @Test
    @DisplayName("너무 긴 출력은 읽지 않는다")
    void parse_hugeLine_isUnknown() {
        assertThat(ToolVersion.parse("2.1.3 (" + "a".repeat(200) + ")")).isEmpty();
    }

    @Test
    @DisplayName("부분마다 수로 비교한다(2.10.0 > 2.9.9)")
    void compareTo_numericByPart() {
        assertThat(new ToolVersion(2, 1, 275)).isLessThan(new ToolVersion(2, 1, 336));
        assertThat(new ToolVersion(2, 10, 0)).isGreaterThan(new ToolVersion(2, 9, 9));
        assertThat(new ToolVersion(3, 0, 0)).isGreaterThan(new ToolVersion(2, 99, 99));
        assertThat(new ToolVersion(2, 1, 275)).isEqualByComparingTo(new ToolVersion(2, 1, 275));
        assertThat(new ToolVersion(2, 1, 274).isBefore(new ToolVersion(2, 1, 275)))
                .isTrue();
        assertThat(new ToolVersion(2, 1, 275).isBefore(new ToolVersion(2, 1, 275)))
                .isFalse();
    }

    @Test
    @DisplayName("문자열은 점으로 이은 세 수")
    void toString_dotted() {
        assertThat(new ToolVersion(2, 1, 275)).hasToString("2.1.275");
    }

    @Test
    @DisplayName("음수 부분은 만들 수 없다")
    void negativePart_rejected() {
        assertThatThrownBy(() -> new ToolVersion(2, -1, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
