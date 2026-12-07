package tanager.application.port.in;

import java.util.Optional;
import java.util.concurrent.CompletionStage;
import tanager.domain.history.ConversationKey;
import tanager.domain.history.ConversationLabel;
import tanager.domain.history.HistoryError;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;

/**
 * 사용자가 이력 항목을 고정 · 별칭 · 숨김 · 잊기 하고, 가져온 대화의 이름을 바꾸거나 보관한다(FR-HIS-04 · 07, FR-TK-09 #377). 상태 액터에서 처리하고, 바뀌면 {@code HistoryChanged} 가 한 번
 * 나간다. 저장은 저장소를 쓸 수 있을 때만 한다 — 읽기 전용이면 메모리에서만 바뀐다(ADR-0013).
 *
 * <p>응답 단계는 액터 스레드에서 완료된다. 액터 스레드 안에서 기다리지 않는다(ADR-0012).
 */
public interface ManageHistoryUseCase {

    /** 고정하거나 푼다. 응답은 바뀐 항목. */
    CompletionStage<Result<VisitedDirectory, HistoryError>> pin(WorkspacePath path, boolean pinned);

    /** 별칭을 붙이거나({@code alias} 있음) 뗀다(비어 있음). 응답은 바뀐 항목. */
    CompletionStage<Result<VisitedDirectory, HistoryError>> alias(WorkspacePath path, Optional<String> alias);

    /** 숨기거나 다시 보인다. 응답은 바뀐 항목. */
    CompletionStage<Result<VisitedDirectory, HistoryError>> hide(WorkspacePath path, boolean hidden);

    /** 이력에서 지운다. 응답은 지운 항목. */
    CompletionStage<Result<VisitedDirectory, HistoryError>> forget(WorkspacePath path);

    /**
     * 대화 이름을 바꾸거나({@code name} 있음) 지운다(비어 있음 · 공백뿐 — 도구 안의 이름 · 요약으로 돌아간다, #377). Tanager 저장 파일에만 남고 AI 도구의
     * 기록은 쓰지 않는다. 지금 가져온 대화 목록에 없으면 {@link HistoryError.ConversationNotFound}. 응답은 바뀐 표시 정보.
     */
    CompletionStage<Result<ConversationLabel, HistoryError>> renameConversation(
            ConversationKey key, Optional<String> name);

    /** 대화를 보관하거나 꺼낸다(#377). 대화를 지우지 않는다. 목록에 없으면 {@link HistoryError.ConversationNotFound}. 응답은 바뀐 표시 정보. */
    CompletionStage<Result<ConversationLabel, HistoryError>> archiveConversation(ConversationKey key, boolean archived);
}
