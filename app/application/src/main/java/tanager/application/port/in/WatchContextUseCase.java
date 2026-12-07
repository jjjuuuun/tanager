package tanager.application.port.in;

import java.util.Map;
import java.util.function.Consumer;
import tanager.application.port.out.Subscription;
import tanager.domain.shared.PaneId;
import tanager.domain.toolkit.ContextUsage;

/**
 * 창 머리줄의 AI 도구 컨텍스트 사용률(#376, FR-TK-11 확장). 창마다 그 창에서 지금 도는 대화의 값이다. 저장하는 상태가 아니라 StateActor 를 거치지
 * 않는다. 어느 메서드도 막지 않는다.
 */
public interface WatchContextUseCase {

    /**
     * 창 → 값이 바뀔 때마다 받는다(값이 없는 창은 빠진다). {@code listener} 는 UI 스레드(EDT)에서 불린다. 구독하면 지금 값을 바로 한 번 받는다. 구독이
     * 없으면 읽지 않는다.
     */
    Subscription subscribe(Consumer<Map<PaneId, ContextUsage>> listener);
}
