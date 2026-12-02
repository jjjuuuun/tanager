package tanager.domain.history;

import java.util.Objects;

/** 대화 하나의 정체 — 출처(도구)와 그 도구 안의 ID. 지금 실행 중인 대화를 목록의 대화와 맞출 때 쓴다(#322). */
public record ConversationRef(VisitSource source, ConversationId id) {
    public ConversationRef {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(id, "id");
    }
}
