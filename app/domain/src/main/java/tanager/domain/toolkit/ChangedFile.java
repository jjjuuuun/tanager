package tanager.domain.toolkit;

import java.util.Objects;
import tanager.domain.history.ConversationId;

/** 바뀐 내용을 볼 파일 하나(#374): 어느 도구의 어느 대화가 손댄 파일인가. */
public record ChangedFile(ProviderId provider, ConversationId conversation, TouchedFile file) {
    public ChangedFile {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(conversation, "conversation");
        Objects.requireNonNull(file, "file");
    }
}
