package tanager.application.port.in;

import java.util.Map;
import java.util.Set;
import tanager.domain.history.HistoryTree;
import tanager.domain.history.WorkspacePath;

/**
 * 사이드바가 그릴 이력 트리(FR-HIS-02 · 06). 확정된 상태 위의 순수 투영이라 어느 스레드(EDT 포함)에서나 바로 부른다 — 액터를 기다리지
 * 않는다.
 */
public interface QueryHistoryTreeUseCase {

    /**
     * 폴더마다 이전 대화를 최근 20개까지 보이는 트리(사이드바 시안 B, #219). 검색 중에는 요약이 맞은 대화를 보일 수와 상관없이 모두 보인다.
     *
     * @param text 검색어(앞뒤 공백뿐이면 거르지 않는다)
     * @param showHidden 숨긴 항목도 보일지
     * @param shownConversations 그 폴더에만 기본 20 대신 쓸 보일 대화 수("더 보기"를 누를 때마다 늘린다). 검색 중에는 쓰지 않는다
     * @param showArchived 보관한 대화도 보일 폴더("보관한 대화 보기", #377)
     */
    HistoryTree tree(
            String text,
            boolean showHidden,
            Map<WorkspacePath, Integer> shownConversations,
            Set<WorkspacePath> showArchived);

    /** 보관한 대화는 보이지 않는 트리(실행 중인 것만 보인다). */
    default HistoryTree tree(String text, boolean showHidden, Map<WorkspacePath, Integer> shownConversations) {
        return tree(text, showHidden, shownConversations, Set.of());
    }

    /** 폴더별 보일 수 없이 그린 트리. */
    default HistoryTree tree(String text, boolean showHidden) {
        return tree(text, showHidden, Map.of());
    }
}
