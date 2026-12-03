package tanager.application.state;

import java.util.List;
import java.util.Set;
import tanager.application.port.in.AppEvent;
import tanager.domain.history.ConversationRef;

/**
 * 지금 이 앱의 창에서 실행 중인 대화를 확인한 결과를 반영하는 명령(#322). 저장하지 않는다. 집합이 바뀌었을 때만 {@link
 * AppEvent.RunningConversationsChanged} 를 낸다. 응답은 바꿨는가.
 */
public record RunningConversationsChecked(Set<ConversationRef> running) implements Command<Boolean> {
    public RunningConversationsChecked {
        running = Set.copyOf(running);
    }

    @Override
    public Transition<Boolean> apply(AppState current) {
        if (running.equals(current.running())) {
            return new Transition<>(current, List.of(), false);
        }
        return new Transition<>(
                current.withRunning(running), List.of(new AppEvent.RunningConversationsChanged(running)), true);
    }
}
