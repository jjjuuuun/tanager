package tanager.application.port.in;

import java.util.concurrent.CompletionStage;
import tanager.domain.shared.PaneId;

/** Claude Code 가 입력을 기다리는 창 표시(#375)를 사용자가 봤다. 표시는 창 출력에서 상태가 정하고, 화면은 본 것만 알린다. */
public interface AwaitingInputUseCase {
    /**
     * 사용자가 {@code pane} 을 봤다(앱이 활성인 채 그 창에 포커스). 기다림 표시가 있으면 풀고 {@code AwaitingInputChanged} 가 나간다. 응답은 풀었는가.
     */
    CompletionStage<Boolean> seen(PaneId pane);
}
