package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.DirectoryTree;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.TreeNode;
import tanager.domain.history.TreeQuery;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;

/** 폴더 바로 아래의 대화 줄들(순수, #219 · #322) — 트리 투영의 대화 · 더 보기 자식에서 만든다. */
class ConversationRowsTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final Instant T0 = Instant.parse("2026-11-27T00:00:00Z");
    private static final WorkspacePath A = wsl("/home/me/a");

    private static WorkspacePath wsl(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private static List<PastConversation> talks(int count, String title) {
        List<PastConversation> out = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            out.add(new PastConversation(
                    VisitSource.CLAUDE_CODE,
                    new ConversationId("t" + i),
                    A,
                    Optional.of(title + " " + i),
                    T0.plusSeconds(i)));
        }
        return out;
    }

    // /home/me/a 만 방문했으니 환경 아래 첫 폴더가 a 다
    private static TreeNode.Folder folderA(
            List<PastConversation> conversations, String text, Map<WorkspacePath, Integer> shown) {
        WorkHistory history = WorkHistory.empty(HistoryPolicy.DEFAULT).recordVisit(A, T0);
        TreeQuery query =
                new TreeQuery(text, false, List.of(UBUNTU), text.isBlank() ? 20 : Integer.MAX_VALUE, Set.of(), shown);
        return (TreeNode.Folder) DirectoryTree.project(history, conversations, query)
                .environments()
                .getFirst()
                .children()
                .getFirst();
    }

    @Test
    @DisplayName("대화가 없는 폴더에는 줄이 없다")
    void noConversations() {
        // when
        ConversationRows rows = ConversationRows.of(folderA(List.of(), "", Map.of()), false);

        // then
        assertThat(rows.rows()).isEmpty();
        assertThat(rows.more()).isEmpty();
    }

    @Test
    @DisplayName("대화 45개는 최근 20개 + '더 보기 · 20', 누르면 40개를 보이게 하고, 그 뒤 남은 5개는 '더 보기 · 5' 다")
    void pagesByTwenty() {
        // given
        List<PastConversation> many = talks(45, "빌드");

        // when
        ConversationRows first = ConversationRows.of(folderA(many, "", Map.of()), false);
        ConversationRows second = ConversationRows.of(folderA(many, "", Map.of(A, first.shownAfterMore())), false);

        // then
        assertThat(first.folder()).isEqualTo(A);
        assertThat(first.rows()).hasSize(20);
        assertThat(first.more()).contains(20);
        assertThat(first.shownAfterMore()).isEqualTo(40);
        assertThat(second.rows()).hasSize(40);
        assertThat(second.more()).contains(5);
    }

    @Test
    @DisplayName("검색 중에는 요약이 맞은 대화만 줄이 되고 더 보기가 없다 — 폴더 이름만 맞으면 줄이 없다")
    void searchShowsOnlyMatches() {
        // given
        List<PastConversation> all = new ArrayList<>(talks(38, "빌드"));
        all.add(new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId("m1"), A, Optional.of("로그인 화면"), T0.plusSeconds(100)));

        // when
        ConversationRows matched = ConversationRows.of(folderA(all, "로그인", Map.of()), true);
        ConversationRows folderOnly = ConversationRows.of(folderA(all, "a", Map.of()), true);

        // then
        assertThat(matched.rows())
                .extracting(row -> row.conversation().id().value())
                .containsExactly("m1");
        assertThat(matched.more()).isEmpty();
        assertThat(folderOnly.rows()).isEmpty();
    }
}
