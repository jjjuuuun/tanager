package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ToolDataReport;
import tanager.application.port.in.ToolDataReport.Progress;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.ToolDataPart;
import tanager.domain.toolkit.ToolDataPart.Kind;

/** Claude 데이터 보고 → 화면 줄(FR-TK-13, #330 · #353). */
class DataNodesTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");
    private static final ZoneId UTC = ZoneId.of("UTC");

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private static ToolDataPart part(Kind kind, String id, long kb) {
        return new ToolDataPart.OfConversation(kind, new ConversationId(id), item(id, kb));
    }

    private static StoredItem item(String id, long kb) {
        return new StoredItem(path("/home/user/.claude/x/" + id), kb * 1024, 1, false, Optional.of(NOW));
    }

    private static List<FileNode> nodes(ConversationTitles titles, ToolDataPart... parts) {
        return DataNodes.of(
                new ToolDataReport(ConversationScope.of(path("/w")), List.of(parts), Progress.COMPLETE),
                titles,
                NOW,
                UTC);
    }

    @Test
    @DisplayName("대화 기록 · 되감기 · 세션 환경 묶음에 대화를 큰 것부터 크기와 함께 놓는다 — 빈 묶음은 없다")
    void groupsBySize() {
        // when
        List<FileNode> kinds = nodes(
                ConversationTitles.NONE,
                part(Kind.CONVERSATION, "c2", 2),
                part(Kind.CONVERSATION, "c3", 5),
                part(Kind.REWIND, "c3", 4),
                part(Kind.SESSION_ENV, "c2", 0));

        // then
        assertThat(kinds)
                .extracting(node -> node.label() + " " + node.detail())
                .containsExactly("대화 기록 7 KB", "되감기 스냅샷 4 KB", "세션 환경 0 KB");
        assertThat(kinds.getFirst().children()).extracting(FileNode::label).containsExactly("대화 c3", "대화 c2");
        assertThat(nodes(ConversationTitles.NONE)).isEmpty();
    }

    @Test
    @DisplayName("폴더와 무관한 것은 끝의 공용 묶음에 따로 — 기록 없는 대화의 것은 종류마다 접힌 한 줄로 모은다(#353)")
    void sharedGroupComesLast() {
        // when
        List<FileNode> groups = nodes(
                ConversationTitles.NONE,
                part(Kind.CONVERSATION, "c1", 1),
                new ToolDataPart.Internal("shell-snapshots", item("shell-snapshots", 2)),
                new ToolDataPart.Orphan(Kind.REWIND, "c8", item("c8", 1)),
                new ToolDataPart.Orphan(Kind.REWIND, "old name", item("old name", 4)));

        // then
        assertThat(groups)
                .extracting(node -> node.label() + " " + node.detail())
                .containsExactly("대화 기록 1 KB", "공용(폴더와 무관) 7 KB");
        List<FileNode> shared = groups.getLast().children();
        assertThat(shared).extracting(FileNode::label).containsExactly("되감기 스냅샷 · 기록 없는 대화", "shell-snapshots");
        assertThat(shared.getFirst().children()).extracting(FileNode::label).containsExactly("old name", "대화 c8");
    }

    @Test
    @DisplayName("사이드바가 가진 대화 제목이 있으면 이름으로 쓰고 ID 는 툴팁의 경로에 남긴다 — 없으면 ID 앞부분이다")
    void usesKnownTitles() {
        // when
        List<FileNode> kinds = nodes(
                ConversationTitlesTest.titles(UBUNTU, new ConversationId("c1"), Optional.of("로그인 고치기")),
                part(Kind.CONVERSATION, "c1", 2),
                part(Kind.CONVERSATION, "c2", 1),
                part(Kind.REWIND, "c1", 1));

        // then
        List<FileNode> conversations = kinds.getFirst().children();
        assertThat(conversations).extracting(FileNode::label).containsExactly("로그인 고치기", "대화 c2");
        assertThat(conversations.getFirst().tooltip()).startsWith("로그인 고치기").contains("c1");
        assertThat(kinds.getLast().children().getFirst().label()).isEqualTo("로그인 고치기");
    }

    @Test
    @DisplayName("대화 기록 파일은 열지 않는다 — 열기는 담긴 폴더다")
    void conversationsOpenTheFolder() {
        // when
        FileNode.Target target = nodes(ConversationTitles.NONE, part(Kind.CONVERSATION, "c1", 1))
                .getFirst()
                .children()
                .getFirst()
                .target()
                .orElseThrow();

        // then
        assertThat(FileOpening.plan(target, Path.of("a", "c1.jsonl")))
                .isEqualTo(new FileOpening.Plan(Path.of("a"), false));
    }
}
