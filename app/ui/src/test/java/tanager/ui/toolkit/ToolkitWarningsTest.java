package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitWarning;
import tanager.domain.toolkit.ToolkitWarning.Malformed.Problem;

class ToolkitWarningsTest {

    private static final SourceRef SKILL = new SourceRef(Items.path("/home/me/work/.claude/skills/x/SKILL.md"));

    @Test
    @DisplayName("형식 오류는 파일 · 줄과 함께 무엇이 틀렸는지 한 줄로 알린다(#325)")
    void malformedTellsWhatIsWrong() {
        // when
        String text = ToolkitWarnings.text(
                new ToolkitWarning.Malformed(SKILL, OptionalInt.of(1), Problem.FRONTMATTER_NOT_CLOSED));

        // then
        assertThat(text).contains("닫는 ---").contains("1번째 줄").contains("SKILL.md");
    }

    @Test
    @DisplayName("문제마다 문장이 다르고, 줄을 모르면 줄 없이 쓴다")
    void everyProblemHasItsOwnText() {
        // given
        Set<String> texts = new HashSet<>();

        // when
        for (Problem problem : Problem.values()) {
            String text = ToolkitWarnings.text(new ToolkitWarning.Malformed(SKILL, OptionalInt.empty(), problem));
            assertThat(text).contains("SKILL.md").doesNotContain("번째 줄");
            texts.add(text);
        }

        // then
        assertThat(texts).hasSameSizeAs(Problem.values());
    }
}
