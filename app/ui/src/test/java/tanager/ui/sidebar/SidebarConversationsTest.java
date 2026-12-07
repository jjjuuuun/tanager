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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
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
import tanager.application.port.in.ConversationReads;
import tanager.application.port.in.ManageHistoryUseCase;
import tanager.application.port.in.QueryHistoryTreeUseCase;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationKey;
import tanager.domain.history.ConversationLabel;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.DirectoryTree;
import tanager.domain.history.HistoryError;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.TreeQuery;
import tanager.domain.history.VisitSource;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ConversationScope;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Loading;
import tanager.ui.motion.ManualDelay;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.ThemeColors;

/** 사이드바의 이전 대화 — 폴더 바로 아래의 대화 줄 · 초록 점 · 더 보기 · 이어서 하기(FR-TK-09, #219 · #322). */
class SidebarConversationsTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    // 서울 2026-11-30 10:00
    private static final Instant NOW = Instant.parse("2026-11-30T01:00:00Z");
    private static final Instant T0 = Instant.parse("2026-11-27T00:00:00Z");
    private static final WorkspacePath A = wsl("/home/me/a");
    private static final WorkspacePath B = wsl("/home/me/b");

    private final AtomicReference<WorkHistory> history = new AtomicReference<>();
    private final AtomicReference<List<PastConversation>> talks = new AtomicReference<>(List.of());
    private final AtomicReference<Set<ConversationRef>> running = new AtomicReference<>(Set.of());
    private final List<Map<WorkspacePath, Integer>> asked = new ArrayList<>();
    // HistoryTreeQuery 와 같은 규칙: 평소에는 20개 + 폴더별 보일 수, 검색 중에는 맞은 대화를 모두
    private final QueryHistoryTreeUseCase query = (text, showHidden, shown, showArchived) -> {
        asked.add(shown);
        boolean searching = !text.isBlank();
        return DirectoryTree.project(
                history.get(),
                talks.get(),
                new TreeQuery(
                        text,
                        showHidden,
                        List.of(UBUNTU),
                        searching ? Integer.MAX_VALUE : TreeQuery.DEFAULT_CONVERSATIONS_PER_FOLDER,
                        Set.of(),
                        searching ? Map.of() : shown,
                        showArchived),
                Set.of(),
                running.get());
    };
    private final Copies interactions = new Copies();
    private final RecordingConversations conversations = new RecordingConversations();
    private LookAndFeel previous;

    private static WorkspacePath wsl(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private static <T> T onEdt(Supplier<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> result.set(action.get()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return result.get();
    }

    // a 는 셸과 Claude Code 가 같이 쓴 폴더, b 는 셸만
    private static WorkHistory claudeHistory(WorkspacePath... more) {
        List<VisitedDirectory> entries = new ArrayList<>();
        entries.add(new VisitedDirectory(
                A, T0, T0, 1, false, Optional.empty(), false, Set.of(VisitSource.SHELL, VisitSource.CLAUDE_CODE)));
        entries.add(new VisitedDirectory(B, T0, T0, 1, false, Optional.empty(), false));
        for (WorkspacePath path : more) {
            entries.add(new VisitedDirectory(path, T0, T0, 1, false, Optional.empty(), false));
        }
        return WorkHistory.restore(entries, HistoryPolicy.DEFAULT);
    }

    private static PastConversation talk(String id, int minutes, Optional<String> title) {
        return new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId(id), A, title, T0.plusSeconds(60L * minutes));
    }

    private static PastConversation talkAt(String id, Instant at, String title) {
        return new PastConversation(VisitSource.CLAUDE_CODE, new ConversationId(id), A, Optional.of(title), at);
    }

    private static List<PastConversation> many(int count) {
        List<PastConversation> out = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            out.add(talk("c" + i, i, Optional.of("대화 " + i)));
        }
        return out;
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

    private static void click(JTree tree, TreePath path, int count) {
        java.awt.Rectangle bounds = tree.getPathBounds(path);
        tree.dispatchEvent(new java.awt.event.MouseEvent(
                tree,
                java.awt.event.MouseEvent.MOUSE_CLICKED,
                0,
                0,
                bounds.x + 2,
                bounds.y + 2,
                count,
                false,
                java.awt.event.MouseEvent.BUTTON1));
    }

    private static void enter(JTree tree) {
        Object name = tree.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("ENTER"));
        tree.getActionMap().get(name).actionPerformed(null);
    }

    // 환경 · /home/me · a 를 펴서 a 의 대화와 b 가 보이게 한다
    private SidebarPanel panel() {
        return onEdt(() -> {
            SidebarPanel created = new SidebarPanel(query, new NoManage(), Runnable::run, interactions);
            created.clock(InstantSource.fixed(NOW), SEOUL);
            created.conversations(conversations);
            created.refresh();
            created.tree().expandPath(pathOf(created.tree(), "/home/me"));
            created.tree().expandPath(pathOf(created.tree(), "a"));
            return created;
        });
    }

    // ---- 대화를 처음 읽는 중 표시(#387) ----

    private static final Motion ON = new Motion(java.time.Duration.ofMillis(180), true);
    private static final Motion OFF = new Motion(java.time.Duration.ofMillis(180), false);
    private final ManualDelay delay = new ManualDelay();
    private final AtomicReference<Instant> now = new AtomicReference<>(NOW);

    private static ConversationReads readingUbuntu(Instant since) {
        return new ConversationReads(Map.of(new ImportOrigin(VisitSource.CLAUDE_CODE, UBUNTU), since));
    }

    private SidebarPanel loadingPanel(Motion motion) {
        return onEdt(() -> {
            SidebarPanel created = new SidebarPanel(query, new NoManage(), Runnable::run, interactions);
            created.clock(now::get, SEOUL);
            created.loading(() -> motion, delay);
            created.refresh();
            created.tree().expandPath(pathOf(created.tree(), "/home/me"));
            return created;
        });
    }

    @BeforeEach
    void installTheme() {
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

    @Test
    @DisplayName("가져온 폴더 a(대화 3개): a 줄에 Claude 사용 표시(대화 수), 바로 아래에 최근 순 대화 · 절대 날짜 — 묶음 줄은 없다(#322)")
    void folderShowsRecentConversations() {
        // given: 오늘(서울 11-30) 09:00 · 11-27 · 2025-11-27
        history.set(claudeHistory());
        talks.set(List.of(
                talkAt("old", Instant.parse("2025-11-27T03:00:00Z"), "작년 대화"),
                talkAt("mid", T0, "며칠 전 대화"),
                talkAt("new", Instant.parse("2026-11-30T00:00:00Z"), "오늘 대화")));
        SidebarPanel panel = panel();

        // when
        List<String> rows = onEdt(() -> visibleRows(panel.tree()));

        // then
        assertThat(rows).containsExactly("WSL · Ubuntu", "/home/me", "a", "오늘 대화", "며칠 전 대화", "작년 대화", "b");
        assertThat(onEdt(() -> item(panel.tree(), "a").decoration()))
                .isEqualTo(new SidebarItem.Decoration.ClaudeUse(3));
        assertThat(onEdt(() -> item(panel.tree(), "b").decoration())).isEqualTo(new SidebarItem.Decoration.None());
        assertThat(onEdt(() -> List.of(
                        item(panel.tree(), "오늘 대화").decoration(),
                        item(panel.tree(), "며칠 전 대화").decoration(),
                        item(panel.tree(), "작년 대화").decoration())))
                .containsExactly(
                        new SidebarItem.Decoration.Dated("09:00", Optional.empty(), false),
                        new SidebarItem.Decoration.Dated("11.27", Optional.empty(), false),
                        new SidebarItem.Decoration.Dated("25.11.27", Optional.empty(), false));
    }

    @Test
    @DisplayName("실행 중인 대화 줄에만 초록 점이 있고, 끝나면 사라진다 — 선택은 그대로다(#322)")
    void onlyRunningConversationHasDot() {
        // given
        history.set(claudeHistory());
        talks.set(List.of(talk("c1", 1, Optional.of("로그인 고치기")), talk("c2", 2, Optional.of("문서 정리"))));
        running.set(Set.of(new ConversationRef(VisitSource.CLAUDE_CODE, new ConversationId("c1"))));
        SidebarPanel panel = panel();

        // when
        List<Boolean> before = onEdt(() -> dots(panel.tree()));
        List<Boolean> painted =
                onEdt(() -> List.of(paintsDot(panel.tree(), "로그인 고치기"), paintsDot(panel.tree(), "문서 정리")));
        running.set(Set.of());
        List<Boolean> after = onEdt(() -> {
            panel.tree().setSelectionPath(pathOf(panel.tree(), "로그인 고치기"));
            panel.refresh();
            return dots(panel.tree());
        });

        // then: 최근 순이라 문서 정리 · 로그인 고치기
        assertThat(before).containsExactly(false, true);
        assertThat(painted).containsExactly(true, false);
        assertThat(after).containsExactly(false, false);
        assertThat(onEdt(() ->
                        panel.tree().getSelectionPath().getLastPathComponent().toString()))
                .isEqualTo("로그인 고치기");
    }

    private static List<Boolean> dots(JTree tree) {
        List<Boolean> dots = new ArrayList<>();
        for (int i = 0; i < tree.getRowCount(); i++) {
            if (itemAt(tree, i).decoration() instanceof SidebarItem.Decoration.Dated dated) {
                dots.add(dated.running());
            }
        }
        return dots;
    }

    // 그 줄을 그린 그림에 ok 색이 있는가
    private static boolean paintsDot(JTree tree, String label) {
        java.awt.Component row = tree.getCellRenderer()
                .getTreeCellRendererComponent(
                        tree, pathOf(tree, label).getLastPathComponent(), false, false, true, 0, false);
        row.setSize(260, 26);
        java.awt.image.BufferedImage image =
                new java.awt.image.BufferedImage(260, 26, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        row.paint(g);
        g.dispose();
        int ok = ThemeColors.get(ColorToken.OK).getRGB() & 0xFFFFFF;
        for (int x = 0; x < 20; x++) {
            if ((image.getRGB(x, 13) & 0xFFFFFF) == ok) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("대화 25개: 20개 + '더 보기 · 5' → 누르면 25개, 이력이 바뀌어 다시 그려도 펼친 채다")
    void moreRowPagesAndSurvivesRefresh() {
        // given
        history.set(claudeHistory());
        talks.set(many(25));
        SidebarPanel panel = panel();
        String more = Msg.SIDEBAR_CONVERSATIONS_MORE.text(5);
        assertThat(onEdt(() -> visibleRows(panel.tree()))).contains(more).doesNotContain("대화 5");

        // when
        onEdt(() -> {
            click(panel.tree(), pathOf(panel.tree(), more), 1);
            return null;
        });
        List<String> after = onEdt(() -> visibleRows(panel.tree()));
        history.set(claudeHistory(wsl("/home/me/c")));
        List<String> redrawn = onEdt(() -> {
            panel.refresh();
            return visibleRows(panel.tree());
        });

        // then
        assertThat(after).contains("대화 1", "대화 25").doesNotContain(more);
        assertThat(asked.getLast()).containsEntry(A, 40);
        assertThat(redrawn).contains("대화 1", "대화 25", "c").doesNotContain(more);
    }

    @Test
    @DisplayName("대화를 더블클릭하거나 Enter 를 누르면 resume(c, empty) 가 한 번씩 불린다")
    void doubleClickAndEnterResume() {
        // given
        history.set(claudeHistory());
        talks.set(List.of(talk("c1", 1, Optional.of("로그인 고치기"))));
        SidebarPanel panel = panel();

        // when
        onEdt(() -> {
            JTree tree = panel.tree();
            TreePath row = pathOf(tree, "로그인 고치기");
            tree.setSelectionPath(row);
            click(tree, row, 2);
            enter(tree);
            return null;
        });

        // then
        assertThat(conversations.calls).containsExactly("resume c1 -", "resume c1 -");
    }

    @Test
    @DisplayName("대화 메뉴 '이어서 하기 ▸ 새 탭' 은 resume(c, NEW_TAB), 오른쪽 · 아래도 그 자리로 부른다")
    void resumeSubmenuPlacements() {
        // given
        history.set(claudeHistory());
        talks.set(List.of(talk("c1", 1, Optional.of("로그인 고치기"))));
        SidebarPanel panel = panel();

        // when
        onEdt(() -> {
            JTree tree = panel.tree();
            SidebarItem row = item(tree, "로그인 고치기");
            panel.open(new MenuItem(MenuAction.OPEN_NEW_TAB, "새 탭", true), row);
            panel.open(new MenuItem(MenuAction.OPEN_RIGHT, "오른쪽", true), row);
            panel.open(new MenuItem(MenuAction.OPEN_DOWN, "아래", true), row);
            return null;
        });

        // then
        assertThat(conversations.calls).containsExactly("resume c1 NEW_TAB", "resume c1 RIGHT", "resume c1 DOWN");
    }

    @Test
    @DisplayName("폴더 메뉴 '여기서 claude --continue' 는 continueLatest(a, claude-code, empty) 를 부른다")
    void continueFromFolder() {
        // given
        history.set(claudeHistory());
        talks.set(List.of(talk("c1", 1, Optional.of("로그인 고치기"))));
        SidebarPanel panel = panel();
        MenuItem cont = new MenuItem(MenuAction.CONTINUE_HERE, Msg.MENU_CONTINUE_HERE.text(), true);

        // when
        onEdt(() -> {
            panel.open(cont, item(panel.tree(), "a"));
            panel.open(cont, item(panel.tree(), "b"));
            return null;
        });

        // then: b 는 claude-code 출처가 없어 메뉴에 없다 — 불려도 아무것도 하지 않는다
        assertThat(conversations.calls).containsExactly("continue /home/me/a claude-code -");
    }

    @Test
    @DisplayName("요약이 없는 대화는 '(제목 없음)' 이고, 요약 복사는 요약을 클립보드에 넣는다")
    void untitledAndCopySummary() {
        // given
        history.set(claudeHistory());
        talks.set(List.of(talk("c1", 1, Optional.empty()), talk("c2", 2, Optional.of("로그인 고치기"))));
        SidebarPanel panel = panel();

        // when
        List<String> rows = onEdt(() -> {
            JTree tree = panel.tree();
            panel.perform(MenuAction.COPY_SUMMARY, item(tree, "로그인 고치기"));
            panel.perform(MenuAction.COPY_SUMMARY, item(tree, Msg.SIDEBAR_CONVERSATION_UNTITLED.text()));
            return visibleRows(tree);
        });

        // then
        assertThat(rows).contains("(제목 없음)", "로그인 고치기");
        assertThat(interactions.copied).containsExactly("로그인 고치기");
    }

    @Test
    @DisplayName("검색어가 요약에만 맞으면 폴더 아래에 맞은 대화만 보이고 강조되며 '결과 없음' 이 뜨지 않는다")
    void searchRevealsMatchingConversation() {
        // given
        history.set(claudeHistory());
        talks.set(List.of(
                talk("c1", 1, Optional.of("빌드 캐시")),
                talk("c2", 2, Optional.of("로그인 화면 고치기")),
                talk("c3", 3, Optional.of("문서 정리"))));
        SidebarPanel panel = panel();

        // when
        List<String> rows = onEdt(() -> {
            panel.searchField().setText("로그인");
            panel.refresh();
            return visibleRows(panel.tree());
        });

        // then: 거른 뒤 압축을 다시 계산해 /home/me/a 가 한 줄이 된다(DirectoryTree 규칙)
        assertThat(rows).containsExactly("WSL · Ubuntu", "/home/me/a", "로그인 화면 고치기");
        SidebarItem hit = onEdt(() -> item(panel.tree(), "로그인 화면 고치기"));
        assertThat(hit.matched()).isTrue();
        assertThat(hit.decoration())
                .isEqualTo(new SidebarItem.Decoration.Dated(
                        "11.27", Optional.of(new ConversationText.Highlight(0, 3)), false));
        assertThat(onEdt(() -> panel.emptyState().isVisible())).isFalse();
    }

    @Test
    @DisplayName("대화를 고르면 그 폴더와 대화 ID 를 알린다(#353)")
    void selectingConversationTellsFolderAndId() {
        // given
        history.set(claudeHistory());
        talks.set(List.of(talk("c1", 1, Optional.of("로그인 고치기"))));
        SidebarPanel panel = panel();
        List<ConversationScope> targets = new ArrayList<>();

        // when
        onEdt(() -> {
            panel.onSelect(targets::add);
            JTree tree = panel.tree();
            tree.setSelectionPath(pathOf(tree, "로그인 고치기"));
            return null;
        });

        // then
        assertThat(targets).containsExactly(new ConversationScope(A, Optional.of(new ConversationId("c1"))));
    }

    @Test
    @DisplayName("importClaudeProjects=false 로 대화가 빠지면 대화 줄이 사라지고 Claude 사용 표시는 남는다")
    void importOffKeepsClaudeMark() {
        // given
        history.set(claudeHistory());
        talks.set(many(3));
        SidebarPanel panel = panel();

        // when: 설정을 끄면 가져온 대화가 상태에서 빠진다(이력 출처는 그대로)
        talks.set(List.of());
        List<String> rows = onEdt(() -> {
            panel.refresh();
            return visibleRows(panel.tree());
        });

        // then
        assertThat(rows).containsExactly("WSL · Ubuntu", "/home/me", "a", "b");
        assertThat(onEdt(() -> item(panel.tree(), "a").decoration()))
                .isEqualTo(new SidebarItem.Decoration.ClaudeUse(0));
    }

    @Test
    @DisplayName("대화 노드는 끌어다 놓기 대상이 아니다 — 끌어도 내보내는 것이 없다(FR-LAY-13)")
    void conversationsAreNotDraggable() {
        // given
        history.set(claudeHistory());
        talks.set(List.of(talk("c1", 1, Optional.of("로그인 고치기"))));
        SidebarPanel panel = panel();

        // when
        List<Boolean> exported = onEdt(() -> {
            JTree tree = panel.tree();
            FolderDragSource source = (FolderDragSource) tree.getTransferHandler();
            List<Boolean> out = new ArrayList<>();
            for (String label : List.of("로그인 고치기")) {
                tree.setSelectionPath(pathOf(tree, label));
                out.add(source.exported(tree).isPresent());
            }
            return out;
        });

        // then
        assertThat(exported).containsExactly(false);
    }

    @Test
    @DisplayName("대화를 처음 읽는 환경이면 그 환경 줄과 Claude 폴더 줄에 준비 중 표시가 돌고(셸만 쓴 폴더는 없다), 다 읽으면 대화 수로 바뀐다(#387)")
    void firstReadShowsLoadingThenCount() {
        // given
        history.set(claudeHistory());
        SidebarPanel panel = loadingPanel(ON);

        // when
        onEdt(() -> {
            panel.conversationReads(readingUbuntu(NOW));
            return null;
        });

        // then
        SidebarItem.Decoration reading =
                new SidebarItem.Decoration.Pending(new Loading.Look(Loading.Stage.READING, true));
        assertThat(onEdt(() -> item(panel.tree(), "a").decoration())).isEqualTo(reading);
        assertThat(onEdt(() -> item(panel.tree(), "WSL · Ubuntu").decoration())).isEqualTo(reading);
        assertThat(onEdt(() -> item(panel.tree(), "b").decoration())).isEqualTo(new SidebarItem.Decoration.None());
        assertThat(onEdt(() -> item(panel.tree(), "a").tooltip().orElseThrow()))
                .startsWith("/home/me/a")
                .endsWith(Msg.SIDEBAR_LOADING_TIP.text("x").substring(1));
        assertThat(onEdt(() -> item(panel.tree(), "WSL · Ubuntu").tooltip()))
                .contains(Msg.SIDEBAR_LOADING_TIP.text("WSL · Ubuntu"));
        assertThat(onEdt(panel::loadingTurning)).isTrue();

        // when
        talks.set(List.of(talk("c1", 1, Optional.of("로그인 고치기")), talk("c2", 2, Optional.of("문서 정리"))));
        onEdt(() -> {
            panel.conversationReads(ConversationReads.NONE);
            return null;
        });

        // then
        assertThat(onEdt(() -> item(panel.tree(), "a").decoration()))
                .isEqualTo(new SidebarItem.Decoration.ClaudeUse(2));
        assertThat(onEdt(() -> item(panel.tree(), "WSL · Ubuntu").decoration()))
                .isEqualTo(new SidebarItem.Decoration.None());
        assertThat(onEdt(panel::loadingTurning)).isFalse();
    }

    @Test
    @DisplayName("10초가 지나면 다시 그려 '아직 읽는 중'으로 바꾼다(#387)")
    void slowReadIsMarkedAfterTenSeconds() {
        // given
        history.set(claudeHistory());
        SidebarPanel panel = loadingPanel(ON);
        onEdt(() -> {
            panel.conversationReads(readingUbuntu(NOW.minusSeconds(4)));
            return null;
        });

        // when
        now.set(NOW.plusSeconds(6));
        onEdt(() -> {
            delay.advance(java.time.Duration.ofSeconds(6));
            return null;
        });

        // then
        assertThat(onEdt(() -> item(panel.tree(), "a").decoration()))
                .isEqualTo(new SidebarItem.Decoration.Pending(new Loading.Look(Loading.Stage.SLOW, true)));
        assertThat(onEdt(() -> item(panel.tree(), "a").tooltip().orElseThrow()))
                .startsWith("/home/me/a")
                .endsWith(Msg.SIDEBAR_LOADING_SLOW_TIP.text("x").substring(1));
    }

    @Test
    @DisplayName("애니메이션을 끄면 준비 중 표시는 돌지 않고 글자만 그린다(#387)")
    void reducedMotionDrawsTextOnly() {
        // given
        history.set(claudeHistory());
        SidebarPanel panel = loadingPanel(OFF);

        // when
        onEdt(() -> {
            panel.conversationReads(readingUbuntu(NOW));
            return null;
        });

        // then
        assertThat(onEdt(() -> item(panel.tree(), "a").decoration()))
                .isEqualTo(new SidebarItem.Decoration.Pending(new Loading.Look(Loading.Stage.READING, false)));
        assertThat(onEdt(() -> drawnLoading(panel.tree(), "a"))).contains(Msg.SIDEBAR_LOADING.text());
        assertThat(onEdt(() -> drawnLoading(panel.tree(), "WSL · Ubuntu"))).contains(Msg.SIDEBAR_LOADING.text());
        assertThat(onEdt(panel::loadingTurning)).isFalse();
    }

    @Test
    @DisplayName("애니메이션이 켜져 있으면 준비 중 표시는 글자 없이 도는 모양이다(#387)")
    void motionDrawsSpinner() {
        // given
        history.set(claudeHistory());
        SidebarPanel panel = loadingPanel(ON);

        // when
        onEdt(() -> {
            panel.conversationReads(readingUbuntu(NOW));
            return null;
        });

        // then
        assertThat(onEdt(() -> drawnLoading(panel.tree(), "a"))).contains("");
        assertThat(onEdt(panel::loadingTurning)).isTrue();
    }

    @Test
    @DisplayName("한 읽기가 끝나자마자 다른 환경의 읽기가 시작돼도 원호는 계속 돈다(#387)")
    void nextReadKeepsTurning() {
        // given
        history.set(claudeHistory());
        SidebarPanel panel = loadingPanel(ON);
        onEdt(() -> {
            panel.conversationReads(readingUbuntu(NOW));
            return null;
        });

        // when
        onEdt(() -> {
            panel.conversationReads(ConversationReads.NONE);
            panel.conversationReads(readingUbuntu(NOW));
            return null;
        });

        // then
        assertThat(onEdt(panel::loadingTurning)).isTrue();
    }

    @Test
    @DisplayName("원호가 돌 때 다시 그릴 줄은 준비 중 표시가 붙은 줄뿐이다 — 트리 전체가 아니다(#387)")
    void onlyPendingRowsRepaint() {
        // given
        history.set(claudeHistory());
        SidebarPanel panel = loadingPanel(ON);

        // when
        List<String> rows = onEdt(() -> {
            panel.conversationReads(readingUbuntu(NOW));
            List<String> labels = new ArrayList<>();
            for (int row : panel.pendingRows()) {
                labels.add(itemAt(panel.tree(), row).label());
            }
            return labels;
        });

        // then
        assertThat(rows).containsExactly("WSL · Ubuntu", "a");
    }

    @Test
    @DisplayName("같은 읽기를 다시 알려도 '아직 읽는 중' 타이머는 origin 마다 한 번만 건다(#387)")
    void slowTimerOncePerRead() {
        // given
        history.set(claudeHistory());
        SidebarPanel panel = loadingPanel(ON);

        // when
        onEdt(() -> {
            panel.conversationReads(readingUbuntu(NOW));
            panel.conversationReads(readingUbuntu(NOW));
            return null;
        });

        // then
        assertThat(delay.pending()).isEqualTo(1);
    }

    @Test
    @DisplayName("준비 중 줄은 화면 읽기 프로그램에 준비 중 문구를 설명으로 넘긴다 — 도는 원호는 읽지 못하므로(#387)")
    void pendingRowHasAccessibleDescription() {
        // given
        history.set(claudeHistory());
        SidebarPanel panel = loadingPanel(ON);

        // when
        List<String> described = onEdt(() -> {
            panel.conversationReads(readingUbuntu(NOW));
            return List.of(
                    String.valueOf(description(panel.tree(), "a")), String.valueOf(description(panel.tree(), "b")));
        });

        // then
        assertThat(described.get(0)).endsWith(Msg.SIDEBAR_LOADING_TIP.text("x").substring(1));
        assertThat(described.get(1))
                .doesNotContain(Msg.SIDEBAR_LOADING_TIP.text("x").substring(1));
    }

    private static String description(JTree tree, String label) {
        TreePath path = pathOf(tree, label);
        java.awt.Component drawn = tree.getCellRenderer()
                .getTreeCellRendererComponent(
                        tree, path.getLastPathComponent(), false, false, false, tree.getRowForPath(path), false);
        return drawn.getAccessibleContext().getAccessibleDescription();
    }

    // 렌더러가 그 줄에 붙인 준비 중 표시의 글자(도는 모양이면 빈 글자). 표시가 없으면 empty
    private static Optional<String> drawnLoading(JTree tree, String label) {
        TreePath path = pathOf(tree, label);
        java.awt.Component drawn = tree.getCellRenderer()
                .getTreeCellRendererComponent(
                        tree, path.getLastPathComponent(), false, false, false, tree.getRowForPath(path), false);
        if (drawn instanceof javax.swing.JLabel cell && cell.getIcon() instanceof LoadingIcon icon) {
            return Optional.of(icon.text().orElse(""));
        }
        return Optional.empty();
    }

    /** 이어서 하기 요청을 적어 둔다. */
    private static final class RecordingConversations implements SidebarConversations {
        final List<String> calls = new ArrayList<>();

        @Override
        public void resume(PastConversation conversation, Optional<OpenPlacement> placement) {
            calls.add("resume " + conversation.id().value() + " "
                    + placement.map(Enum::name).orElse("-"));
        }

        @Override
        public void continueLatest(WorkspacePath folder, VisitSource source, Optional<OpenPlacement> placement) {
            calls.add("continue " + folder.path() + " " + source.id() + " "
                    + placement.map(Enum::name).orElse("-"));
        }
    }

    private static final class Copies implements SidebarInteractions {
        final List<String> copied = new ArrayList<>();

        @Override
        public void copy(String text) {
            copied.add(text);
        }

        @Override
        public boolean confirmForget(String label) {
            return false;
        }

        @Override
        public Optional<Optional<String>> editAlias(Optional<String> current) {
            return Optional.empty();
        }

        @Override
        public Optional<Optional<String>> editConversationName(Optional<String> current) {
            return Optional.empty();
        }
    }

    private static final class NoManage implements ManageHistoryUseCase {
        private static CompletionStage<Result<VisitedDirectory, HistoryError>> never() {
            return new CompletableFuture<>();
        }

        @Override
        public CompletionStage<Result<VisitedDirectory, HistoryError>> pin(WorkspacePath path, boolean pinned) {
            return never();
        }

        @Override
        public CompletionStage<Result<VisitedDirectory, HistoryError>> alias(
                WorkspacePath path, Optional<String> alias) {
            return never();
        }

        @Override
        public CompletionStage<Result<VisitedDirectory, HistoryError>> hide(WorkspacePath path, boolean hidden) {
            return never();
        }

        @Override
        public CompletionStage<Result<VisitedDirectory, HistoryError>> forget(WorkspacePath path) {
            return never();
        }

        @Override
        public CompletionStage<Result<ConversationLabel, HistoryError>> renameConversation(
                ConversationKey key, Optional<String> name) {
            return new CompletableFuture<>();
        }

        @Override
        public CompletionStage<Result<ConversationLabel, HistoryError>> archiveConversation(
                ConversationKey key, boolean archived) {
            return new CompletableFuture<>();
        }
    }
}
