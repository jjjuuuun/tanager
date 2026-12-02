package tanager.ui.sidebar;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.TreeNode;
import tanager.domain.history.TreeQuery;
import tanager.domain.history.WorkspacePath;

/**
 * 폴더 바로 아래의 대화 줄들(#322 — 전의 "대화 N" 묶음 줄은 없앴다). 트리 투영의 대화 · 더 보기 자식에서 만든다. 순수.
 *
 * <ul>
 *   <li>평소: 줄은 투영이 보인 대화(최근 20개 또는 그 폴더의 보일 수), 감춘 대화가 있으면 "더 보기 · min(20, 감춘 수)".
 *   <li>검색 중: 요약이 맞은 대화만 줄이 되고 더 보기는 없다.
 * </ul>
 *
 * @param folder 대화가 붙은 폴더
 * @param rows 대화 줄(최근 순)
 * @param hidden 더 보기로 감춘 대화 수(검색 중에는 0)
 */
record ConversationRows(WorkspacePath folder, List<TreeNode.Conversation> rows, int hidden) {

    /** "더 보기" 한 번에 더 보이는 수 = 처음 보이는 수. */
    static final int PAGE = TreeQuery.DEFAULT_CONVERSATIONS_PER_FOLDER;

    ConversationRows {
        Objects.requireNonNull(folder, "folder");
        rows = List.copyOf(rows);
        if (hidden < 0) {
            throw new IllegalArgumentException("감춘 대화 수가 틀렸다: " + hidden);
        }
    }

    /** {@code folder} 의 대화 줄들. 대화가 없으면 줄이 없다. */
    static ConversationRows of(TreeNode.Folder folder, boolean searching) {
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
                case TreeNode.Folder _ -> {}
            }
        }
        return new ConversationRows(folder.path(), rows, hidden);
    }

    /** 더 보기 줄이 있으면 누를 때 더 보일 수. */
    Optional<Integer> more() {
        return hidden > 0 ? Optional.of(Math.min(PAGE, hidden)) : Optional.empty();
    }

    /** 더 보기를 누른 뒤 그 폴더에서 보일 대화 수. */
    int shownAfterMore() {
        return rows.size() + PAGE;
    }
}
