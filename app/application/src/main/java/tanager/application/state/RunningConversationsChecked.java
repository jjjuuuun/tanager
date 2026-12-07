package tanager.application.state;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tanager.application.port.in.AppEvent;
import tanager.domain.history.ConversationRef;
import tanager.domain.shared.PaneId;
import tanager.domain.workspace.PaneConversations;

/**
 * 지금 이 앱의 창에서 실행 중인 대화를 확인한 결과를 반영하는 명령(#322 · #386). 실행 중 집합은 저장하지 않고, 바뀌었을 때만 {@link
 * AppEvent.RunningConversationsChanged} 를 낸다. 창별 대화는 {@link PaneConversations#observe} 로 반영하고, 바뀌었을 때만 {@link
 * AppEvent.PaneConversationsChanged} 를 낸다(작업 공간과 함께 저장). 응답은 무엇이든 바꿨는가.
 *
 * @param judged 실행 중인 셸을 본 창
 * @param seen 그중 대화가 보인 창 → 대화
 */
public record RunningConversationsChecked(
        Set<ConversationRef> running, Set<PaneId> judged, Map<PaneId, ConversationRef> seen)
        implements Command<Boolean> {
    public RunningConversationsChecked {
        running = Set.copyOf(running);
        judged = Set.copyOf(judged);
        seen = Map.copyOf(seen);
    }

    /** 창을 판정하지 않은 확인 — 실행 중 집합만 바꾼다. */
    public RunningConversationsChecked(Set<ConversationRef> running) {
        this(running, Set.of(), Map.of());
    }

    @Override
    public Transition<Boolean> apply(AppState current) {
        AppState next = current;
        List<AppEvent> events = new ArrayList<>();
        if (!running.equals(current.running())) {
            next = next.withRunning(running);
            events.add(new AppEvent.RunningConversationsChanged(running));
        }
        PaneConversations panes = current.paneConversations().observe(judged, seen);
        if (!panes.equals(current.paneConversations())) {
            next = next.withPaneConversations(panes);
            if (!panes.byPane().equals(current.paneConversations().byPane())) {
                events.add(new AppEvent.PaneConversationsChanged(panes.byPane()));
            }
        }
        return new Transition<>(next, events, next != current);
    }
}
