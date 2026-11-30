package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.ui.toolkit.Items.CLAUDE;
import static tanager.ui.toolkit.Items.CODEX;
import static tanager.ui.toolkit.Items.WORK;
import static tanager.ui.toolkit.Items.item;
import static tanager.ui.toolkit.Items.path;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.AttributeValue;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;
import tanager.domain.toolkit.ToolkitWarning;
import tanager.ui.motion.Motion;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.toolkit.ToolkitController.ToolkitScreen;
import tanager.ui.toolkit.ToolkitRows.Row;

/** 도구함 패널(Swing, 화면 없이). 목록 · 칩 · 경고 띠 · 빈 결과 · 상세 · 진행 표시를 본다(#217). */
class ToolkitPanelTest {
    private static final Motion OFF = new Motion(Duration.ofMillis(180), false);
    private static final InstantSource CLOCK = InstantSource.fixed(Instant.parse("2026-11-30T03:00:00Z"));

    private final FakeToolkitQuery query = new FakeToolkitQuery();
    private LookAndFeel previous;

    private static <T> T onEdt(Callable<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(action.call());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return result.get();
    }

    @BeforeEach
    void installTheme() {
        onEdt(() -> {
            previous = UIManager.getLookAndFeel();
            UIManager.setLookAndFeel(new SoftDarkLaf());
            return null;
        });
    }

    @AfterEach
    void restoreTheme() {
        onEdt(() -> {
            UIManager.setLookAndFeel(previous);
            return null;
        });
    }

    private ToolkitPanel panel(Set<ToolkitSection> collapsed) {
        return onEdt(() -> new ToolkitPanel(query, () -> OFF, collapsed, CLOCK, ZoneId.of("Asia/Seoul")));
    }

    private static ToolkitScreen loaded(ToolkitView view) {
        return new ToolkitScreen(Optional.of(view.path()), Optional.of(view), false, false);
    }

    private static List<String> names(List<Row> rows) {
        List<String> names = new ArrayList<>();
        for (Row row : rows) {
            names.add(
                    switch (row) {
                        case Row.Header header -> "# " + header.section();
                        case Row.Item line -> line.item().name();
                        case Row.NoMatch _ -> "(no match)";
                    });
        }
        return names;
    }

    @Test
    @DisplayName("폴더의 도구함을 받으면 섹션 · 항목이 시안 순서로 보이고, 공급자가 하나면 칩 줄이 없다")
    void showsRowsInOrder() {
        // given
        ToolkitPanel panel = panel(Set.of());
        ToolkitView view = new ToolkitView(
                WORK,
                List.of(
                        item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT),
                        item(ToolkitKind.SKILL, "adr", ToolkitScope.PROJECT),
                        item(ToolkitKind.SKILL, "commit", ToolkitScope.USER),
                        item(ToolkitKind.MCP_SERVER, "github", ToolkitScope.USER)),
                List.of());

        // when
        onEdt(() -> {
            panel.show(loaded(view));
            return null;
        });

