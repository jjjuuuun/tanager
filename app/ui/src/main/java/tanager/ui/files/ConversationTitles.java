package tanager.ui.files;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;

/**
 * 사이드바가 이미 가진 대화 제목(FR-TK-09 로 가져온 목록 — Claude Code /rename 이름이 있으면 그것, #377)을 환경 · 대화 ID 로 찾는다(#330). 기록을 새로 읽지 않는다. 제목은 개인 정보라 화면에만 쓴다 —
 * 레코드가 아닌 까닭은 {@code toString} 으로 로그에 새지 않게 하려는 것이다. 바꿀 수 없다.
 */
public final class ConversationTitles {
    /** 아는 제목이 없다. */
    public static final ConversationTitles NONE = new ConversationTitles(Map.of());

    private record Key(ShellEnvironment env, ConversationId id) {}

    private final Map<Key, String> titles;

    private ConversationTitles(Map<Key, String> titles) {
        this.titles = Map.copyOf(titles);
    }

    /** 가져온 대화 목록({@code ConversationsChanged})에서. */
    public static ConversationTitles of(Map<ImportOrigin, List<PastConversation>> conversations) {
        Map<Key, String> titles = new HashMap<>();
        conversations.forEach((origin, list) -> {
            for (PastConversation conversation : list) {
                conversation
                        .shownTitle()
                        .ifPresent(title -> titles.put(new Key(origin.env(), conversation.id()), title));
            }
        });
        return new ConversationTitles(titles);
    }

    /** 그 대화의 제목. 목록에 없거나(가져오기 꺼짐) 제목이 없으면 empty. */
    Optional<String> of(ShellEnvironment env, ConversationId id) {
        Objects.requireNonNull(env, "env");
        return Optional.ofNullable(titles.get(new Key(env, id)));
    }
}
