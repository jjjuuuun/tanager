package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 접은 그룹 · 섹션과 state.json 의 {@code window.toolkit.collapsed} id(#217 · #324). */
class ToolkitFoldTest {
    private static final ToolkitFold LOCAL = ToolkitFold.of(ToolkitGroup.LOCAL);
    private static final ToolkitFold LOCAL_HOOK = ToolkitFold.of(ToolkitGroup.LOCAL, ToolkitSection.HOOK);
    private static final ToolkitFold LOCAL_MEMORY = ToolkitFold.of(ToolkitGroup.LOCAL, ToolkitSection.MEMORY);
    private static final ToolkitFold GLOBAL_MEMORY = ToolkitFold.of(ToolkitGroup.GLOBAL, ToolkitSection.MEMORY);
    private static final ToolkitFold GLOBAL_SKILL = ToolkitFold.of(ToolkitGroup.GLOBAL, ToolkitSection.SKILL);

    @Test
    @DisplayName("저장 id 는 그룹 LOCAL · GLOBAL, 섹션 GROUP/SECTION 이고 화면 순서로 쓴다 — 바꾸면 사용자의 접기가 풀린다")
    void stableIdsInScreenOrder() {
        // when
        List<String> ids = ToolkitFold.ids(Set.of(GLOBAL_SKILL, LOCAL_HOOK, LOCAL, LOCAL_MEMORY));

        // then
        assertThat(ids).containsExactly("LOCAL", "LOCAL/MEMORY", "LOCAL/HOOK", "GLOBAL/SKILL");
    }

    @Test
    @DisplayName("쓴 id 를 읽으면 같은 접기다")
    void roundTrip() {
        // given
        Set<ToolkitFold> folds = Set.of(LOCAL, LOCAL_HOOK, GLOBAL_SKILL);

        // when / then
        assertThat(ToolkitFold.fromIds(ToolkitFold.ids(folds))).isEqualTo(folds);
    }

    @Test
    @DisplayName("v1.1.0 까지의 섹션 id(MEMORY)는 두 그룹의 그 섹션을 접은 것으로 읽는다")
    void oldSectionIdFoldsBothGroups() {
        // when / then
        assertThat(ToolkitFold.fromIds(List.of("MEMORY"))).containsExactlyInAnyOrder(LOCAL_MEMORY, GLOBAL_MEMORY);
    }

    @Test
    @DisplayName("모르는 id(대소문자 다름 포함)는 무시한다")
    void unknownIdsIgnored() {
        // when / then
        assertThat(ToolkitFold.fromIds(List.of("local", "TAB", "LOCAL/TAB", "TAB/MEMORY", "LOCAL/", "GLOBAL/SKILL")))
                .containsExactly(GLOBAL_SKILL);
    }
}
