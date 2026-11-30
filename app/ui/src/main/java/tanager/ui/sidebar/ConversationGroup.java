package tanager.ui.sidebar;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.TreeNode;
import tanager.domain.history.TreeQuery;
import tanager.domain.history.WorkspacePath;
import tanager.ui.i18n.Msg;

/**
 * 폴더 아래 "대화 N" 묶음 한 줄과 그 아래 줄들(시안 B, ADR-0006 개정 #203). 트리 투영의 대화 · 더 보기 자식에서 만든다 — 묶음은 도메인 노드가
 * 아니다. 순수.
 *
 * <ul>
 *   <li>평소: 줄은 투영이 보인 대화(최근 20개 또는 그 폴더의 보일 수), 감춘 대화가 있으면 "더 보기 · min(20, 감춘 수)".
 *   <li>검색 중: 요약이 맞은 대화만 줄이 되고 더 보기는 없다. 맞은 대화가 있으면 묶음을 저절로 펴고 "대화 맞은 수 / 전체" 를 보인다.
 * </ul>
 *
 * @param folder 묶음이 붙은 폴더
 * @param total 그 폴더에 붙을 수 있는 대화 수(N)
 * @param rows 묶음 아래 대화 줄(최근 순)
 * @param hidden 더 보기로 감춘 대화 수(검색 중에는 0)
 * @param searching 검색 중인지
 */
record ConversationGroup(
        WorkspacePath folder, int total, List<TreeNode.Conversation> rows, int hidden, boolean searching) {

    /** "더 보기" 한 번에 더 보이는 수 = 처음 보이는 수. */
    static final int PAGE = TreeQuery.DEFAULT_CONVERSATIONS_PER_FOLDER;

    ConversationGroup {
        Objects.requireNonNull(folder, "folder");
        rows = List.copyOf(rows);
        if (total < 1 || hidden < 0) {
            throw new IllegalArgumentException("대화 묶음의 수가 틀렸다: " + total + " / " + hidden);
        }
    }

    /** {@code folder} 의 묶음. 붙을 수 있는 대화가 없으면 없다. */
    static Optional<ConversationGroup> of(TreeNode.Folder folder, boolean searching) {
        if (folder.conversations() == 0) {
            return Optional.empty();
        }
        List<TreeNode.Conversation> rows = new ArrayList<>();
        int hidden = 0;
        for (TreeNode child : folder.children()) {
            switch (child) {
                case TreeNode.Conversation c -> {
                    if (!searching || c.matched()) {
                        rows.add(c);
                    }
                }
                case TreeNode.MoreConversations more -> hidden = searching ? 0 : more.hidden();
                case TreeNode.Folder _, TreeNode.Session _ -> {}
            }
        }
        return Optional.of(new ConversationGroup(folder.path(), folder.conversations(), rows, hidden, searching));
    }

    /** 묶음 줄의 글자 — "대화 N", 검색에 맞은 대화가 있으면 "대화 m / N". */
    String label() {
        return searching && !rows.isEmpty()
                ? Msg.SIDEBAR_CONVERSATIONS_MATCHED.text(rows.size(), total)
                : Msg.SIDEBAR_CONVERSATIONS.text(total);
    }

    /** 더 보기 줄이 있으면 누를 때 더 보일 수. */
    Optional<Integer> more() {
        return hidden > 0 ? Optional.of(Math.min(PAGE, hidden)) : Optional.empty();
    }

    /** 더 보기를 누른 뒤 그 폴더에서 보일 대화 수. */
    int shownAfterMore() {
        return rows.size() + PAGE;
    }

    /** 검색이 묶음을 저절로 펴는지(맞은 대화가 있을 때). */
    boolean opensBySearch() {
        return searching && !rows.isEmpty();
    }
}
