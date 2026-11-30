package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.ui.toolkit.Items.CLAUDE;
import static tanager.ui.toolkit.Items.CODEX;
import static tanager.ui.toolkit.Items.item;
import static tanager.ui.toolkit.Items.view;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;
import tanager.ui.toolkit.ToolkitRows.Row;

/** 도구함 목록 모델(#217, ADR-0006 개정 #203 — 도구함 C). Swing 없이 줄 순서 · 배지 · 접기 · 거르기를 본다. */
class ToolkitRowsTest {
    private static final Function<ToolkitItem, Optional<ToolkitItem>> NO_WINNER = _ -> Optional.empty();

    private static ToolkitRows.State state() {
        return ToolkitRows.State.initial(Set.of());
    }

    private static List<String> names(List<Row> rows) {
        return rows.stream()
                .map(row -> switch (row) {
                    case Row.Header header -> "# " + header.section() + " " + header.count();
                    case Row.Item line -> line.item().name();
                    case Row.NoMatch _ -> "(no match)";
                })
                .toList();
    }

    @Test
    @DisplayName("스킬 PROJECT 2 · USER 1 과 MCP 1 이면 스킬 섹션(3) 다음 MCP 섹션(1), 섹션 안은 이름순이고 빈 섹션은 없다")
    void groupsInMockupOrder() {
        // given
        ToolkitView view = view(
                item(ToolkitKind.MCP_SERVER, "github", ToolkitScope.USER),
                item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT),
                item(ToolkitKind.SKILL, "Commit", ToolkitScope.USER),
                item(ToolkitKind.SKILL, "adr", ToolkitScope.PROJECT));

        // when
        List<Row> rows = ToolkitRows.of(view, state(), NO_WINNER);

