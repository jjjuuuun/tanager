package tanager.domain.workspace;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ConversationRef;
import tanager.domain.shared.PaneId;

/**
 * 창마다 그 창에서 도는 대화(#386). 저장할 때 {@link WorkspaceSnapshot#capture} 가 창별 대화로 담고, 다음 시작 때 그 대화를 이어 연다. 불변 —
 * 바꾸는 메서드는 새 값을 돌려준다.
 *
 * <ul>
 *   <li>확인({@link #observe}): 판정한 창에서 보인 대화로 바꾼다. 보이지 않은 창은 연달아 {@link #MISSES_TO_FORGET} 번 안 보여야 지운다 — 앱을
 *       닫느라 셸 · 대화가 끝나는 중의 확인 한 번으로 잃지 않게. 판정하지 않은 창(셸이 끝났거나 볼 수 없는 환경)은 그대로 둔다.
 *   <li>기다림({@link #seed}): 복원 때 이어 열려고 심은 대화는 보이지 않아도 지우지 않는다 — 셸 · claude 가 뜨기 전이다. 확인에서 보이거나 {@link
 *       #settle} 하면 풀리고, 이어 열지 않기로 하면 {@link #drop} 한다.
 * </ul>
 *
 * @param conversations 창 → 대화
 * @param waiting 이어 열기를 기다리는 창. 모두 {@code conversations} 에 있다
 * @param misses 연달아 안 보인 횟수(1 이상 {@link #MISSES_TO_FORGET} 미만). 모두 {@code conversations} 에 있다
 */
public record PaneConversations(
        Map<PaneId, ConversationRef> conversations, Set<PaneId> waiting, Map<PaneId, Integer> misses) {
    /** 연달아 이만큼 안 보이면 그 창의 대화를 지운다. */
    public static final int MISSES_TO_FORGET = 2;

    private static final PaneConversations EMPTY = new PaneConversations(Map.of(), Set.of(), Map.of());

    public PaneConversations {
        conversations = Map.copyOf(conversations);
        waiting = Set.copyOf(waiting);
        misses = Map.copyOf(misses);
        if (!conversations.keySet().containsAll(waiting)) {
            throw new IllegalArgumentException("기다리는 창에 대화가 없다: " + waiting);
        }
        for (Map.Entry<PaneId, Integer> entry : misses.entrySet()) {
            if (!conversations.containsKey(entry.getKey())
                    || entry.getValue() < 1
                    || entry.getValue() >= MISSES_TO_FORGET) {
                throw new IllegalArgumentException("안 보인 횟수가 틀렸다: " + entry);
            }
        }
    }

    /** 대화가 있는 창이 없다. */
    public static PaneConversations empty() {
        return EMPTY;
    }

    /** 창 → 대화. */
    public Map<PaneId, ConversationRef> byPane() {
        return conversations;
    }

    /** {@code pane} 의 대화. */
    public Optional<ConversationRef> of(PaneId pane) {
        return Optional.ofNullable(conversations.get(Objects.requireNonNull(pane, "pane")));
    }

    /** {@code pane} 이 이어 열기를 기다리는가. */
    public boolean waiting(PaneId pane) {
        return waiting.contains(Objects.requireNonNull(pane, "pane"));
    }

    /** 복원 때 {@code pane} 에서 {@code conversation} 을 이어 연다 — 기다림으로 심는다. */
    public PaneConversations seed(PaneId pane, ConversationRef conversation) {
        Objects.requireNonNull(pane, "pane");
        Objects.requireNonNull(conversation, "conversation");
        Map<PaneId, ConversationRef> next = new HashMap<>(conversations);
        next.put(pane, conversation);
        Set<PaneId> nextWaiting = new HashSet<>(waiting);
        nextWaiting.add(pane);
        return new PaneConversations(next, nextWaiting, without(misses, pane));
    }

    /** {@code pane} 의 기다림을 끝낸다 — 그 뒤로는 확인이 정한다. 기다리지 않는 창이면 그대로다. */
    public PaneConversations settle(PaneId pane) {
        Objects.requireNonNull(pane, "pane");
        if (!waiting.contains(pane)) {
            return this;
        }
        Set<PaneId> nextWaiting = new HashSet<>(waiting);
        nextWaiting.remove(pane);
        return new PaneConversations(conversations, nextWaiting, misses);
    }

    /** {@code pane} 의 대화를 지운다(이어 열지 않기로 했다). 없는 창이면 그대로다. */
    public PaneConversations drop(PaneId pane) {
        Objects.requireNonNull(pane, "pane");
        if (!conversations.containsKey(pane)) {
            return this;
        }
        Map<PaneId, ConversationRef> next = new HashMap<>(conversations);
        next.remove(pane);
        Set<PaneId> nextWaiting = new HashSet<>(waiting);
        nextWaiting.remove(pane);
        return new PaneConversations(next, nextWaiting, without(misses, pane));
    }

    /**
     * 확인 한 번의 결과를 반영한다. {@code seen} 의 창은 판정한 것으로 본다.
     *
     * @param judged 실행 중인 셸을 본 창
     * @param seen 그중 대화가 보인 창 → 대화
     */
    public PaneConversations observe(Set<PaneId> judged, Map<PaneId, ConversationRef> seen) {
        Objects.requireNonNull(judged, "judged");
        Objects.requireNonNull(seen, "seen");
        Map<PaneId, ConversationRef> next = new HashMap<>(conversations);
        Set<PaneId> nextWaiting = new HashSet<>(waiting);
        Map<PaneId, Integer> nextMisses = new HashMap<>(misses);
        Set<PaneId> all = new HashSet<>(judged);
        all.addAll(seen.keySet());
        for (PaneId pane : all) {
            ConversationRef found = seen.get(pane);
            if (found != null) {
                next.put(pane, found);
                nextWaiting.remove(pane);
                nextMisses.remove(pane);
            } else if (next.containsKey(pane) && !nextWaiting.contains(pane)) {
                int missed = nextMisses.getOrDefault(pane, 0) + 1;
                if (missed >= MISSES_TO_FORGET) {
                    next.remove(pane);
                    nextMisses.remove(pane);
                } else {
                    nextMisses.put(pane, missed);
                }
            }
        }
        return new PaneConversations(next, nextWaiting, nextMisses);
    }

    private static Map<PaneId, Integer> without(Map<PaneId, Integer> misses, PaneId pane) {
        Map<PaneId, Integer> next = new HashMap<>(misses);
        next.remove(pane);
        return next;
    }
}
