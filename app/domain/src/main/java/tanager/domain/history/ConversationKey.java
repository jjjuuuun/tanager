package tanager.domain.history;

import java.util.Objects;

/**
 * Tanager 가 대화 표시 정보(이름 · 보관, #377)를 붙이는 키 — 가져오기 단위(출처, 환경)와 그 안의 ID. 배포판마다 기록이 따로라 다른 환경의 같은
 * ID 는 다른 대화로 본다.
 */
public record ConversationKey(ImportOrigin origin, ConversationId id) {
    public ConversationKey {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(id, "id");
    }
}
