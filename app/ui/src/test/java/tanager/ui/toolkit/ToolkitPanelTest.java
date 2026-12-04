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
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.AttributeValue;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;
import tanager.domain.toolkit.ToolkitWarning;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Motion;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.toolkit.ToolkitController.ToolkitScreen;
import tanager.ui.toolkit.ToolkitRows.Row;

/** 도구함 패널(Swing, 화면 없이). 목록 · 칩 · 경고 띠 · 빈 결과 · 상세 · 진행 표시를 본다(#217). */
class ToolkitPanelTest {
    private static final Motion OFF = new Motion(Duration.ofMillis(180), false);
    private static final Motion ON = new Motion(Duration.ofMillis(180), true);
    private static final InstantSource CLOCK = InstantSource.fixed(Instant.parse("2026-11-30T03:00:00Z"));

    private final FakeToolkitQuery query = new FakeToolkitQuery();
    private final ManualDelay delay = new ManualDelay();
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

    private ToolkitPanel panel(Set<ToolkitFold> collapsed) {
        return panel(OFF, collapsed);
    }

    private ToolkitPanel panel(Motion motion, Set<ToolkitFold> collapsed) {
        return onEdt(() -> new ToolkitPanel(query, () -> motion, collapsed, CLOCK, ZoneId.of("Asia/Seoul"), delay));
    }

    private static ToolkitScreen loaded(ToolkitView view) {
        return new ToolkitScreen(Optional.of(view.path()), Optional.of(view), false, false);
    }

    private static List<String> names(List<Row> rows) {
        List<String> names = new ArrayList<>();
        for (Row row : rows) {
            names.add(
                    switch (row) {
                        case Row.Group group -> "[" + group.group() + "]";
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
                .containsExactly(
                        "[LOCAL]", "# SKILL", "adr", "tdd", "[GLOBAL]", "# SKILL", "commit", "# MCP", "github");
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
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("[LOCAL]", "# SKILL", "c");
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
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("[LOCAL]", "# SKILL", "tdd");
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
            panel.clickHeader(ToolkitFold.of(ToolkitGroup.LOCAL, ToolkitSection.SKILL));
            return null;
        });

        // then
        assertThat(onEdt(panel::collapsed)).containsExactly(ToolkitFold.of(ToolkitGroup.LOCAL, ToolkitSection.SKILL));
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("[LOCAL]", "# SKILL");
        assertThat(changes).hasValue(1);
    }

    @Test
    @DisplayName("그룹 머리를 누르면 그룹이 접히고 접은 것을 알린다. 머리의 툴팁이 뜻을 설명한다(#324)")
    void groupTogglesCollapse() {
        // given
        ToolkitPanel panel = panel(Set.of());
        AtomicInteger changes = new AtomicInteger();
        ToolkitView view = new ToolkitView(
                WORK,
                List.of(
                        item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT),
                        item(ToolkitKind.SKILL, "b", ToolkitScope.USER)),
                List.of());
        onEdt(() -> {
            panel.onCollapsedChanged(changes::incrementAndGet);
            panel.show(loaded(view));
            return null;
        });

        // when
        onEdt(() -> {
            panel.clickHeader(ToolkitFold.of(ToolkitGroup.GLOBAL));
            return null;
        });

        // then
        assertThat(onEdt(panel::collapsed)).containsExactly(ToolkitFold.of(ToolkitGroup.GLOBAL));
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("[LOCAL]", "# SKILL", "a", "[GLOBAL]");
        assertThat(onEdt(() -> panel.rowTooltip(3))).isEqualTo(ToolkitGroup.GLOBAL.hint());
        assertThat(changes).hasValue(1);
    }

