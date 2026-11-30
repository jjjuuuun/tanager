package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.ToolkitKind;

/** 종류 섹션 5개와 state.json 의 {@code toolkit.collapsed} id(#217, ADR-0006 개정 #203). */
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
        assertThat(ToolkitSection.of(ToolkitKind.MCP_SERVER)).isEqualTo(ToolkitSection.MCP);
        assertThat(ToolkitSection.of(ToolkitKind.HOOK)).isEqualTo(ToolkitSection.HOOK);
        assertThat(ToolkitSection.of(ToolkitKind.PERMISSION)).isEqualTo(ToolkitSection.HOOK);
    }

    @Test
    @DisplayName("저장 id 는 SKILL · AGENT · MEMORY · MCP · HOOK 이다 — 바꾸면 사용자의 state.json 이 깨진다")
    void stableIds() {
        // then
        assertThat(ToolkitSection.ids(EnumSet.allOf(ToolkitSection.class)))
                .containsExactly("SKILL", "AGENT", "MEMORY", "MCP", "HOOK");
    }

    @Test
    @DisplayName("저장된 id 를 읽을 때 모르는 id(대소문자 다름 포함)는 무시한다")
    void unknownIdsIgnored() {
        // when
        Set<ToolkitSection> read = ToolkitSection.fromIds(List.of("MEMORY", "memory", "TAB", "MCP"));

        // then
        assertThat(read).containsExactlyInAnyOrder(ToolkitSection.MEMORY, ToolkitSection.MCP);
    }

    @Test
    @DisplayName("쓸 때는 섹션 순서로 쓴다(접은 순서와 상관없이)")
    void idsInSectionOrder() {
        // when
        List<String> ids = ToolkitSection.ids(Set.of(ToolkitSection.HOOK, ToolkitSection.SKILL));

        // then
        assertThat(ids).containsExactly("SKILL", "HOOK");
    }
}