        // then
        assertThat(names(rows)).containsExactly("# SKILL 3", "adr", "Commit", "tdd", "# MCP 1", "github");
    }

    @Test
    @DisplayName("범위 배지: 이 프로젝트는 없음, USER 공통 · LOCAL 로컬 · PARENT 상위 · MANAGED 조직, 가려지면 가려짐")
    void scopeBadges() {
        // then
        assertThat(Badge.of(item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT))).isEqualTo(Badge.NONE);
        assertThat(Badge.of(item(ToolkitKind.SKILL, "a", ToolkitScope.USER))).isEqualTo(Badge.USER);
        assertThat(Badge.of(item(ToolkitKind.SKILL, "a", ToolkitScope.LOCAL))).isEqualTo(Badge.LOCAL);
        assertThat(Badge.of(item(ToolkitKind.MEMORY, "a", ToolkitScope.PARENT))).isEqualTo(Badge.PARENT);
        assertThat(Badge.of(item(ToolkitKind.MCP_SERVER, "a", ToolkitScope.MANAGED)))
                .isEqualTo(Badge.MANAGED);
        assertThat(Badge.of(item(ToolkitKind.SKILL, "a", ToolkitScope.USER).withShadowed(true)))
                .isEqualTo(Badge.SHADOWED);
        assertThat(Badge.NONE.label()).isEmpty();
        assertThat(Badge.USER.label()).contains("공통");
        assertThat(Badge.LOCAL.label()).contains("로컬");
        assertThat(Badge.PARENT.label()).contains("상위");
        assertThat(Badge.MANAGED.label()).contains("조직");
        assertThat(Badge.SHADOWED.label()).contains("가려짐");
    }

    @Test
    @DisplayName("가려진 항목은 이름순과 상관없이 가린 항목 바로 아래에 붙는다")
    void shadowedSitsRightBelowWinner() {
        // given
        ToolkitItem winner = item(ToolkitKind.SKILL, "my-tool", ToolkitScope.USER);
        ToolkitItem shadowed =
                item(ToolkitKind.COMMAND, "My Tool", ToolkitScope.PROJECT).withShadowed(true);
        ToolkitItem other = item(ToolkitKind.SKILL, "my-other", ToolkitScope.PROJECT);
        ToolkitView view = view(shadowed, other, winner);
        Function<ToolkitItem, Optional<ToolkitItem>> winners =
                candidate -> candidate.equals(shadowed) ? Optional.of(winner) : Optional.empty();

        // when
        List<Row> rows = ToolkitRows.of(view, state(), winners);

        // then
        assertThat(names(rows)).containsExactly("# SKILL 3", "my-other", "my-tool", "My Tool");
        assertThat(((Row.Item) rows.get(3)).badge()).isEqualTo(Badge.SHADOWED);
        assertThat(((Row.Item) rows.get(2)).badge()).isEqualTo(Badge.USER);
    }

    @Test
    @DisplayName("가린 항목을 모르는 가려진 항목은 이름순 자리에 남는다")
    void shadowedWithoutWinnerStaysInPlace() {
        // given
        ToolkitItem shadowed =
                item(ToolkitKind.MCP_SERVER, "a", ToolkitScope.USER).withShadowed(true);
        ToolkitView view = view(item(ToolkitKind.MCP_SERVER, "b", ToolkitScope.PROJECT), shadowed);

        // when
        List<Row> rows = ToolkitRows.of(view, state(), NO_WINNER);

        // then
        assertThat(names(rows)).containsExactly("# MCP 2", "a", "b");
    }

    @Test
    @DisplayName("접은 섹션은 머리(항목 수)만 남는다")
    void collapsedSectionShowsHeaderOnly() {
        // given
        ToolkitView view = view(
                item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT),
                item(ToolkitKind.MEMORY, "CLAUDE.md", ToolkitScope.PROJECT),
                item(ToolkitKind.RULE, "java-style", ToolkitScope.PROJECT));

        // when
        List<Row> rows = ToolkitRows.of(view, ToolkitRows.State.initial(Set.of(ToolkitSection.MEMORY)), NO_WINNER);

        // then
        assertThat(names(rows)).containsExactly("# SKILL 1", "a", "# MEMORY 2");
        assertThat(((Row.Header) rows.get(2)).collapsed()).isTrue();
        assertThat(((Row.Header) rows.get(0)).collapsed()).isFalse();
    }

    @Test
    @DisplayName("거르기는 이름 · 설명을 대소문자 없이 보고, 거르는 동안은 접은 섹션도 편다")
    void filterByNameAndDescription() {
        // given
        ToolkitView view = view(
                item(CLAUDE, ToolkitKind.SKILL, "deploy", ToolkitScope.PROJECT, Optional.empty()),
                item(CLAUDE, ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT, Optional.of("Red Green Deploy")),
                item(CLAUDE, ToolkitKind.SUBAGENT, "reviewer", ToolkitScope.PROJECT, Optional.empty()),
                item(CLAUDE, ToolkitKind.MEMORY, "DEPLOY.md", ToolkitScope.PROJECT, Optional.empty()));
        ToolkitRows.State filtered =
                ToolkitRows.State.initial(Set.of(ToolkitSection.MEMORY)).withFilter("  depl ");

        // when
        List<Row> rows = ToolkitRows.of(view, filtered, NO_WINNER);

        // then
        assertThat(names(rows)).containsExactly("# SKILL 2", "deploy", "tdd", "# MEMORY 1", "DEPLOY.md");
        assertThat(((Row.Header) rows.get(3)).collapsed()).isFalse();
    }

    @Test
    @DisplayName("거르기에 맞는 것이 없으면 '맞는 항목 없음' 한 줄이다")
    void filterWithoutMatch() {
        // given
        ToolkitView view = view(item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT));

        // when
        List<Row> rows = ToolkitRows.of(view, state().withFilter("zzz"), NO_WINNER);

        // then
        assertThat(rows).containsExactly(new Row.NoMatch());
    }

    @Test
    @DisplayName("펼친 항목은 한 번에 하나 — 그 줄만 expanded 다")
    void oneExpandedAtATime() {
        // given
        ToolkitItem a = item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT);
        ToolkitItem b = item(ToolkitKind.SKILL, "b", ToolkitScope.PROJECT);
        ToolkitRows.State opened = state().toggleExpanded(a).toggleExpanded(b);

        // when
        List<Row> rows = ToolkitRows.of(view(a, b), opened, NO_WINNER);

        // then
        assertThat(((Row.Item) rows.get(1)).expanded()).isFalse();
        assertThat(((Row.Item) rows.get(2)).expanded()).isTrue();
        assertThat(opened.toggleExpanded(b).expanded()).isEmpty();
    }

    @Test
    @DisplayName("섹션 접기는 켜고 끄는 토글이다")
    void toggleCollapsed() {
        // when
        ToolkitRows.State folded = state().toggleCollapsed(ToolkitSection.MCP);

        // then
        assertThat(folded.collapsed()).containsExactly(ToolkitSection.MCP);
        assertThat(folded.toggleCollapsed(ToolkitSection.MCP).collapsed()).isEmpty();
    }

    @Test
    @DisplayName("공급자가 둘이면 칩 둘(이름 · 개수), 하나면 칩 줄이 없다")
    void providerChips() {
        // given
        ToolkitView two = view(
                item(CLAUDE, ToolkitKind.SKILL, "a", ToolkitScope.PROJECT, Optional.empty()),
                item(CLAUDE, ToolkitKind.SKILL, "b", ToolkitScope.PROJECT, Optional.empty()),
                item(CODEX, ToolkitKind.SKILL, "c", ToolkitScope.PROJECT, Optional.empty()));
        ToolkitView one = view(item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT));

        // when
        List<ToolkitRows.Chip> chips = ToolkitRows.chips(two);

        // then
        assertThat(chips).containsExactly(new ToolkitRows.Chip(CLAUDE, 2), new ToolkitRows.Chip(CODEX, 1));
        assertThat(ToolkitRows.chips(one)).isEmpty();
    }

    @Test
    @DisplayName("칩을 고르면 그 공급자 항목만, 같은 칩을 다시 누르면 모두")
    void chipFiltersProvider() {
        // given
        ToolkitView two = view(
                item(CLAUDE, ToolkitKind.SKILL, "a", ToolkitScope.PROJECT, Optional.empty()),
                item(CODEX, ToolkitKind.SKILL, "c", ToolkitScope.PROJECT, Optional.empty()));
        ToolkitRows.State codex = state().toggleProvider(CODEX);

        // when
        List<Row> rows = ToolkitRows.of(two, codex, NO_WINNER);

        // then
        assertThat(names(rows)).containsExactly("# SKILL 1", "c");
        assertThat(ToolkitRows.visible(two, codex).items())
                .extracting(ToolkitItem::name)
                .containsExactly("c");
        assertThat(codex.toggleProvider(CODEX).provider()).isEmpty();
    }
}
