package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.QueryToolDataUseCase;
import tanager.application.port.in.ToolDataReport;
import tanager.application.port.out.Subscription;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.ToolDataPart;
import tanager.domain.toolkit.ToolDataPart.Kind;
import tanager.ui.motion.Motion;
import tanager.ui.theme.SoftDarkLaf;

/** Claude 데이터 화면(FR-TK-13, #330). */
class DataNodesTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");
    private static final ZoneId UTC = ZoneId.of("UTC");

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private static ToolDataReport.Entry entry(Kind kind, String folder, String project, String id, long kb) {
        return new ToolDataReport.Entry(
                UBUNTU,
                new ToolDataPart(
                        kind,
                        folder,
                        Optional.of(project).filter(p -> !p.isEmpty()).map(DataNodesTest::path),
                        Optional.of(id).filter(i -> !i.isEmpty()).map(ConversationId::new),
                        new StoredItem(
                                path("/home/user/.claude/" + folder + "/" + id),
                                kb * 1024,
                                1,
                                false,
                                Optional.of(NOW))));
    }

    @Test
    @DisplayName("환경 아래에 대화 기록(프로젝트 → 대화) · 되감기 · 내부 파일을 큰 것부터 크기와 함께 놓는다")
    void groupsBySizeAndProject() {
        // when
        List<FileNode> nodes = DataNodes.of(
                new ToolDataReport(
                        List.of(
                                entry(Kind.CONVERSATION, "-w-small", "/w/small", "c1", 1),
                                entry(Kind.CONVERSATION, "-w-big", "/w/big", "c2", 2),
                                entry(Kind.CONVERSATION, "-w-big", "/w/big", "c3", 5),
                                entry(Kind.REWIND, "c3", "/w/big", "c3", 4),
                                entry(Kind.REWIND, "lost", "", "lost", 1),
                                entry(Kind.INTERNAL, "sessions", "", "", 1)),
                        true),
                ConversationTitles.NONE,
                NOW,
                UTC);

        // then
        assertThat(nodes).hasSize(1);
        assertThat(nodes.getFirst().label()).isEqualTo("WSL · Ubuntu");
        assertThat(nodes.getFirst().detail()).isEqualTo("14 KB");
        List<FileNode> kinds = nodes.getFirst().children();
        assertThat(kinds).extracting(FileNode::label).containsExactly("대화 기록", "되감기 스냅샷", "내부 파일");
        assertThat(kinds.getFirst().children())
                .extracting(node -> node.label() + " " + node.detail())
                .containsExactly("big 7 KB", "small 1 KB");
        assertThat(kinds.getFirst().children().getFirst().children())
                .extracting(FileNode::label)
                .containsExactly("대화 c3", "대화 c2");
        assertThat(kinds.get(1).children()).extracting(FileNode::label).containsExactly("big · 대화 c3", "대화 lost");
    }

    @Test
    @DisplayName("사이드바가 가진 대화 제목이 있으면 대화 줄 · 되감기 줄의 이름으로 쓴다 — 없으면 ID 앞부분이다")
    void usesKnownTitles() {
        // given
        ConversationTitles titles =
                ConversationTitlesTest.titles(UBUNTU, new ConversationId("c1"), Optional.of("로그인 고치기"));

        // when
        List<FileNode> kinds = DataNodes.of(
                        new ToolDataReport(
                                List.of(
                                        entry(Kind.CONVERSATION, "-w", "/w", "c1", 2),
                                        entry(Kind.CONVERSATION, "-w", "/w", "c2", 1),
                                        entry(Kind.REWIND, "c1", "/w", "c1", 1)),
                                true),
                        titles,
                        NOW,
                        UTC)
                .getFirst()
                .children();

        // then
        List<FileNode> conversations = kinds.getFirst().children().getFirst().children();
        assertThat(conversations).extracting(FileNode::label).containsExactly("로그인 고치기", "대화 c2");
        assertThat(conversations.getFirst().tooltip()).startsWith("로그인 고치기").contains("c1");
        assertThat(kinds.getLast().children().getFirst().label()).isEqualTo("w · 로그인 고치기");
    }

    @Test
    @DisplayName("대화 기록 파일은 열지 않는다 — 열기는 담긴 폴더다")
    void conversationsOpenTheFolder() {
        // when
        FileNode.Target target = DataNodes.of(
                        new ToolDataReport(List.of(entry(Kind.CONVERSATION, "-w", "/w", "c1", 1)), true),
                        ConversationTitles.NONE,
                        NOW,
                        UTC)
                .getFirst()
                .children()
                .getFirst()
                .children()
                .getFirst()
                .children()
                .getFirst()
                .target()
                .orElseThrow();

        // then
        assertThat(FileOpening.plan(target, Path.of("a", "c1.jsonl")))
                .isEqualTo(new FileOpening.Plan(Path.of("a"), false));
    }

    @Test
    @DisplayName("화면을 처음 보일 때 한 번 재고, 가리면 멈추고, 다 잰 뒤에는 ↻ 로만 다시 잰다. 제목이 나중에 오면 이름만 다시 그린다")
    void controllerReadsOnce() throws Exception {
        // given
        LookAndFeel previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
        try {
            List<String> calls = new ArrayList<>();
            List<Consumer<ToolDataReport>> listeners = new ArrayList<>();
            QueryToolDataUseCase query = new QueryToolDataUseCase() {
                @Override
                public Subscription query(Consumer<ToolDataReport> listener) {
                    calls.add("ask");
                    listeners.add(listener);
                    return () -> calls.add("cancel");
                }

                @Override
                public Optional<Path> hostPath(WorkspacePath path) {
                    return Optional.empty();
                }
            };
            FileTreePanel panel = new FileTreePanel(
                    "Claude 데이터", true, () -> new Motion(Duration.ZERO, false), new FileTreePanel.Actions() {
                        @Override
                        public void open(FileNode.Target target) {}

                        @Override
                        public void copy(FileNode.Target target) {}
                    });
            DataController controller = new DataController(query, panel, () -> NOW, UTC);

            // when
            controller.shown(true);
            controller.shown(false);
            controller.shown(true);
            listeners.getLast().accept(new ToolDataReport(List.of(entry(Kind.REWIND, "c1", "/w", "c1", 1)), true));
            panel.tree().expandRow(1);
            controller.titles(ConversationTitlesTest.titles(UBUNTU, new ConversationId("c1"), Optional.of("로그인 고치기")));
            assertThat(panel.visibleRows()).contains("w · 로그인 고치기");
            controller.shown(false);
            controller.shown(true);
            panel.refreshButton().doClick();

            // then
            assertThat(calls).containsExactly("ask", "cancel", "ask", "ask");
        } finally {
            UIManager.setLookAndFeel(previous);
        }
    }
}
