package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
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
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import tanager.domain.history.PastConversation;
import tanager.domain.history.RunningTask;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.TreeQuery;
import tanager.domain.history.VisitSource;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.SoftDarkLaf;

/** 실행 중인 대화 아래의 서브에이전트 · 백그라운드 명령 줄(#378). */
class SidebarRunningTasksTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-11-30T01:00:00Z");
    private static final Instant T0 = Instant.parse("2026-11-27T00:00:00Z");
    private static final WorkspacePath A = wsl("/home/me/a");
    private static final WorkspacePath B = wsl("/home/me/b");
    private static final ConversationId C1 = new ConversationId("c1");
    private static final ConversationRef REF1 = new ConversationRef(VisitSource.CLAUDE_CODE, C1);
    private static final RunningTask REVIEW = new RunningTask(
            RunningTask.Kind.SUBAGENT, "a1", "PR 리뷰", Optional.of("reviewer"), Optional.of(NOW.minusSeconds(90)));
    private static final RunningTask BUILD = new RunningTask(
            RunningTask.Kind.COMMAND, "b1", "전체 검사", Optional.empty(), Optional.of(NOW.minusSeconds(30)));

    private final AtomicReference<Set<ConversationRef>> running = new AtomicReference<>(Set.of(REF1));
    private final List<String> resumed = new ArrayList<>();
    private final QueryHistoryTreeUseCase query = (text, showHidden, shown, showArchived) -> DirectoryTree.project(
            history(),
            List.of(talk("c1", 2, "로그인 고치기"), talk("c2", 1, "문서 정리")),
            new TreeQuery(
                    text,
                    showHidden,
                    List.of(UBUNTU),
                    TreeQuery.DEFAULT_CONVERSATIONS_PER_FOLDER,
                    Set.of(),
                    shown,
                    showArchived),
            Set.of(),
            running.get());
    private LookAndFeel previous;

    private static WorkspacePath wsl(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private static WorkHistory history() {
        return WorkHistory.restore(
                List.of(
                        new VisitedDirectory(
                                A,
                                T0,
                                T0,
                                1,
                                false,
                                Optional.empty(),
                                false,
                                Set.of(VisitSource.SHELL, VisitSource.CLAUDE_CODE)),
                        new VisitedDirectory(B, T0, T0, 1, false, Optional.empty(), false)),
                HistoryPolicy.DEFAULT);
    }

    private static PastConversation talk(String id, int minutes, String title) {
        return new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId(id), A, Optional.of(title), T0.plusSeconds(60L * minutes));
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

    private SidebarPanel panel() {
        return onEdt(() -> {
            SidebarPanel created = new SidebarPanel(query, new NoManage(), Runnable::run);
            created.clock(InstantSource.fixed(NOW), SEOUL);
            created.conversations(new SidebarConversations() {
                @Override
                public void resume(PastConversation conversation, Optional<OpenPlacement> placement) {
                    resumed.add(conversation.id().value());
                }

                @Override
                public void continueLatest(
                        WorkspacePath folder, VisitSource source, Optional<OpenPlacement> placement) {}
            });
            created.refresh();
            created.tree().expandPath(pathOf(created.tree(), "/home/me"));
            created.tree().expandPath(pathOf(created.tree(), "a"));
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
    @DisplayName("실행 중인 대화 S 바로 아래에 S 가 돌리는 서브에이전트 · 명령 줄이 시작 순으로 보인다")
    void tasksUnderRunningConversation() {
        // given
        SidebarPanel panel = panel();

        // when
        List<String> rows = onEdt(() -> {
            panel.runningTasks(Map.of(REF1, List.of(REVIEW, BUILD)));
            return visibleRows(panel.tree());
        });

        // then
        assertThat(rows).containsExactly("WSL · Ubuntu", "/home/me", "a", "로그인 고치기", "PR 리뷰", "전체 검사", "문서 정리", "b");
        assertThat(onEdt(() -> item(panel.tree(), "PR 리뷰"))).satisfies(task -> {
            assertThat(task.kind()).isEqualTo(SidebarItem.Kind.TASK);
            assertThat(task.decoration()).isEqualTo(new SidebarItem.Decoration.Task(REVIEW));
            assertThat(task.target()).isEmpty();
        });
    }

    @Test
    @DisplayName("경과 시간 타이머는 일이 있고 창에 붙어 있을 때만 돈다 — 붙지 않음 · 붙음 · 뗌 · 다시 붙음 · 일 없음")
    void ticksOnlyWhileAttached() {
        // given
        SidebarPanel panel = panel();
        AtomicReference<Boolean> attached = new AtomicReference<>(false);

        // when
        List<Boolean> ticking = onEdt(() -> {
            List<Boolean> seen = new ArrayList<>();
            panel.attachedBy(attached::get);
            panel.runningTasks(Map.of(REF1, List.of(REVIEW)));
            seen.add(panel.ticking());
            attached.set(true);
            panel.attachmentChanged();
            seen.add(panel.ticking());
            attached.set(false);
            panel.attachmentChanged();
            seen.add(panel.ticking());
            attached.set(true);
            panel.attachmentChanged();
            seen.add(panel.ticking());
            panel.runningTasks(Map.of());
            seen.add(panel.ticking());
            return seen;
        });

        // then
        assertThat(ticking).containsExactly(false, true, false, true, false);
    }

    @Test
    @DisplayName("일이 끝나 빠진 표가 오면 그 줄이 사라진다")
    void finishedTaskDisappears() {
        // given
        SidebarPanel panel = panel();
        onEdt(() -> {
            panel.runningTasks(Map.of(REF1, List.of(REVIEW, BUILD)));
            return null;
        });

        // when
        List<String> rows = onEdt(() -> {
            panel.runningTasks(Map.of(REF1, List.of(BUILD)));
            List<String> one = visibleRows(panel.tree());
            panel.runningTasks(Map.of());
            return List.of(String.join("|", one), String.join("|", visibleRows(panel.tree())));
        });

        // then
        assertThat(rows)
                .containsExactly(
                        "WSL · Ubuntu|/home/me|a|로그인 고치기|전체 검사|문서 정리|b", "WSL · Ubuntu|/home/me|a|로그인 고치기|문서 정리|b");
    }

    @Test
    @DisplayName("실행 중이 아닌 대화 아래에는 아무것도 없다 — 같은 대화의 일이 남아 있어도")
    void nothingUnderStoppedConversation() {
        // given
        running.set(Set.of());
        SidebarPanel panel = panel();

        // when
        List<String> rows = onEdt(() -> {
            panel.runningTasks(Map.of(REF1, List.of(REVIEW)));
            return visibleRows(panel.tree());
        });

        // then
        assertThat(rows).containsExactly("WSL · Ubuntu", "/home/me", "a", "로그인 고치기", "문서 정리", "b");
    }

    @Test
    @DisplayName("일이 많으면 앞의 몇 개와 '그 밖에 N개' 줄만 보인다")
    void capsRows() {
        // given
        List<RunningTask> many = new ArrayList<>();
        for (int i = 0; i < TaskRows.SHOWN + 3; i++) {
            many.add(new RunningTask(
                    RunningTask.Kind.COMMAND,
                    "b" + i,
                    "명령 " + i,
                    Optional.empty(),
                    Optional.of(NOW.minusSeconds(100 - i))));
        }
        SidebarPanel panel = panel();

        // when
        List<String> rows = onEdt(() -> {
            panel.runningTasks(Map.of(REF1, many));
            return visibleRows(panel.tree());
        });

        // then
        assertThat(rows).contains("명령 0", "명령 " + (TaskRows.SHOWN - 1), Msg.SIDEBAR_TASK_MORE.text(3));
        assertThat(rows).doesNotContain("명령 " + TaskRows.SHOWN);
    }

    @Test
    @DisplayName("일 줄은 읽기 전용이다 — 더블클릭 · Enter 로 아무것도 열지 않는다")
    void readOnly() {
        // given
        SidebarPanel panel = panel();

        // when
        onEdt(() -> {
            panel.runningTasks(Map.of(REF1, List.of(REVIEW)));
            TreePath path = pathOf(panel.tree(), "PR 리뷰");
            panel.tree().setSelectionPath(path);
            Object name = panel.tree()
                    .getInputMap(javax.swing.JComponent.WHEN_FOCUSED)
                    .get(javax.swing.KeyStroke.getKeyStroke("ENTER"));
            panel.tree().getActionMap().get(name).actionPerformed(null);
            return null;
        });

        // then
        assertThat(resumed).isEmpty();
    }

    @Test
    @DisplayName("일 줄은 이름을 글자 그대로 그리고(HTML 로 해석하지 않는다) 오른쪽에 경과 시간을 붙인다 — 종류를 모르면 툴팁은 '서브에이전트'만")
    void rendersPlainTextAndElapsed() {
        // given
        RunningTask html = new RunningTask(
                RunningTask.Kind.SUBAGENT,
                "a2",
                "<html><b>굵게</b>",
                Optional.empty(),
                Optional.of(NOW.minusSeconds(75)));
        SidebarPanel panel = panel();

        // when
        Component row = onEdt(() -> {
            panel.runningTasks(Map.of(REF1, List.of(html)));
            JTree tree = panel.tree();
            return tree.getCellRenderer()
                    .getTreeCellRendererComponent(
                            tree, pathOf(tree, "<html><b>굵게</b>").getLastPathComponent(), false, false, true, 0, false);
        });

        // then
        assertThat(row).isInstanceOf(TaskLine.class);
        TaskLine line = (TaskLine) row;
        assertThat(line.label()).isEqualTo("<html><b>굵게</b>");
        assertThat(line.elapsed()).isEqualTo(Msg.SIDEBAR_TASK_ELAPSED_MINUTES.text(1));
        assertThat(line.getToolTipText())
                .contains(Msg.SIDEBAR_TASK_SUBAGENT_UNTYPED.text())
                .contains("&lt;b&gt;")
                .doesNotContain("<b>");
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
