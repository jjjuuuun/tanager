package tanager.application.service;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import tanager.application.port.in.QueryHistoryTreeUseCase;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.domain.history.DirectoryTree;
import tanager.domain.history.HistoryTree;
import tanager.domain.history.TreeQuery;
import tanager.domain.history.WorkspacePath;

/**
 * 확정된 상태({@link StateActor#snapshot()}) 위에서 트리를 투영한다(#83). 명령 도중의 상태는 보지 않는다. 가져온 대화(모든 origin)는 그 폴더
 * 아래에 놓이고(#215), 사라졌다고 확인된 경로(#186)와 실행 중인 대화(#322)에는 표시가 붙는다. 열린 셸 창은 트리에 없다. 대화는 폴더마다 최근 20개(또는 그 폴더의 보일 수)까지, 검색 중에는 맞은
 * 것 전부다(시안 B, ADR-0006 개정 #203).
 */
public final class HistoryTreeQuery implements QueryHistoryTreeUseCase {
    private final StateActor state;

    public HistoryTreeQuery(StateActor state) {
        this.state = Objects.requireNonNull(state, "state");
    }

    @Override
    public HistoryTree tree(
            String text,
            boolean showHidden,
            Map<WorkspacePath, Integer> shownConversations,
            Set<WorkspacePath> showArchived) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(shownConversations, "shownConversations");
        Objects.requireNonNull(showArchived, "showArchived");
        AppState current = state.snapshot();
        boolean searching = !text.isBlank();
        TreeQuery query = new TreeQuery(
                text,
                showHidden,
                current.environments(),
                searching ? Integer.MAX_VALUE : TreeQuery.DEFAULT_CONVERSATIONS_PER_FOLDER,
                Set.of(),
                searching ? Map.of() : shownConversations,
                showArchived);
        return DirectoryTree.project(
                current.history(), current.allConversations(), query, current.missing(), current.running());
    }
}
