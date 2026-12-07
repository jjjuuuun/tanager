package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.service.HistoryManager;
import tanager.application.service.HistoryTreeQuery;
import tanager.application.state.AppState;
import tanager.application.state.RunningConversationsChecked;
import tanager.application.state.StateActor;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationLabel;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.ThemeColors;

/**
 * 사이드바의 대화 이름 바꾸기 · 보관(#377). 실제 상태 액터 · 이력 관리 · 트리 조회를 붙여 메뉴 동작부터 다시 그린 트리까지 본다. 이름 · 보관은 이력(→
 * state.json)에만 남는다.
 */
class SidebarConversationLabelsTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ImportOrigin ORIGIN = new ImportOrigin(VisitSource.CLAUDE_CODE, UBUNTU);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-11-30T01:00:00Z");
    private static final Instant T0 = Instant.parse("2026-11-27T00:00:00Z");
    private static final WorkspacePath A =
            WorkspacePath.of(UBUNTU, "/home/me/a").value().orElseThrow();
    private static final PastConversation FIRST = new PastConversation(
            VisitSource.CLAUDE_CODE, new ConversationId("c1"), A, Optional.of("첫 메시지"), T0.plusSeconds(60));
    private static final PastConversation RENAMED = new PastConversation(
            VisitSource.CLAUDE_CODE, new ConversationId("c2"), A, Optional.of("둘째 메시지"), T0, Optional.of("붙인 이름"));

    private final Answers interactions = new Answers();
    private StateActor state;
    private LookAndFeel previous;

    private static <T> T onEdt(Supplier<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> result.set(action.get()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return result.get();
    }

    private static List<String> visibleRows(JTree tree) {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < tree.getRowCount(); i++) {
            rows.add(itemAt(tree, i).label());
        }
        return rows;
    }

    private static SidebarItem itemAt(JTree tree, int row) {
        return (SidebarItem) ((DefaultMutableTreeNode) tree.getPathForRow(row).getLastPathComponent()).getUserObject();
    }

    private static TreePath pathOf(JTree tree, String label) {
        for (int i = 0; i < tree.getRowCount(); i++) {
            if (itemAt(tree, i).label().equals(label)) {
                return tree.getPathForRow(i);
            }
        }
        throw new AssertionError("행 없음: " + label + " in " + visibleRows(tree));
    }

    private static SidebarItem item(JTree tree, String label) {
        return (SidebarItem) ((DefaultMutableTreeNode) pathOf(tree, label).getLastPathComponent()).getUserObject();
    }

    private static List<String> menuLabels(SidebarItem item) {
        return FolderMenu.items(item.target().orElseThrow()).stream()
                .map(MenuItem::label)
                .toList();
    }

    @BeforeEach
    void setUp() {
        VisitedDirectory a = new VisitedDirectory(
                A, T0, T0, 1, false, Optional.empty(), false, Set.of(VisitSource.SHELL, VisitSource.CLAUDE_CODE));
        WorkHistory history = WorkHistory.restore(List.of(a), HistoryPolicy.DEFAULT);
        state = new StateActor(
                AppState.initial(history).withConversations(Map.of(ORIGIN, List.of(FIRST, RENAMED))), Runnable::run);
        onEdt(() -> {
            previous = UIManager.getLookAndFeel();
            try {
                UIManager.setLookAndFeel(new SoftDarkLaf());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
    }

    @AfterEach
    void restoreTheme() {
        onEdt(() -> {
            try {
                UIManager.setLookAndFeel(previous);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
    }

    // 환경 · /home/me · a 를 편다. 트리는 HistoryChanged 대신 테스트가 refresh 로 다시 그린다
    private SidebarPanel panel() {
        return onEdt(() -> {
            SidebarPanel created = new SidebarPanel(
                    new HistoryTreeQuery(state), new HistoryManager(state), Runnable::run, interactions);
            created.clock(InstantSource.fixed(NOW), SEOUL);
            created.refresh();
            created.tree().expandPath(pathOf(created.tree(), "/home/me/a"));
            return created;
        });
    }

    private ConversationLabel labelOf(PastConversation c) {
        return state.snapshot().history().conversationLabels().of(c.key());
    }

    @Test
    @DisplayName("/rename 이름이 있으면 트리에 그 이름이, 없으면 첫 메시지 요약이 보인다")
    void showsRenameOrSummary() {
        // given / when
        SidebarPanel panel = panel();
        List<String> rows = onEdt(() -> visibleRows(panel.tree()));

        // then
        assertThat(rows).contains("첫 메시지", "붙인 이름").doesNotContain("둘째 메시지");
    }

    @Test
    @DisplayName("대화 메뉴는 요약 복사 · 이름 바꾸기… · 보관이다")
    void conversationMenu() {
        // given
        SidebarPanel panel = panel();

        // when
        List<String> labels = onEdt(() -> menuLabels(item(panel.tree(), "첫 메시지")));

        // then
        assertThat(labels).containsExactly("요약 복사", "이름 바꾸기…", "보관");
    }

    @Test
    @DisplayName("이름 바꾸기: 입력칸은 비어 있고(이름 없음), '로그인 버그' 로 바꾸면 트리에 보이고 이력에 남는다")
    void renameShowsNewName() {
        // given
        SidebarPanel panel = panel();
        interactions.nameAnswer = Optional.of(Optional.of("  로그인 버그 "));

        // when
        List<String> rows = onEdt(() -> {
            panel.perform(MenuAction.RENAME_CONVERSATION, item(panel.tree(), "첫 메시지"));
            panel.refresh();
            return visibleRows(panel.tree());
        });

        // then
        assertThat(interactions.offered).containsExactly(Optional.empty());
        assertThat(rows).contains("로그인 버그").doesNotContain("첫 메시지");
        assertThat(labelOf(FIRST).name().orElseThrow().value()).isEqualTo("로그인 버그");
    }

    @Test
    @DisplayName("/rename 이름이 있는 대화는 그 이름을 입력칸에 먼저 보이고, 그대로 확인하면 Tanager 이름을 저장하지 않는다")
    void renameOffersCustomTitle() {
        // given
        SidebarPanel panel = panel();
        interactions.nameAnswer = Optional.of(Optional.of("붙인 이름"));

        // when
        onEdt(() -> {
            panel.perform(MenuAction.RENAME_CONVERSATION, item(panel.tree(), "붙인 이름"));
            return null;
        });

        // then
        assertThat(interactions.offered).containsExactly(Optional.of("붙인 이름"));
        assertThat(labelOf(RENAMED)).isEqualTo(ConversationLabel.NONE);
    }

    @Test
    @DisplayName("Tanager 이름을 비우면 /rename 이름으로 돌아간다. 취소하면 그대로다")
    void clearingNameFallsBack() {
        // given
        SidebarPanel panel = panel();
        interactions.nameAnswer = Optional.of(Optional.of("내 이름"));
        onEdt(() -> {
            panel.perform(MenuAction.RENAME_CONVERSATION, item(panel.tree(), "붙인 이름"));
            panel.refresh();
            return null;
        });

        // when — 취소 한 번, 비우기 한 번
        interactions.nameAnswer = Optional.empty();
        List<String> afterCancel = onEdt(() -> {
            panel.perform(MenuAction.RENAME_CONVERSATION, item(panel.tree(), "내 이름"));
            panel.refresh();
            return visibleRows(panel.tree());
        });
        interactions.nameAnswer = Optional.of(Optional.empty());
        List<String> afterClear = onEdt(() -> {
            panel.perform(MenuAction.RENAME_CONVERSATION, item(panel.tree(), "내 이름"));
            panel.refresh();
            return visibleRows(panel.tree());
        });

        // then
        assertThat(interactions.offered).endsWith(Optional.of("내 이름"));
        assertThat(afterCancel).contains("내 이름");
        assertThat(afterClear).contains("붙인 이름").doesNotContain("내 이름");
    }

    @Test
    @DisplayName("F2 는 고른 대화의 이름 바꾸기를 연다")
    void f2Renames() {
        // given
        SidebarPanel panel = panel();
        interactions.nameAnswer = Optional.of(Optional.of("키로 바꾼 이름"));

        // when
        List<String> rows = onEdt(() -> {
            JTree tree = panel.tree();
            tree.setSelectionPath(pathOf(tree, "첫 메시지"));
            Object name = tree.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("F2"));
            tree.getActionMap().get(name).actionPerformed(null);
            panel.refresh();
            return visibleRows(tree);
        });

        // then
        assertThat(rows).contains("키로 바꾼 이름");
    }

    @Test
    @DisplayName("보관하면 트리와 폴더의 대화 수에서 빠지고, 폴더 메뉴에 '보관한 대화 보기 (1)' 이 생긴다")
    void archiveHides() {
        // given
        SidebarPanel panel = panel();

        // when
        List<String> rows = onEdt(() -> {
            panel.perform(MenuAction.ARCHIVE, item(panel.tree(), "첫 메시지"));
            panel.refresh();
            return visibleRows(panel.tree());
        });
        SidebarItem folder = onEdt(() -> item(panel.tree(), "/home/me/a"));

        // then
        assertThat(rows).doesNotContain("첫 메시지").contains("붙인 이름");
        assertThat(folder.decoration()).isEqualTo(new SidebarItem.Decoration.ClaudeUse(1));
        assertThat(menuLabels(folder)).endsWith("보관한 대화 보기 (1)");
        assertThat(labelOf(FIRST).archived()).isTrue();
    }

    @Test
    @DisplayName("보관한 대화 보기를 켜면 흐린 줄로 보이고, 꺼내면 다시 평소 줄이 되며 메뉴는 감추기로 남는다")
    void showArchivedAndRestore() {
        // given
        SidebarPanel panel = panel();
        onEdt(() -> {
            panel.perform(MenuAction.ARCHIVE, item(panel.tree(), "첫 메시지"));
            panel.refresh();
            return null;
        });

        // when
        SidebarItem shown = onEdt(() -> {
            panel.perform(MenuAction.TOGGLE_ARCHIVED, item(panel.tree(), "/home/me/a"));
            return item(panel.tree(), "첫 메시지");
        });
        List<String> archivedMenu = menuLabels(shown);
        SidebarItem restored = onEdt(() -> {
            panel.perform(MenuAction.UNARCHIVE, item(panel.tree(), "첫 메시지"));
            panel.refresh();
            return item(panel.tree(), "첫 메시지");
        });
        List<String> folderMenu = onEdt(() -> menuLabels(item(panel.tree(), "/home/me/a")));

        // then
        assertThat(shown.hidden()).isTrue();
        assertThat(archivedMenu).contains("보관에서 꺼내기").doesNotContain("보관");
        assertThat(restored.hidden()).isFalse();
        assertThat(folderMenu).endsWith("보관한 대화 감추기");
        assertThat(labelOf(FIRST)).isEqualTo(ConversationLabel.NONE);
    }

    @Test
    @DisplayName("보관한 대화가 Tanager 창에서 실행 중이면 흐린 줄 + 초록 점으로 보이고, 끝나면 다시 숨는다")
    void runningArchivedVisible() {
        // given
        SidebarPanel panel = panel();
        onEdt(() -> {
            panel.perform(MenuAction.ARCHIVE, item(panel.tree(), "첫 메시지"));
            return null;
        });

        // when
        state.submit(new RunningConversationsChecked(Set.of(FIRST.ref())));
        SidebarItem running = onEdt(() -> {
            panel.refresh();
            return item(panel.tree(), "첫 메시지");
        });
        state.submit(new RunningConversationsChecked(Set.of()));
        List<String> after = onEdt(() -> {
            panel.refresh();
            return visibleRows(panel.tree());
        });

        // then
        assertThat(running.hidden()).isTrue();
        assertThat(((SidebarItem.Decoration.Dated) running.decoration()).running())
                .isTrue();
        assertThat(running.tooltip().orElseThrow()).contains(Msg.SIDEBAR_CONVERSATION_ARCHIVED.text());
        assertThat(after).doesNotContain("첫 메시지");
    }

    @Test
    @DisplayName("70자 /rename 이름을 입력칸 그대로 확인하면 거절 없이 Tanager 이름을 두지 않는다")
    void longRenameTitleUnchanged() {
        // given
        String longName = "가".repeat(70);
        PastConversation c3 = new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId("c3"), A, Optional.of("셋째"), T0, Optional.of(longName));
        state = new StateActor(
                state.snapshot().withConversations(Map.of(ORIGIN, List.of(FIRST, RENAMED, c3))), Runnable::run);
        SidebarPanel panel = panel();
        interactions.nameAnswer = Optional.of(Optional.of(longName));

        // when
        List<String> rows = onEdt(() -> {
            panel.perform(MenuAction.RENAME_CONVERSATION, item(panel.tree(), longName));
            panel.refresh();
            return visibleRows(panel.tree());
        });

        // then
        assertThat(interactions.offered).containsExactly(Optional.of(longName));
        assertThat(labelOf(c3)).isEqualTo(ConversationLabel.NONE);
        assertThat(rows).contains(longName);
    }

    @Test
    @DisplayName("이름이 붙은 대화의 툴팁에는 원래 첫 메시지 요약도 한 줄 보인다. 이름이 없으면 그 줄이 없다")
    void tooltipKeepsFirstMessage() {
        // given
        SidebarPanel panel = panel();

        // when
        String renamed = onEdt(() -> item(panel.tree(), "붙인 이름").tooltip().orElseThrow());
        String plain = onEdt(() -> item(panel.tree(), "첫 메시지").tooltip().orElseThrow());

        // then
        assertThat(renamed).contains("붙인 이름").contains(Msg.SIDEBAR_CONVERSATION_FIRST_MESSAGE.text("둘째 메시지"));
        assertThat(plain).doesNotContain(Msg.SIDEBAR_CONVERSATION_FIRST_MESSAGE.text("첫 메시지"));
    }

    @Test
    @DisplayName("폴더에서 F2 는 별칭 입력을 연다")
    void f2OnFolderEditsAlias() {
        // given
        SidebarPanel panel = panel();
        interactions.aliasAnswer = Optional.of(Optional.of("알파"));

        // when
        onEdt(() -> {
            JTree tree = panel.tree();
            tree.setSelectionPath(pathOf(tree, "/home/me/a"));
            Object name = tree.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("F2"));
            tree.getActionMap().get(name).actionPerformed(null);
            return null;
        });

        // then
        assertThat(interactions.offered).isEmpty();
        assertThat(state.snapshot()
                        .history()
                        .entries()
                        .get(A)
                        .alias()
                        .orElseThrow()
                        .value())
                .isEqualTo("알파");
    }

    @Test
    @DisplayName("보관 · 이름 · 실행 중 · 입력 대기(#375)가 한 줄에 함께 그려진다 — 흐린 글자에 이름, 초록 점과 경고색 점")
    void archivedNamedAwaitingRow() {
        // given
        SidebarPanel panel = panel();
        interactions.nameAnswer = Optional.of(Optional.of("붙인 Tanager 이름"));
        onEdt(() -> {
            panel.perform(MenuAction.RENAME_CONVERSATION, item(panel.tree(), "첫 메시지"));
            panel.perform(MenuAction.ARCHIVE, item(panel.tree(), "첫 메시지"));
            return null;
        });
        state.submit(new RunningConversationsChecked(Set.of(FIRST.ref())));

        // when
        ConversationLine line = onEdt(() -> {
            panel.refresh();
            panel.awaitingConversations(Set.of(FIRST.ref()));
            JTree tree = panel.tree();
            TreePath path = pathOf(tree, "붙인 Tanager 이름");
            java.awt.Component c = tree.getCellRenderer()
                    .getTreeCellRendererComponent(
                            tree, path.getLastPathComponent(), false, false, true, tree.getRowForPath(path), false);
            ConversationLine drawn = (ConversationLine) c;
            drawn.setSize(320, 24);
            return drawn;
        });

        // then
        assertThat(line.getForeground()).isEqualTo(ThemeColors.get(ColorToken.MUTED));
        assertThat(pixel(line, line.runningDot())).isEqualTo(rgb(ColorToken.OK));
        assertThat(pixel(line, line.awaitingDot())).isEqualTo(rgb(ColorToken.WARN));
    }

    private static int pixel(ConversationLine line, java.awt.Point at) {
        java.awt.image.BufferedImage image =
                new java.awt.image.BufferedImage(320, 24, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        line.paint(g);
        g.dispose();
        return image.getRGB(at.x, at.y) & 0xFFFFFF;
    }

    private static int rgb(ColorToken token) {
        return ThemeColors.get(token).getRGB() & 0xFFFFFF;
    }

    /** 이름 · 별칭 입력 대답을 정해 두고, 이름 입력칸에 처음 보인 값을 적는다. */
    private static final class Answers implements SidebarInteractions {
        Optional<Optional<String>> nameAnswer = Optional.empty();
        Optional<Optional<String>> aliasAnswer = Optional.empty();
        final List<Optional<String>> offered = new ArrayList<>();

        @Override
        public void copy(String text) {}

        @Override
        public boolean confirmForget(String label) {
            return false;
        }

        @Override
        public Optional<Optional<String>> editAlias(Optional<String> current) {
            return aliasAnswer;
        }

        @Override
        public Optional<Optional<String>> editConversationName(Optional<String> current) {
            offered.add(current);
            return nameAnswer;
        }
    }
}
