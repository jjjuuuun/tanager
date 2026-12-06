package tanager.application.port.in;

import java.util.function.Consumer;
import tanager.application.port.out.Subscription;

/**
 * AI 도구의 이전 대화 가져오기(FR-TK-09, #215). 결과는 {@link AppEvent.ConversationsChanged} · {@link AppEvent.HistoryChanged}
 * · {@link AppEvent.ImportNotice} 로 온다.
 */
public interface ImportConversationsUseCase {

    /** 창이 활성화됐다 — 마지막 읽기에서 60초가 지난 환경을 백그라운드로 다시 읽는다. 바로 돌아온다. EDT 에서 불러도 된다. */
    void refresh();

    /**
     * 처음 읽는 중인 대화 기록이 바뀔 때마다 새 값 전체를 {@code listener} 로 보낸다(#387) — 사이드바의 준비 중 표시. 구독하면 지금 값을 바로 한 번
     * 받는다. 상태가 아니라 StateActor 를 거치지 않는다. 콜백은 아무 스레드에서나 바뀐 순서대로 불리니 오래 막지 않는다(UI 는 EDT 로 넘긴다). 읽기가
     * 끝났다는 값은 그 결과의 이벤트({@link AppEvent.ConversationsChanged} 등)를 다 보낸 뒤에 온다.
     */
    Subscription watchReads(Consumer<ConversationReads> listener);
}
