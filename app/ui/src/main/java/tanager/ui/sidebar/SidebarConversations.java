package tanager.ui.sidebar;

import java.util.Optional;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.history.PastConversation;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;

/** 사이드바가 이전 대화를 이어 하는 길(FR-TK-09, #219). 블로킹 · 오류 알림은 구현이 맡는다 — 사이드바는 EDT 에서 부르기만 한다. */
public interface SidebarConversations {
    /** 아무것도 하지 않는다(창에 연결하기 전 · 테스트). */
    SidebarConversations NONE = new SidebarConversations() {
        @Override
        public void resume(PastConversation conversation, Optional<OpenPlacement> placement) {}

        @Override
        public void continueLatest(WorkspacePath folder, VisitSource source, Optional<OpenPlacement> placement) {}
    };

    /** {@code conversation} 의 폴더에서 새 창을 열고 그 대화를 이어 한다. 자리가 비면 설정 자리. */
    void resume(PastConversation conversation, Optional<OpenPlacement> placement);

    /** {@code folder} 에서 새 창을 열고 {@code source} 의 마지막 대화를 이어 한다({@code claude --continue}). */
    void continueLatest(WorkspacePath folder, VisitSource source, Optional<OpenPlacement> placement);
}
