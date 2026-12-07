package tanager.ui.files;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.AppEvent;
import tanager.domain.history.ConversationLabels;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;

/**
 * 산출물 · Claude 데이터 화면의 대화 이름을 대화 목록({@link AppEvent.ConversationsChanged})과 Tanager 표시 정보({@link
 * AppEvent.HistoryChanged} 의 이력, #377)에서 맞춘다(#408). 둘 중 무엇이 먼저 와도 마지막 값끼리 합친다. 보이는 이름 · 보관이 그대로면 아무것도 주지
 * 않는다 — 이력은 경로를 옮길 때마다 바뀌므로 그때마다 화면을 다시 그리지 않는다. EDT 에서만 쓴다.
 */
public final class TitleTracker {
    private Map<ImportOrigin, List<PastConversation>> conversations = Map.of();
    private ConversationLabels labels = ConversationLabels.empty();
    private ConversationTitles current = ConversationTitles.NONE;

    /** 지금 아는 이름. */
    public ConversationTitles current() {
        return current;
    }

    /** 이벤트를 받아 보이는 이름 · 보관이 바뀌었으면 새 값을 준다. 상관없는 이벤트 · 바뀌지 않았으면 empty. */
    public Optional<ConversationTitles> accept(AppEvent event) {
        Objects.requireNonNull(event, "event");
        if (event instanceof AppEvent.ConversationsChanged(var listed)) {
            conversations = listed;
        } else if (event instanceof AppEvent.HistoryChanged(var history)
                && !history.conversationLabels().equals(labels)) {
            labels = history.conversationLabels();
        } else {
            return Optional.empty();
        }
        ConversationTitles next = ConversationTitles.of(conversations, labels);
        if (next.equals(current)) {
            return Optional.empty();
        }
        current = next;
        return Optional.of(next);
    }
}