    @Test
    @DisplayName("저장된 접은 섹션으로 시작하면 그 섹션은 머리만 보인다")
    void startsWithSavedCollapse() {
        // given
        ToolkitPanel panel = panel(Set.of(ToolkitFold.of(ToolkitGroup.GLOBAL, ToolkitSection.MCP)));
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
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("[LOCAL]", "# SKILL", "a", "[GLOBAL]", "# MCP");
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
        assertThat(detail.get().attributes()).containsExactly(new ToolkitDetail.Line("환경 변수 GITHUB_TOKEN", "••••"));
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
        assertThat(onEdt(() -> names(panel.rows())))
                .containsExactly("[LOCAL]", "# SKILL", "deploy", "[GLOBAL]", "# SKILL", "deploy");
        assertThat(onEdt(() -> panel.mutedRow(2))).isTrue();
        assertThat(onEdt(() -> panel.mutedRow(5))).isFalse();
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
            return panel.progressVisible() && panel.mutedRow(2);
        });
        boolean done = onEdt(() -> {
            panel.show(loaded(view));
            return panel.progressVisible() || panel.skeletonVisible() || panel.mutedRow(2);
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
        assertThat(onEdt(() -> names(panel.rows()))).containsExactly("[LOCAL]", "# SKILL", "deploy");
    }

    /** 누른 동작을 적고 {@link #typeable} 로 "터미널에 입력"을 켜고 끄는 동작. */
    private static final class RecordingActions implements ToolkitActions {
        final List<String> calls = new ArrayList<>();
        boolean typeable = true;

        @Override
        public boolean canType(ToolkitItem item) {
            return typeable;
        }

        @Override
        public void typeIntoTerminal(ToolkitItem item) {
            calls.add("type " + item.name());
        }

        @Override
        public void openFile(ToolkitItem item) {
            calls.add("open " + item.name());
        }

        @Override
        public void copyPath(ToolkitItem item) {
            calls.add("copy " + item.name());
        }
    }

    private ToolkitPanel withOpenSkill(RecordingActions actions, ToolkitItem skill) {
        ToolkitPanel panel = panel(Set.of());
        onEdt(() -> {
            panel.show(loaded(new ToolkitView(WORK, List.of(skill), List.of())));
            panel.actions(actions);
            panel.clickItem(skill);
            return null;
        });
        return panel;
    }

    @Test
    @DisplayName("동작을 붙이면 세 버튼이 켜지고 누르면 그 항목으로 부른다(#218)")
    void actionButtonsCallActions() {
        // given
        RecordingActions actions = new RecordingActions();
        ToolkitItem tdd = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);
        ToolkitPanel panel = withOpenSkill(actions, tdd);

        // when
        onEdt(() -> {
            panel.clickAction(Msg.TOOLKIT_ACTION_TYPE_LONG.text("tdd"));
            panel.clickAction(Msg.TOOLKIT_ACTION_OPEN.text());
            panel.clickAction(Msg.TOOLKIT_ACTION_COPY.text());
            return null;
        });

        // then
        assertThat(actions.calls).containsExactly("type tdd", "open tdd", "copy tdd");
    }

    @Test
    @DisplayName("포커스 창의 셸이 끝나 입력할 수 없으면 '터미널에 입력'만 꺼지고, 알리면 다시 켜진다(#218)")
    void typeButtonFollowsCanType() {
        // given
        RecordingActions actions = new RecordingActions();
        actions.typeable = false;
        ToolkitItem tdd = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);
        ToolkitPanel panel = withOpenSkill(actions, tdd);

        // then
        assertThat(onEdt(() -> panel.actionEnabled(Msg.TOOLKIT_ACTION_TYPE_LONG.text("tdd"))))
                .isFalse();
        assertThat(onEdt(() -> panel.actionEnabled(Msg.TOOLKIT_ACTION_OPEN.text())))
                .isTrue();

        // when
        actions.typeable = true;
        onEdt(() -> {
            panel.actionsChanged();
            return null;
        });

        // then
        assertThat(onEdt(() -> panel.actionEnabled(Msg.TOOLKIT_ACTION_TYPE_LONG.text("tdd"))))
                .isTrue();
    }

    @Test
    @DisplayName("목록에서 Enter = 펼친 항목을 터미널에 입력, Ctrl+C = 경로 복사(FR-LAY-09, #218)")
    void listKeysRunActions() {
        // given
        RecordingActions actions = new RecordingActions();
        ToolkitItem tdd = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);
        ToolkitPanel panel = withOpenSkill(actions, tdd);

        // when
        onEdt(() -> {
            panel.pressInList("ENTER");
            panel.pressInList("ctrl C");
            return null;
        });

        // then
        assertThat(actions.calls).containsExactly("type tdd", "copy tdd");
    }

    @Test
    @DisplayName("입력할 수 없으면 목록의 Enter 는 아무것도 하지 않는다(#218)")
    void listEnterRespectsCanType() {
        // given
        RecordingActions actions = new RecordingActions();
        actions.typeable = false;
        ToolkitPanel panel = withOpenSkill(actions, item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT));

        // when
        onEdt(() -> {
            panel.pressInList("ENTER");
            return null;
        });

        // then
        assertThat(actions.calls).isEmpty();
    }

    @Test
    @DisplayName("패널 머리의 « 를 누르면 접기를 부른다 — 새로고침 옆, 포커스를 받지 않는다(#273 · #287 사이드바 접기)")
    void headerCollapseButton() {
        // given
        ToolkitPanel panel = panel(Set.of());
        java.util.concurrent.atomic.AtomicInteger collapsed = new java.util.concurrent.atomic.AtomicInteger();

        // when
        onEdt(() -> {
            panel.onCollapse(collapsed::incrementAndGet);
            panel.collapseButton().doClick();
            return null;
        });

        // then
        assertThat(collapsed).hasValue(1);
        assertThat(onEdt(() -> panel.collapseButton().isFocusable())).isFalse();
        assertThat(onEdt(() -> panel.collapseButton().getToolTipText())).isEqualTo("접기");
    }

    @Test
    @DisplayName("새로고침을 누르면 바로 아이콘이 돌기 시작하고 다시 읽기를 한 번 부른다 — 도는 중에 또 누르면 부르지 않는다(#308)")
    void refreshClickTurnsOnceAndIgnoresRepeat() {
        // given
        ToolkitPanel panel = panel(ON, Set.of());
        AtomicInteger refreshes = new AtomicInteger();
        ToolkitView view =
                new ToolkitView(WORK, List.of(item(ToolkitKind.SKILL, "deploy", ToolkitScope.PROJECT)), List.of());

        // when — 조회가 바로 끝난 화면(로딩 아님)에서 두 번 누른다
        boolean turning = onEdt(() -> {
            panel.onRefresh(refreshes::incrementAndGet);
            panel.show(loaded(view));
            panel.refreshButton().doClick();
            boolean first = panel.refreshTurning();
            panel.refreshButton().doClick();
            return first;
        });

        // then
        assertThat(turning).isTrue();
        assertThat(refreshes).hasValue(1);
        assertThat(onEdt(panel::refreshHighlighted)).isFalse();
        assertThat(onEdt(() -> panel.refreshButton().getToolTipText())).isEqualTo(Msg.TOOLKIT_REFRESH.text());
    }

    @Test
    @DisplayName("처음 읽는 중이면 목록 자리에 '불러오는 중…'이, 10초가 넘으면 '아직 읽는 중…'이 보이고 다 읽으면 사라진다 — 빈 목록처럼 보이지 않는다(#387)")
    void firstReadShowsLoadingText() {
        // given
        ToolkitPanel panel = panel(ON, Set.of());
        ToolkitView view =
                new ToolkitView(WORK, List.of(item(ToolkitKind.SKILL, "a", ToolkitScope.PROJECT)), List.of());

        // when
        String early = onEdt(() -> {
            panel.show(new ToolkitScreen(Optional.of(WORK), Optional.empty(), true, false));
            return panel.loadingText();
        });
        String reading = onEdt(() -> {
            panel.show(new ToolkitScreen(Optional.of(WORK), Optional.empty(), true, true));
            return panel.loadingText();
        });
        boolean skeleton = onEdt(panel::skeletonVisible);
        String slow = onEdt(() -> {
            panel.show(new ToolkitScreen(Optional.of(WORK), Optional.empty(), true, true, true));
            return panel.loadingText();
        });
        String slowTip = onEdt(() -> panel.refreshButton().getToolTipText());
        String done = onEdt(() -> {
            panel.show(loaded(view));
            return panel.loadingText();
        });

        // then — 150ms 전에는 깜빡이지 않게 아무것도 없다
        assertThat(early).isEmpty();
        assertThat(reading).isEqualTo(Msg.LOADING_LIST.text());
        assertThat(skeleton).isTrue();
        assertThat(slow).isEqualTo(Msg.LOADING_SLOW.text());
        assertThat(slowTip).isEqualTo(Msg.LOADING_SLOW.text());
        assertThat(done).isEmpty();
    }

    @Test
    @DisplayName("애니메이션을 끄면 처음 읽는 동안 진행 막대 · ↻ 가 돌지 않고 글자로 알린다(#387)")
    void firstReadWithoutMotionIsTextOnly() {
        // given
        ToolkitPanel panel = panel(OFF, Set.of());

        // when
        String text = onEdt(() -> {
            panel.show(new ToolkitScreen(Optional.of(WORK), Optional.empty(), true, true));
            return panel.loadingText();
        });

        // then
        assertThat(text).isEqualTo(Msg.LOADING_LIST.text());
        assertThat(onEdt(panel::spinning)).isFalse();
        assertThat(onEdt(panel::refreshAngle)).isZero();
        assertThat(onEdt(panel::refreshHighlighted)).isTrue();
    }

    @Test
    @DisplayName("애니메이션을 끄면 새로고침을 눌러도 돌지 않고 강조색으로 보인다(#308)")
    void refreshClickHighlightsWhenMotionOff() {
        // given
        ToolkitPanel panel = panel(OFF, Set.of());
        AtomicInteger refreshes = new AtomicInteger();

        // when
        onEdt(() -> {
            panel.onRefresh(refreshes::incrementAndGet);
            panel.show(loaded(new ToolkitView(WORK, List.of(), List.of())));
            panel.refreshButton().doClick();
            return null;
        });

        // then
        assertThat(refreshes).hasValue(1);
        assertThat(onEdt(panel::refreshTurning)).isTrue();
        assertThat(onEdt(panel::refreshHighlighted)).isTrue();
        assertThat(onEdt(panel::refreshAngle)).isZero();
    }

    // ---- 경로 복사 버튼의 복사됨 표시(#312) ----

    private static final String COPY = Msg.TOOLKIT_ACTION_COPY.text();
    private static final String COPIED = Msg.TOOLKIT_ACTION_COPIED.text();

    /** 실제 동작({@link ToolkitCommands})에 가짜 클립보드를 단다. 복사 말고는 쓰지 않는다. */
    private ToolkitCommands commands(List<String> clipboard, ToolkitView view) {
        ToolkitCommands.Terminal terminal = new ToolkitCommands.Terminal() {
            @Override
            public Optional<ShellEnvironment> running() {
                return Optional.empty();
            }

            @Override
            public void send(byte[] bytes) {}

            @Override
            public void focus() {}
        };
        return new ToolkitCommands(
                query,
                () -> Optional.of(view),
                terminal,
                file -> {},
                clipboard::add,
                Runnable::run,
                Runnable::run,
                lines -> {});
    }

    private ToolkitPanel withCopyable(Motion motion, List<String> clipboard, ToolkitItem skill) {
        ToolkitPanel panel = panel(motion, Set.of());
        ToolkitView view = new ToolkitView(WORK, List.of(skill), List.of());
        onEdt(() -> {
            panel.show(loaded(view));
            panel.actions(commands(clipboard, view));
            panel.clickItem(skill);
            return null;
        });
        return panel;
    }

    private void advance(Duration amount) {
        onEdt(() -> {
            delay.advance(amount);
            return null;
        });
    }

    private void click(ToolkitPanel panel, String tooltip) {
        onEdt(() -> {
            panel.clickAction(tooltip);
            return null;
        });
    }

    /** 툴팁이 {@code tooltip} 인 동작 버튼의 아이콘 모양 · 색. 그런 버튼이 없으면 empty. */
    private static Optional<String> iconOf(ToolkitPanel panel, String tooltip) {
        return onEdt(() -> panel.actionIcon(tooltip).map(icon -> icon.shape() + " " + icon.color()));
    }

    @Test
    @DisplayName("경로 복사를 누르면 클립보드에 경로가 들어가고 버튼이 1.2초 동안 ✓ · '복사됨' 이었다가 돌아온다(#312)")
    void copyShowsCheckThenRestores() {
        // given
        List<String> clipboard = new ArrayList<>();
        ToolkitItem tdd = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);
        ToolkitPanel panel = withCopyable(OFF, clipboard, tdd);
        assertThat(iconOf(panel, COPY)).contains("COPY MUTED");

        // when
        click(panel, COPY);

        // then — 애니메이션을 꺼도 상태 표시는 바뀐다
        assertThat(clipboard).containsExactly(tdd.source().file().path());
        assertThat(iconOf(panel, COPIED)).contains("CHECK OK");
        assertThat(iconOf(panel, COPY)).isEmpty();
        assertThat(ToolkitPanel.COPIED_FOR).isEqualTo(Duration.ofMillis(1200));

        // when — 1.2초 직전
        advance(Duration.ofMillis(1199));

        // then
        assertThat(iconOf(panel, COPIED)).contains("CHECK OK");

        // when — 1.2초
        advance(Duration.ofMillis(1));

        // then — 원래대로, 걸린 타이머 없음
        assertThat(iconOf(panel, COPY)).contains("COPY MUTED");
        assertThat(iconOf(panel, COPIED)).isEmpty();
        assertThat(delay.pending()).isZero();
    }

    @Test
    @DisplayName("✓ 표시 중에 다시 누르면 다시 복사하고 1.2초를 새로 잰다(#312)")
    void copyAgainRestartsTimer() {
        // given
        List<String> clipboard = new ArrayList<>();
        ToolkitItem tdd = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);
        ToolkitPanel panel = withCopyable(ON, clipboard, tdd);
        click(panel, COPY);
        advance(Duration.ofMillis(800));

        // when
        click(panel, COPIED);

        // then
        assertThat(clipboard).hasSize(2);
        assertThat(iconOf(panel, COPIED)).contains("CHECK OK");

        // when — 처음 누른 지 1.2초
        advance(Duration.ofMillis(400));

        // then — 아직 ✓
        assertThat(iconOf(panel, COPIED)).contains("CHECK OK");

        // when — 두 번째로 누른 지 1.2초
        advance(Duration.ofMillis(800));

        // then
        assertThat(iconOf(panel, COPY)).contains("COPY MUTED");
        assertThat(delay.pending()).isZero();
    }

    @Test
    @DisplayName("목록의 Ctrl+C 도 펼친 상세의 복사 버튼을 ✓ 로 바꾼다(#312)")
    void listCopyKeyShowsCheck() {
        // given
        List<String> clipboard = new ArrayList<>();
        ToolkitItem tdd = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);
        ToolkitPanel panel = withCopyable(OFF, clipboard, tdd);

        // when
        onEdt(() -> {
            panel.pressInList("ctrl C");
            return null;
        });

        // then
        assertThat(clipboard).containsExactly(tdd.source().file().path());
        assertThat(iconOf(panel, COPIED)).contains("CHECK OK");
    }

    @Test
    @DisplayName("✓ 표시 중에 상세를 다시 그려도 ✓ 가 이어지고, 시간이 되면 새 버튼이 돌아온다(#312)")
    void checkSurvivesRerender() {
        // given
        List<String> clipboard = new ArrayList<>();
        ToolkitItem tdd = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);
        ToolkitPanel panel = withCopyable(OFF, clipboard, tdd);
        click(panel, COPY);

        // when — 포커스 창이 바뀌어 동작 버튼을 다시 그린다
        onEdt(() -> {
            panel.actionsChanged();
            return null;
        });

        // then
        assertThat(iconOf(panel, COPIED)).contains("CHECK OK");

        // when
        advance(ToolkitPanel.COPIED_FOR);

        // then
        assertThat(iconOf(panel, COPY)).contains("COPY MUTED");
    }

    @Test
    @DisplayName("✓ 표시 중에 다른 항목을 펼치면 그 항목의 복사 버튼은 원래 모양이다(#312)")
    void otherItemShowsPlainCopy() {
        // given
        List<String> clipboard = new ArrayList<>();
        ToolkitItem tdd = item(ToolkitKind.SKILL, "tdd", ToolkitScope.PROJECT);
        ToolkitItem adr = item(ToolkitKind.SKILL, "adr", ToolkitScope.PROJECT);
        ToolkitPanel panel = panel(OFF, Set.of());
        ToolkitView view = new ToolkitView(WORK, List.of(tdd, adr), List.of());
        onEdt(() -> {
            panel.show(loaded(view));
            panel.actions(commands(clipboard, view));
            panel.clickItem(tdd);
            panel.clickAction(COPY);
            return null;
        });

        // when
        onEdt(() -> {
            panel.clickItem(adr);
            return null;
        });

        // then
        assertThat(iconOf(panel, COPY)).contains("COPY MUTED");
        assertThat(iconOf(panel, COPIED)).isEmpty();
    }
}
