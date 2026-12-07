package tanager.ui;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ConversationRef;
import tanager.domain.shared.PaneId;

/**
 * Claude Code 가 입력을 기다리는 창 표시를 어디에 그릴지 정한다(#375): 창 머리줄 · 그 창이 든 탭 · 그 창에서 도는 대화(사이드바 초록 점 옆). 사용자가
 * 지금 보고 있는 창(앱이 활성인 채 포커스 창)은 표시하지 않고 바로 본 것으로 돌려준다 — 받는 쪽이 {@code AwaitingInputUseCase.seen} 으로 알린다.
 * EDT 에서만 쓴다.
 */
final class AwaitingMarks {
    // 상태가 알린 기다리는 창 중 아직 보지 않은 것
    private Set<PaneId> shown = Set.of();
    private Map<PaneId, ConversationRef> conversations = Map.of();

    /**
     * 상태가 알린 기다리는 창이 {@code awaiting} 이 됐다. {@code lookedAt} 은 지금 사용자가 보는 창(앱이 비활성이면 비어 있다). 그 창이 기다리면 표시하지
     * 않고 돌려준다.
     */
    Optional<PaneId> awaitingChanged(Set<PaneId> awaiting, Optional<PaneId> lookedAt) {
        Objects.requireNonNull(awaiting, "awaiting");
        Set<PaneId> next = new HashSet<>(awaiting);
        Optional<PaneId> seen = lookedAt.filter(next::contains);
        seen.ifPresent(next::remove);
        shown = Set.copyOf(next);
        return seen;
    }

    /** 사용자가 {@code lookedAt} 을 보기 시작했다(포커스 · 앱 활성화). 그 창이 표시 중이면 지우고 돌려준다. */
    Optional<PaneId> looked(Optional<PaneId> lookedAt) {
        Optional<PaneId> seen = lookedAt.filter(shown::contains);
        seen.ifPresent(pane -> {
            Set<PaneId> next = new HashSet<>(shown);
            next.remove(pane);
            shown = Set.copyOf(next);
        });
        return seen;
    }

    /** 창마다 그 창에서 도는 대화가 바뀌었다(#386 의 창별 대화). */
    void conversationsChanged(Map<PaneId, ConversationRef> next) {
        conversations = Map.copyOf(next);
    }

    /** 지금 표시 중인 창들 — 바뀌지 않았으면 다시 그리지 않으려고 쓴다. */
    Set<PaneId> shown() {
        return shown;
    }

    /** {@code pane} 의 머리줄에 표시하는가. */
    boolean pane(PaneId pane) {
        return shown.contains(pane);
    }

    /** 이 창들이 든 탭에 표시하는가 — 하나라도 표시 중이면. */
    boolean tab(Collection<PaneId> panes) {
        for (PaneId pane : panes) {
            if (shown.contains(pane)) {
                return true;
            }
        }
        return false;
    }

    /** 표시 중인 창에서 도는 대화들. */
    Set<ConversationRef> conversations() {
        Set<ConversationRef> refs = new HashSet<>();
        for (PaneId pane : shown) {
            Optional.ofNullable(conversations.get(pane)).ifPresent(refs::add);
        }
        return Set.copyOf(refs);
    }
}
