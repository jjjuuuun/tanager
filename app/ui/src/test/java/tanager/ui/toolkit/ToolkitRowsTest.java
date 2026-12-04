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
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.AttributeValue;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;
import tanager.ui.toolkit.ToolkitRows.Row;

/** 도구함 목록 모델(#217, ADR-0006 개정 #203 — 도구함 C). Swing 없이 줄 순서 · 배지 · 접기 · 거르기를 본다. */
class ToolkitRowsTest {
    private static final Function<ToolkitItem, Optional<ToolkitItem>> NO_WINNER = _ -> Optional.empty();

    private static final ToolkitFold LOCAL_MEMORY = ToolkitFold.of(ToolkitGroup.LOCAL, ToolkitSection.MEMORY);

    private static ToolkitRows.State state() {
        return ToolkitRows.State.initial(Set.of());
    }

    private static List<String> names(List<Row> rows) {
        return rows.stream()
                .map(row -> switch (row) {
                    case Row.Group group -> "[" + group.group() + "] " + group.count();
                    case Row.Header header -> "# " + header.section() + " " + header.count();
                    case Row.Item line -> line.item().name();
                    case Row.NoMatch _ -> "(no match)";
                })
                .toList();
    }

    @Test
    @DisplayName("Local 그룹 다음 Global 그룹, 그 안에 종류 섹션 순서이고 섹션 안은 이름순, 빈 섹션은 없다(#324)")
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
        assertThat(names(rows))
                .containsExactly(
                        "[LOCAL] 2",
                        "# SKILL 2",
                        "adr",
                        "tdd",
                        "[GLOBAL] 2",
                        "# SKILL 1",
                        "Commit",
                        "# MCP 1",
                        "github");
    }

    @Test
    @DisplayName("범위 배지: 이 프로젝트 · 사용자는 그룹이 말해 주므로 없음, LOCAL 로컬 · PARENT 상위 · MANAGED 조직, 가려지면 가려짐")
    void scopeBadges() {
        // then
        assertThat(Badge.of(item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT))).isEqualTo(Badge.NONE);
        assertThat(Badge.of(item(ToolkitKind.SKILL, "a", ToolkitScope.USER))).isEqualTo(Badge.NONE);
        assertThat(Badge.of(item(ToolkitKind.SKILL, "a", ToolkitScope.LOCAL))).isEqualTo(Badge.LOCAL);
        assertThat(Badge.of(item(ToolkitKind.MEMORY, "a", ToolkitScope.PARENT))).isEqualTo(Badge.PARENT);
        assertThat(Badge.of(item(ToolkitKind.MCP_SERVER, "a", ToolkitScope.MANAGED)))
                .isEqualTo(Badge.MANAGED);
        assertThat(Badge.of(item(ToolkitKind.SKILL, "a", ToolkitScope.USER).withShadowed(true)))
                .isEqualTo(Badge.SHADOWED);
        assertThat(Badge.NONE.label()).isEmpty();
        assertThat(Badge.LOCAL.label()).contains("로컬");
        assertThat(Badge.PARENT.label()).contains("상위");
        assertThat(Badge.MANAGED.label()).contains("조직");
        assertThat(Badge.SHADOWED.label()).contains("가려짐");
    }

    @Test
    @DisplayName("자동 메모리는 범위와 상관없이 자동 배지다(#379)")
    void autoMemoryBadge() {
        // then
        assertThat(Badge.of(item(ToolkitKind.AUTO_MEMORY, "a", ToolkitScope.LOCAL)))
                .isEqualTo(Badge.AUTO);
        assertThat(Badge.AUTO.label()).contains("자동");
    }

    @Test
    @DisplayName("메모리 섹션에서 자동 메모리는 다른 메모리 · 규칙 뒤에 목록 파일부터, 그다음 이름순으로 모인다(#379)")
    void autoMemoryGroupedAtEndOfSection() {
        // given
        ToolkitItem index = item(ToolkitKind.AUTO_MEMORY, "MEMORY.md", ToolkitScope.LOCAL);
        index = new ToolkitItem(
                index.provider(),
                index.kind(),
                index.name(),
                index.scope(),
                index.description(),
                index.source(),
                List.of(new Attribute("load", new AttributeValue.Plain("index"))),
                false);
        ToolkitView view = view(
                index,
                item(ToolkitKind.MEMORY, "CLAUDE.md", ToolkitScope.PROJECT),
                item(ToolkitKind.AUTO_MEMORY, "zeta", ToolkitScope.LOCAL),
                item(ToolkitKind.AUTO_MEMORY, "alpha", ToolkitScope.LOCAL),
                item(ToolkitKind.RULE, "style.md", ToolkitScope.PROJECT),
                item(ToolkitKind.MEMORY, "CLAUDE.local.md", ToolkitScope.LOCAL));

        // when
        List<Row> rows = ToolkitRows.of(view, state(), NO_WINNER);

        // then — 목록 파일(load=index)이 자동 메모리 맨 앞
        assertThat(names(rows))
                .containsExactly(
                        "[LOCAL] 6",
                        "# MEMORY 6",
                        "CLAUDE.local.md",
                        "CLAUDE.md",
                        "style.md",
                        "MEMORY.md",
                        "alpha",
                        "zeta");
    }

    @Test
    @DisplayName("가려진 항목은 이름순과 상관없이 가린 항목 바로 아래에 붙는다")
    void shadowedSitsRightBelowWinner() {
        // given
        ToolkitItem winner = item(ToolkitKind.SKILL, "my-tool", ToolkitScope.USER);
        ToolkitItem shadowed =
                item(ToolkitKind.COMMAND, "My Tool", ToolkitScope.USER).withShadowed(true);
        ToolkitItem other = item(ToolkitKind.SKILL, "my-other", ToolkitScope.USER);
        ToolkitView view = view(shadowed, other, winner);
        Function<ToolkitItem, Optional<ToolkitItem>> winners =
                candidate -> candidate.equals(shadowed) ? Optional.of(winner) : Optional.empty();

        // when
        List<Row> rows = ToolkitRows.of(view, state(), winners);

        // then
        assertThat(names(rows)).containsExactly("[GLOBAL] 3", "# SKILL 3", "my-other", "my-tool", "My Tool");
        assertThat(((Row.Item) rows.get(4)).badge()).isEqualTo(Badge.SHADOWED);
        assertThat(((Row.Item) rows.get(3)).badge()).isEqualTo(Badge.NONE);
    }

    @Test
    @DisplayName("가린 항목이 다른 그룹에 있으면 가려진 항목은 제 그룹의 이름순 자리에 가려짐 배지로 남는다")
    void shadowedStaysInItsGroup() {
        // given
        ToolkitItem winner = item(ToolkitKind.SKILL, "deploy", ToolkitScope.USER);
        ToolkitItem shadowed =
                item(ToolkitKind.SKILL, "deploy", ToolkitScope.PROJECT).withShadowed(true);
        ToolkitView view = view(winner, shadowed, item(ToolkitKind.SKILL, "adr", ToolkitScope.PROJECT));

        // when
        List<Row> rows = ToolkitRows.of(
                view, state(), candidate -> candidate.equals(shadowed) ? Optional.of(winner) : Optional.empty());

        // then
        assertThat(names(rows))
                .containsExactly("[LOCAL] 2", "# SKILL 2", "adr", "deploy", "[GLOBAL] 1", "# SKILL 1", "deploy");
        assertThat(((Row.Item) rows.get(3)).badge()).isEqualTo(Badge.SHADOWED);
        assertThat(((Row.Item) rows.get(6)).badge()).isEqualTo(Badge.NONE);
    }

    @Test
    @DisplayName("프로젝트와 사용자 범위에 CLAUDE.md 가 하나씩 있으면 Local 과 Global 에 하나씩 보이고 배지가 없다")
    void sameNameInBothGroups() {
        // given
        ToolkitView view = view(
                item(ToolkitKind.MEMORY, "CLAUDE.md", ToolkitScope.USER),
                item(ToolkitKind.MEMORY, "CLAUDE.md", ToolkitScope.PROJECT));

        // when
        List<Row> rows = ToolkitRows.of(view, state(), NO_WINNER);

        // then
        assertThat(names(rows))
                .containsExactly("[LOCAL] 1", "# MEMORY 1", "CLAUDE.md", "[GLOBAL] 1", "# MEMORY 1", "CLAUDE.md");
        assertThat(rows)
                .filteredOn(Row.Item.class::isInstance)
                .allSatisfy(row -> assertThat(((Row.Item) row).badge()).isEqualTo(Badge.NONE));
    }

    @Test
    @DisplayName("접은 그룹은 그룹 머리(항목 수)만 남고, 찾는 동안은 편다")
    void collapsedGroup() {
        // given
        ToolkitView view = view(
                item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT), item(ToolkitKind.SKILL, "ab", ToolkitScope.USER));
        ToolkitRows.State folded = ToolkitRows.State.initial(Set.of(ToolkitFold.of(ToolkitGroup.LOCAL)));

        // when
        List<Row> rows = ToolkitRows.of(view, folded, NO_WINNER);
        List<Row> found = ToolkitRows.of(view, folded.withFilter("a"), NO_WINNER);

        // then
        assertThat(names(rows)).containsExactly("[LOCAL] 1", "[GLOBAL] 1", "# SKILL 1", "ab");
        assertThat(((Row.Group) rows.get(0)).collapsed()).isTrue();
        assertThat(names(found)).containsExactly("[LOCAL] 1", "# SKILL 1", "a", "[GLOBAL] 1", "# SKILL 1", "ab");
        assertThat(((Row.Group) found.get(0)).collapsed()).isFalse();
    }

    @Test
    @DisplayName("가린 항목을 모르는 가려진 항목은 이름순 자리에 남는다")
    void shadowedWithoutWinnerStaysInPlace() {
        // given
        ToolkitItem shadowed =
                item(ToolkitKind.MCP_SERVER, "a", ToolkitScope.USER).withShadowed(true);
        ToolkitView view = view(item(ToolkitKind.MCP_SERVER, "b", ToolkitScope.USER), shadowed);

        // when
        List<Row> rows = ToolkitRows.of(view, state(), NO_WINNER);

        // then
        assertThat(names(rows)).containsExactly("[GLOBAL] 2", "# MCP 2", "a", "b");
    }

    @Test
    @DisplayName("접은 섹션은 머리(항목 수)만 남고 다른 그룹의 같은 섹션은 그대로다")
    void collapsedSectionShowsHeaderOnly() {
        // given
        ToolkitView view = view(
                item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT),
                item(ToolkitKind.MEMORY, "CLAUDE.md", ToolkitScope.PROJECT),
                item(ToolkitKind.RULE, "java-style", ToolkitScope.PROJECT),
                item(ToolkitKind.MEMORY, "CLAUDE.md", ToolkitScope.USER));

        // when
        List<Row> rows = ToolkitRows.of(view, ToolkitRows.State.initial(Set.of(LOCAL_MEMORY)), NO_WINNER);

        // then
        assertThat(names(rows))
                .containsExactly("[LOCAL] 3", "# SKILL 1", "a", "# MEMORY 2", "[GLOBAL] 1", "# MEMORY 1", "CLAUDE.md");
        assertThat(((Row.Header) rows.get(3)).collapsed()).isTrue();
        assertThat(((Row.Header) rows.get(1)).collapsed()).isFalse();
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
                ToolkitRows.State.initial(Set.of(LOCAL_MEMORY)).withFilter("  depl ");

        // when
        List<Row> rows = ToolkitRows.of(view, filtered, NO_WINNER);

        // then
        assertThat(names(rows)).containsExactly("[LOCAL] 3", "# SKILL 2", "deploy", "tdd", "# MEMORY 1", "DEPLOY.md");
        assertThat(((Row.Header) rows.get(4)).collapsed()).isFalse();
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
        assertThat(((Row.Item) rows.get(2)).expanded()).isFalse();
        assertThat(((Row.Item) rows.get(3)).expanded()).isTrue();
        assertThat(opened.toggleExpanded(b).expanded()).isEmpty();
    }

    @Test
    @DisplayName("섹션 접기는 켜고 끄는 토글이다")
    void toggleCollapsed() {
        // when
        ToolkitRows.State folded = state().toggleCollapsed(LOCAL_MEMORY);

        // then
        assertThat(folded.collapsed()).containsExactly(LOCAL_MEMORY);
        assertThat(folded.toggleCollapsed(LOCAL_MEMORY).collapsed()).isEmpty();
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
        assertThat(names(rows)).containsExactly("[LOCAL] 1", "# SKILL 1", "c");
        assertThat(ToolkitRows.visible(two, codex).items())
                .extracting(ToolkitItem::name)
                .containsExactly("c");
        assertThat(codex.toggleProvider(CODEX).provider()).isEmpty();
    }
}
