package tanager.domain.toolkit;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ConversationId;
import tanager.domain.history.WorkspacePath;

/**
 * 산출물 · AI 도구 데이터를 어느 대화까지 볼지(FR-TK-12 · 13, #353): 한 폴더에서 시작한 대화 모두, 또는 그중 하나.
 *
 * @param folder 대화를 시작한 폴더
 * @param conversation 하나만 볼 때 그 대화. 폴더 전체면 empty
 */
public record ConversationScope(WorkspacePath folder, Optional<ConversationId> conversation) {
    public ConversationScope {
        Objects.requireNonNull(folder, "folder");
        Objects.requireNonNull(conversation, "conversation");
    }

    /** 폴더 전체. */
    public static ConversationScope of(WorkspacePath folder) {
        return new ConversationScope(folder, Optional.empty());
    }

    /** 이 폴더의 대화 {@code id} 가 대상에 드는가. */
    public boolean covers(ConversationId id) {
        Objects.requireNonNull(id, "id");
        return conversation.map(id::equals).orElse(true);
    }
}
