package tanager.ui.files;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationKey;
import tanager.domain.history.ConversationLabel;
import tanager.domain.history.ConversationLabels;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;

/**
 * 사이드바가 이미 가진 대화 이름(FR-TK-09 로 가져온 목록, #330)을 환경 · 대화 ID 로 찾는다. 보이는 이름은 사이드바와 같은 {@link
 * ConversationLabel#shownName} — Tanager 에서 바꾼 이름 &gt; Claude Code {@code /rename} 이름 &gt; 첫 메시지 요약(#377 · #408)이고, 보관했는지도
 * 든다. 기록을 새로 읽지 않는다. 이름은 개인 정보라 화면에만 쓴다 — 레코드가 아닌 까닭은 {@code toString} 으로 로그에 새지 않게 하려는 것이다. 바꿀 수
 * 없고, 보이는 이름 · 보관이 같으면 같은 값이다.
 */
public final class ConversationTitles {
    /** 아는 이름이 없다. */
    public static final ConversationTitles NONE = new ConversationTitles(Map.of());

    private record Key(ShellEnvironment env, ConversationId id) {}

    private record Shown(Optional<String> name, boolean archived) {}

    private final Map<Key, Shown> shown;

    private ConversationTitles(Map<Key, Shown> shown) {
        this.shown = Map.copyOf(shown);
    }

    /** 가져온 대화 목록({@code ConversationsChanged})과 Tanager 표시 정보({@code HistoryChanged} 의 이력)에서. */
    public static ConversationTitles of(
            Map<ImportOrigin, List<PastConversation>> conversations, ConversationLabels labels) {
        Objects.requireNonNull(labels, "labels");
        Map<Key, Shown> shown = new HashMap<>();
        for (List<PastConversation> list : conversations.values()) {
            for (PastConversation conversation : list) {
                // 표시 정보와 같은 키에서 환경 · ID 를 꺼낸다 — 키를 만드는 곳은 PastConversation.key 하나다
                ConversationKey key = conversation.key();
                ConversationLabel label = labels.of(key);
                Shown entry = new Shown(label.shownName(conversation), label.archived());
                if (entry.name().isPresent() || entry.archived()) {
                    shown.put(new Key(key.origin().env(), key.id()), entry);
                }
            }
        }
        return new ConversationTitles(shown);
    }

    /** 그 대화의 이름. 목록에 없거나(가져오기 꺼짐) 이름이 없으면 empty. */
    Optional<String> of(ShellEnvironment env, ConversationId id) {
        return find(env, id).flatMap(Shown::name);
    }

    /** 그 대화를 보관했는가. 목록에 없으면 아니다. */
    boolean archived(ShellEnvironment env, ConversationId id) {
        return find(env, id).map(Shown::archived).orElse(false);
    }

    private Optional<Shown> find(ShellEnvironment env, ConversationId id) {
        Objects.requireNonNull(env, "env");
        return Optional.ofNullable(shown.get(new Key(env, id)));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ConversationTitles that && shown.equals(that.shown);
    }

    @Override
    public int hashCode() {
        return shown.hashCode();
    }
}
