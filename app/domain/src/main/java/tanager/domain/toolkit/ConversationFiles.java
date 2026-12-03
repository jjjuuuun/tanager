package tanager.domain.toolkit;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import tanager.domain.history.ConversationId;

/**
 * 대화 하나가 만들고 고친 파일들(FR-TK-12, #330). 대화의 글(제목 포함)은 담지 않는다. 불변식: omitted ≥ 0.
 *
 * @param lastActive 대화 기록의 마지막 수정 시각
 * @param files 나중에 손댄 것부터
 * @param omitted 상한을 넘어 뺀 파일 수
 */
public record ConversationFiles(
        ProviderId provider, ConversationId id, Instant lastActive, List<TouchedFile> files, int omitted) {
    public ConversationFiles {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(lastActive, "lastActive");
        files = List.copyOf(files);
        if (omitted < 0) {
            throw new IllegalArgumentException("뺀 파일 수는 음수일 수 없다: " + omitted);
        }
    }
}