        // then
        assertThat(onEdt(() -> names(panel.rows())))
                .containsExactly("# SKILL", "adr", "commit", "tdd", "# MCP", "github");
        assertThat(onEdt(panel::chipsVisible)).isFalse();
        assertThat(onEdt(panel::warningVisible)).isFalse();
        assertThat(onEdt(panel::emptyVisible)).isFalse();
        assertThat(onEdt(panel::title)).contains("work");
    }

    @Test
    @DisplayName("공급자 둘이면 칩 둘, 칩을 누르면 그 공급자 항목만 보인다")
    void chipsFilterProviders() {
        // given
        ToolkitPanel panel = panel(Set.of());
        ToolkitView view = new ToolkitView(
                WORK,
                List.of(
                        item(CLAUDE, ToolkitKind.SKILL, "a", ToolkitScope.PROJECT, Optional.empty()),
                        item(CODEX, ToolkitKind.SKILL, "c", ToolkitScope.PROJECT, Optional.empty())),
                List.of());
        onEdt(() -> {
            panel.show(loaded(view));
            return null;
        });

        // when
        int chips = onEdt(panel::chipCount);
        onEdt(() -> {
            panel.clickChip(1);
            return null;
        });

        // then
        assertThat(chips).isEqualTo(2);
        assertThat(onEdt(panel::chipsVisible)).isTrue();
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("# SKILL", "c");
    }

    @Test
    @DisplayName("Malformed 경고가 있으면 맨 위에 경고 띠 하나가 보이고 나머지 항목은 그대로다")
    void warningStrip() {
        // given
        ToolkitPanel panel = panel(Set.of());
        ToolkitView view = new ToolkitView(
                WORK,
                List.of(item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT)),
                List.of(new ToolkitWarning.Malformed(
                        new SourceRef(path("/home/me/work/.mcp.json")), OptionalInt.of(3))));

        // when
        onEdt(() -> {
            panel.show(loaded(view));
            return null;
        });

        // then
        assertThat(onEdt(panel::warningVisible)).isTrue();
        assertThat(onEdt(panel::warningText)).contains("읽지 못한 파일 1");
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("# SKILL", "tdd");
    }

    @Test
    @DisplayName("항목이 없으면 거르기 칸 · 경고 띠를 숨기고 빈 안내와 [다시 읽기] 를 보인다")
    void emptyState() {
        // given
        ToolkitPanel panel = panel(Set.of());
        AtomicInteger refreshes = new AtomicInteger();
        ToolkitView empty = new ToolkitView(WORK, List.of(), List.of(new ToolkitWarning.HomeUnknown(Items.UBUNTU)));

        // when
        onEdt(() -> {
            panel.onRefresh(refreshes::incrementAndGet);
            panel.show(loaded(empty));
            panel.clickReread();
            return null;
        });

        // then
        assertThat(onEdt(panel::emptyVisible)).isTrue();
        assertThat(onEdt(panel::filterVisible)).isFalse();
        assertThat(onEdt(panel::warningVisible)).isFalse();
        assertThat(refreshes).hasValue(1);
    }

    @Test
    @DisplayName("섹션 머리를 누르면 접히고 접은 섹션을 알린다")
    void headerTogglesCollapse() {
        // given
        ToolkitPanel panel = panel(Set.of());
        AtomicInteger changes = new AtomicInteger();
        ToolkitView view =
                new ToolkitView(WORK, List.of(item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT)), List.of());
        onEdt(() -> {
            panel.onCollapsedChanged(changes::incrementAndGet);
            panel.show(loaded(view));
            return null;
        });

        // when
        onEdt(() -> {
            panel.clickHeader(ToolkitSection.SKILL);
            return null;
        });

        // then
        assertThat(onEdt(panel::collapsed)).containsExactly(ToolkitSection.SKILL);
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("# SKILL");
        assertThat(changes).hasValue(1);
    }

    @Test
    @DisplayName("저장된 접은 섹션으로 시작하면 그 섹션은 머리만 보인다")
    void startsWithSavedCollapse() {
        // given
        ToolkitPanel panel = panel(Set.of(ToolkitSection.MCP));
        ToolkitView view = new ToolkitView(
                WORK,
                List.of(
                        item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT),
                        item(ToolkitKind.MCP_SERVER, "github", ToolkitScope.USER)),
                List.of());

        // when
        onEdt(() -> {
            panel.show(loaded(view));
            return null;
        });

        // then
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("# SKILL", "a", "# MCP");
    }

    @Test
    @DisplayName("MCP 항목을 누르면 그 자리에 상세가 펼쳐지고 env 값 자리는 •••• 다")
    void detailMasksSecrets() {
        // given
        ToolkitPanel panel = panel(Set.of());
        ToolkitItem server = new ToolkitItem(
                CLAUDE,
                ToolkitKind.MCP_SERVER,
                "github",
                ToolkitScope.PROJECT,
                Optional.empty(),
                new SourceRef(path("/home/me/work/.mcp.json")),
                List.of(new Attribute("env.GITHUB_TOKEN", new AttributeValue.Masked())),
                false);
        ToolkitView view = new ToolkitView(WORK, List.of(server), List.of());
        onEdt(() -> {
            panel.show(loaded(view));
            return null;
        });

        // when
        onEdt(() -> {
            panel.clickItem(server);
            return null;
        });

        // then
        Optional<ToolkitDetail> detail = onEdt(panel::openDetail);
        assertThat(detail).isPresent();
        assertThat(detail.get().attributes()).containsExactly(new ToolkitDetail.Line("env.GITHUB_TOKEN", "••••"));
        assertThat(onEdt(panel::detailText)).contains("••••").doesNotContain("ghp_");
    }

    @Test
    @DisplayName("가려진 항목은 흐리게(muted) 보이고, 상세에 이긴 항목의 범위 · 파일이 보인다")
    void shadowedItemShowsWinner() {
        // given
        ToolkitPanel panel = panel(Set.of());
        ToolkitItem winner = item(ToolkitKind.SKILL, "deploy", ToolkitScope.USER);
        ToolkitItem shadowed =
                item(ToolkitKind.SKILL, "deploy", ToolkitScope.PROJECT).withShadowed(true);
        ToolkitView view = new ToolkitView(WORK, List.of(shadowed, winner), List.of());
        onEdt(() -> {
            panel.show(loaded(view));
            panel.clickItem(shadowed);
            return null;
        });

        // when
        Optional<ToolkitDetail> detail = onEdt(panel::openDetail);

        // then
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("# SKILL", "deploy", "deploy");
        assertThat(onEdt(() -> panel.mutedRow(2))).isTrue();
        assertThat(onEdt(() -> panel.mutedRow(1))).isFalse();
        assertThat(detail.flatMap(ToolkitDetail::shadowedBy))
                .hasValueSatisfying(
                        text -> assertThat(text).contains(winner.source().file().path()));
    }

    @Test
    @DisplayName("캐시 없이 읽는 중이면 뼈대 줄, 이전 목록이 있으면 진행 막대와 흐린 목록이다")
    void loadingStates() {
        // given
        ToolkitPanel panel = panel(Set.of());
        ToolkitView view =
                new ToolkitView(WORK, List.of(item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT)), List.of());

        // when
        boolean skeleton = onEdt(() -> {
            panel.show(new ToolkitScreen(Optional.of(WORK), Optional.empty(), true, true));
            return panel.skeletonVisible();
        });
        boolean progress = onEdt(() -> {
            panel.show(new ToolkitScreen(Optional.of(WORK), Optional.of(view), true, true));
            return panel.progressVisible() && panel.mutedRow(1);
        });
        boolean done = onEdt(() -> {
            panel.show(loaded(view));
            return panel.progressVisible() || panel.skeletonVisible() || panel.mutedRow(1);
        });

        // then
        assertThat(skeleton).isTrue();
        assertThat(progress).isTrue();
        assertThat(done).isFalse();
    }

    @Test
    @DisplayName("거르기 칸에 글자를 넣으면 이름 · 설명으로 거른다")
    void filterField() {
        // given
        ToolkitPanel panel = panel(Set.of());
        ToolkitView view = new ToolkitView(
                WORK,
                List.of(
                        item(ToolkitKind.SKILL, "deploy", ToolkitScope.PROJECT),
                        item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT)),
                List.of());
        onEdt(() -> {
            panel.show(loaded(view));
            return null;
        });

        // when
        onEdt(() -> {
            panel.typeFilter("dep");
            return null;
        });

        // then
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("# SKILL", "deploy");
    }
}
