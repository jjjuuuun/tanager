package tanager.ui.files;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.toolkit.ConversationScope;
import tanager.ui.toolkit.ToolkitTarget;
import tanager.ui.toolkit.ToolkitTarget.Signal;

/** 산출물 · Claude 데이터가 무엇을 보일지 정한다(#353). 폴더 규칙은 도구함({@link ToolkitTarget})과 같고, 사이드바에서 고른 대화를 더 지킨다. 순수. */
final class ScopeTarget {
    private ScopeTarget() {}

    /** {@code signal} 뒤의 새 대상. 대상이 그대로면 empty — 폴더가 그대로인 창 포커스 · cd 는 고른 대화를 지킨다. */
    static Optional<ConversationScope> next(Optional<ConversationScope> current, Signal signal) {
        Objects.requireNonNull(current, "current");
        return switch (Objects.requireNonNull(signal, "signal")) {
            case Signal.Selected(ConversationScope scope) ->
                Optional.of(scope).filter(chosen -> !current.equals(Optional.of(chosen)));
            case Signal.Focused _, Signal.Moved _ ->
                ToolkitTarget.next(current.map(ConversationScope::folder), signal)
                        .map(ConversationScope::of);
        };
    }
}
