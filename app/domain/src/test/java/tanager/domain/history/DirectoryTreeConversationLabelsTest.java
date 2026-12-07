package tanager.domain.history;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.domain.history.DirectoryTreeTest.env;
import static tanager.domain.history.DirectoryTreeTest.folder;
import static tanager.domain.history.DirectoryTreeTest.history;
import static tanager.domain.history.DirectoryTreeTest.path;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 트리 투영의 대화 이름 · 보관(#377). 이름 · 보관은 이력({@link WorkHistory#conversationLabels})에 있고 투영이 반영한다. */
class DirectoryTreeConversationLabelsTest {

    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("U");
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final Instant T0 = Instant.parse("2026-11-01T00:00:00Z");
    private static final WorkspacePath A = path(WSL, "/home/me/a");

    private static PastConversation conversation(String id, int at) {
        return new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId(id), A, Optional.of("요약 " + id), T0.plusSeconds(at));
    }

    private static TreeQuery query(String text, Set<WorkspacePath> showArchived) {
        return new TreeQuery(text, false, List.of(WSL, WIN), 20, Set.of(), Map.of(), showArchived);
    }

    private static TreeNode.Folder folderA(HistoryTree tree) {
        return folder(env(tree, WSL).children().getFirst());
    }

    private static List<TreeNode.Conversation> rows(TreeNode.Folder folder) {
        return folder.children().stream()
                .filter(TreeNode.Conversation.class::isInstance)
                .map(TreeNode.Conversation.class::cast)
                .toList();
    }

    private static WorkHistory renamed(WorkHistory h, PastConversation c, String name) {
        return h.renameConversation(c.key(), Optional.of(name)).value().orElseThrow();
    }

    @Test
    @DisplayName("Tanager 에서 바꾼 이름이 보인다")
    void showsTanagerName() {
        // given
        PastConversation c = conversation("c1", 1);
        WorkHistory h = renamed(history(A), c, "로그인 버그");

        // when
        HistoryTree tree = DirectoryTree.project(h, List.of(c), query("", Set.of()));

        // then
        TreeNode.Conversation row = rows(folderA(tree)).getFirst();
        assertThat(row.name()).contains(new Alias("로그인 버그"));
        assertThat(row.label()).contains("로그인 버그");
    }

    @Test
    @DisplayName("이름 우선순위: Tanager 이름 > /rename 이름 > 첫 메시지 요약 — Tanager 이름을 지우면 /rename 이름으로 돌아간다")
    void labelPriority() {
        // given
        PastConversation c = new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId("c1"), A, Optional.of("첫 메시지"), T0, Optional.of("붙인 이름"));
        WorkHistory named = renamed(history(A), c, "Tanager 이름");
        WorkHistory cleared =
                named.renameConversation(c.key(), Optional.empty()).value().orElseThrow();

        // when
        Optional<String> withName = rows(folderA(DirectoryTree.project(named, List.of(c), query("", Set.of()))))
                .getFirst()
                .label();
        Optional<String> withoutName = rows(folderA(DirectoryTree.project(cleared, List.of(c), query("", Set.of()))))
                .getFirst()
                .label();

        // then
        assertThat(withName).contains("Tanager 이름");
        assertThat(withoutName).contains("붙인 이름");
    }

    @Test
    @DisplayName("보관한 대화는 트리에서 사라지고 폴더의 대화 수에서 빠진다 — 보관한 수는 따로 센다")
    void archivedIsHiddenAndUncounted() {
        // given
        PastConversation kept = conversation("c1", 1);
        PastConversation archived = conversation("c2", 2);
        WorkHistory h = history(A).archiveConversation(archived.key(), true);

        // when
        TreeNode.Folder a = folderA(DirectoryTree.project(h, List.of(kept, archived), query("", Set.of())));

        // then
        assertThat(rows(a)).extracting(r -> r.conversation().id().value()).containsExactly("c1");
        assertThat(a.conversations()).isEqualTo(1);
        assertThat(a.archived()).isEqualTo(1);
    }

    @Test
    @DisplayName("보관에서 꺼내면 다시 트리에 보인다")
    void unarchivedIsShownAgain() {
        // given
        PastConversation c = conversation("c1", 1);
        WorkHistory h = history(A).archiveConversation(c.key(), true).archiveConversation(c.key(), false);

        // when
        TreeNode.Folder a = folderA(DirectoryTree.project(h, List.of(c), query("", Set.of())));

        // then
        assertThat(rows(a)).hasSize(1);
        assertThat(rows(a).getFirst().archived()).isFalse();
        assertThat(a.archived()).isZero();
    }

    @Test
    @DisplayName("보관한 대화 보기를 켠 폴더는 보관한 대화도 보관 표시와 함께 보인다 — 대화 수는 그대로다")
    void showArchivedFolder() {
        // given
        PastConversation kept = conversation("c1", 1);
        PastConversation archived = conversation("c2", 2);
        WorkHistory h = history(A).archiveConversation(archived.key(), true);

        // when
        TreeNode.Folder a = folderA(DirectoryTree.project(h, List.of(kept, archived), query("", Set.of(A))));

        // then
        assertThat(rows(a))
                .extracting(r -> r.conversation().id().value() + ":" + r.archived())
                .containsExactly("c2:true", "c1:false");
        assertThat(a.conversations()).isEqualTo(1);
        assertThat(a.archived()).isEqualTo(1);
    }

    @Test
    @DisplayName("보관한 대화가 이 앱의 창에서 실행 중이면 그동안은 보관 표시와 함께 보인다")
    void runningArchivedStaysVisible() {
        // given
        PastConversation archived = conversation("c1", 1);
        WorkHistory h = history(A).archiveConversation(archived.key(), true);

        // when
        TreeNode.Folder a = folderA(
                DirectoryTree.project(h, List.of(archived), query("", Set.of()), Set.of(), Set.of(archived.ref())));

        // then
        assertThat(rows(a)).hasSize(1);
        assertThat(rows(a).getFirst().running()).isTrue();
        assertThat(rows(a).getFirst().archived()).isTrue();
        assertThat(a.conversations()).isZero();
    }

    @Test
    @DisplayName("실행 중이라 이미 보이는 보관 대화는 폴더의 보관한 수(보관한 대화 보기 (N))에서 빠진다")
    void runningArchivedNotInArchivedCount() {
        // given 둘 다 보관했고 c1 만 실행 중이다
        PastConversation c1 = conversation("c1", 1);
        PastConversation c2 = conversation("c2", 2);
        WorkHistory h = history(A).archiveConversation(c1.key(), true).archiveConversation(c2.key(), true);

        // when
        TreeNode.Folder a =
                folderA(DirectoryTree.project(h, List.of(c1, c2), query("", Set.of()), Set.of(), Set.of(c1.ref())));

        // then
        assertThat(a.archived()).isEqualTo(1);
    }

    @Test
    @DisplayName("보관한 대화는 더 보기 쪽수에도 들지 않는다")
    void archivedDoesNotTakePageSlots() {
        // given 3개 중 가장 최근 것을 보관하고 폴더마다 2개만 보인다
        PastConversation c1 = conversation("c1", 1);
        PastConversation c2 = conversation("c2", 2);
        PastConversation c3 = conversation("c3", 3);
        WorkHistory h = history(A).archiveConversation(c3.key(), true);
        TreeQuery two = new TreeQuery("", false, List.of(WSL, WIN), 2, Set.of());

        // when
        TreeNode.Folder a = folderA(DirectoryTree.project(h, List.of(c1, c2, c3), two));

        // then
        assertThat(rows(a)).extracting(r -> r.conversation().id().value()).containsExactly("c2", "c1");
        assertThat(a.children()).noneMatch(TreeNode.MoreConversations.class::isInstance);
    }

    @Test
    @DisplayName("검색은 보이는 이름(Tanager 이름)에서 찾고, 보관한 대화는 찾지 않는다")
    void searchUsesShownName() {
        // given
        PastConversation named = conversation("c1", 1);
        PastConversation archived = conversation("c2", 2);
        WorkHistory h = renamed(history(A), named, "로그인 버그").archiveConversation(archived.key(), true);
        h = renamed(h, archived, "로그인 화면");

        // when
        TreeNode.Folder a = folderA(DirectoryTree.project(h, List.of(named, archived), query("로그인", Set.of())));

        // then
        assertThat(rows(a)).extracting(r -> r.conversation().id().value()).containsExactly("c1");
        assertThat(rows(a).getFirst().matched()).isTrue();
    }

    @Test
    @DisplayName("다른 환경에서 같은 ID 로 보관한 것은 이 대화에 닿지 않는다")
    void otherEnvironmentLabelIgnored() {
        // given
        PastConversation c = conversation("c1", 1);
        ConversationKey windows = new ConversationKey(new ImportOrigin(VisitSource.CLAUDE_CODE, WIN), c.id());
        WorkHistory h = history(A).archiveConversation(windows, true);

        // when
        TreeNode.Folder a = folderA(DirectoryTree.project(h, List.of(c), query("", Set.of())));

        // then
        assertThat(rows(a)).hasSize(1);
        assertThat(a.archived()).isZero();
    }
}
