package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.ToolkitKind;

/** 종류 섹션 5개(#217, ADR-0006 개정 #203). */
class ToolkitSectionTest {

    @Test
    @DisplayName("섹션은 스킬 · 에이전트 · 메모리 · MCP · 훅·권한 순이고 모든 종류가 꼭 한 섹션에 든다")
    void everyKindHasOneSection() {
        // then
        assertThat(ToolkitSection.values())
                .containsExactly(
                        ToolkitSection.SKILL,
                        ToolkitSection.AGENT,
                        ToolkitSection.MEMORY,
                        ToolkitSection.MCP,
                        ToolkitSection.HOOK);
        assertThat(ToolkitSection.of(ToolkitKind.SKILL)).isEqualTo(ToolkitSection.SKILL);
        assertThat(ToolkitSection.of(ToolkitKind.COMMAND)).isEqualTo(ToolkitSection.SKILL);
        assertThat(ToolkitSection.of(ToolkitKind.SUBAGENT)).isEqualTo(ToolkitSection.AGENT);
        assertThat(ToolkitSection.of(ToolkitKind.MEMORY)).isEqualTo(ToolkitSection.MEMORY);
        assertThat(ToolkitSection.of(ToolkitKind.RULE)).isEqualTo(ToolkitSection.MEMORY);
        assertThat(ToolkitSection.of(ToolkitKind.AUTO_MEMORY)).isEqualTo(ToolkitSection.MEMORY);
        assertThat(ToolkitSection.of(ToolkitKind.MCP_SERVER)).isEqualTo(ToolkitSection.MCP);
        assertThat(ToolkitSection.of(ToolkitKind.HOOK)).isEqualTo(ToolkitSection.HOOK);
        assertThat(ToolkitSection.of(ToolkitKind.PERMISSION)).isEqualTo(ToolkitSection.HOOK);
    }
}
