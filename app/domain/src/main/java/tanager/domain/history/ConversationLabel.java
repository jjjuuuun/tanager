package tanager.domain.history;

import java.util.Objects;
import java.util.Optional;

/**
 * Tanager 가 대화 하나에 붙인 표시 정보(#377) — 사용자가 바꾼 이름과 보관 여부. Tanager 저장 파일에만 둔다 — AI 도구의 대화 기록 · 설정은 쓰지 않는다.
 *
 * @param name Tanager 에서 바꾼 이름. 비어 있으면 도구 안의 이름({@link PastConversation#customTitle}) · 첫 메시지 요약을 보인다
 * @param archived 보관했는지. 보관한 대화는 트리 · 대화 수에서 빠진다(지우지 않는다)
 */
public record ConversationLabel(Optional<Alias> name, boolean archived) {

    /** 아무것도 붙이지 않은 대화. */
    public static final ConversationLabel NONE = new ConversationLabel(Optional.empty(), false);

    public ConversationLabel {
        Objects.requireNonNull(name, "name");
    }

    /**
     * {@code conversation} 에 보일 이름 — Tanager 이름 &gt; 도구 안의 이름({@code /rename}) &gt; 첫 메시지 요약. 모두 없으면 empty. 트리의 줄과
     * 검색이 같은 이름을 쓰도록 여기 한 곳에서 정한다.
     */
    public Optional<String> shownName(PastConversation conversation) {
        Objects.requireNonNull(conversation, "conversation");
        return name.map(Alias::value).or(conversation::shownTitle);
    }

    /** 이름도 보관도 없다 — 저장할 것이 없다. */
    public boolean isEmpty() {
        return name.isEmpty() && !archived;
    }

    ConversationLabel withName(Optional<Alias> next) {
        return new ConversationLabel(next, archived);
    }

    ConversationLabel withArchived(boolean next) {
        return new ConversationLabel(name, next);
    }
}
