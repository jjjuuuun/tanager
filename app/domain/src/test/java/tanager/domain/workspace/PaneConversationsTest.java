package tanager.domain.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.VisitSource;
import tanager.domain.shared.PaneId;

/** 창마다 그 창에서 도는 대화(#386). 순수 함수. */
class PaneConversationsTest {
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final ConversationRef C1 = ref("c1");
    private static final ConversationRef C2 = ref("c2");

    private static ConversationRef ref(String id) {
        return new ConversationRef(VisitSource.CLAUDE_CODE, new ConversationId(id));
    }

    @Test
    @DisplayName("확인에서 창 p1 에 대화 c1 이 보이면 p1 의 대화가 c1 이다")
    void observedConversationIsRecorded() {
        // when
        PaneConversations next = PaneConversations.empty().observe(Set.of(P1, P2), Map.of(P1, C1));

        // then
        assertThat(next.byPane()).isEqualTo(Map.of(P1, C1));
    }

    @Test
    @DisplayName("/resume 으로 다른 대화로 바꾸면 그 창의 대화도 바뀐다")
    void switchedConversationReplaces() {
        // given
        PaneConversations before = PaneConversations.empty().observe(Set.of(P1), Map.of(P1, C1));

        // when
        PaneConversations next = before.observe(Set.of(P1), Map.of(P1, C2));

        // then
        assertThat(next.byPane()).isEqualTo(Map.of(P1, C2));
    }

    @Test
    @DisplayName("대화가 끝나도 한 번 안 보인 것으로는 지우지 않고, 연달아 두 번 안 보이면 지운다 — 앱을 닫는 중의 확인 한 번으로 잃지 않게")
    void forgetsAfterTwoMisses() {
        // given
        PaneConversations seen = PaneConversations.empty().observe(Set.of(P1), Map.of(P1, C1));

        // when
        PaneConversations once = seen.observe(Set.of(P1), Map.of());
        PaneConversations twice = once.observe(Set.of(P1), Map.of());

        // then
        assertThat(once.byPane()).isEqualTo(Map.of(P1, C1));
        assertThat(twice.byPane()).isEmpty();
        assertThat(PaneConversations.MISSES_TO_FORGET).isEqualTo(2);
    }

    @Test
    @DisplayName("한 번 안 보였다가 다시 보이면 안 보인 횟수를 처음부터 센다")
    void seenAgainResetsMisses() {
        // given
        PaneConversations missed =
                PaneConversations.empty().observe(Set.of(P1), Map.of(P1, C1)).observe(Set.of(P1), Map.of());

        // when
        PaneConversations next = missed.observe(Set.of(P1), Map.of(P1, C1)).observe(Set.of(P1), Map.of());

        // then
        assertThat(next.byPane()).isEqualTo(Map.of(P1, C1));
    }

    @Test
    @DisplayName("판정하지 않은 창(셸이 끝났거나 볼 수 없는 환경)은 그대로 둔다")
    void unjudgedPanesKeep() {
        // given
        PaneConversations seen = PaneConversations.empty().observe(Set.of(P1), Map.of(P1, C1));

        // when
        PaneConversations next =
                seen.observe(Set.of(P2), Map.of()).observe(Set.of(P2), Map.of()).observe(Set.of(P2), Map.of());

        // then
        assertThat(next.byPane()).isEqualTo(Map.of(P1, C1));
    }

    @Test
    @DisplayName("이어 열려고 심은 대화는 보이지 않아도 기다린다 — claude 가 뜨기 전에 지우지 않게")
    void seededWaits() {
        // given
        PaneConversations seeded = PaneConversations.empty().seed(P1, C1);

        // when
        PaneConversations next = seeded.observe(Set.of(P1), Map.of())
                .observe(Set.of(P1), Map.of())
                .observe(Set.of(P1), Map.of());

        // then
        assertThat(next.byPane()).isEqualTo(Map.of(P1, C1));
        assertThat(next.waiting(P1)).isTrue();
    }

    @Test
    @DisplayName("심은 대화가 확인에서 보이면 기다림이 풀린다 — 그 뒤로는 두 번 안 보이면 지운다")
    void seededSeenStopsWaiting() {
        // given
        PaneConversations seeded = PaneConversations.empty().seed(P1, C1);

        // when
        PaneConversations seen = seeded.observe(Set.of(P1), Map.of(P1, C1));
        PaneConversations gone = seen.observe(Set.of(P1), Map.of()).observe(Set.of(P1), Map.of());

        // then
        assertThat(seen.waiting(P1)).isFalse();
        assertThat(gone.byPane()).isEmpty();
    }

    @Test
    @DisplayName("기다림을 끝내면(settle) 그 뒤 두 번 안 보일 때 지운다 — 이어 열기가 실패해 claude 가 끝난 경우")
    void settledSeedIsForgotten() {
        // given
        PaneConversations settled = PaneConversations.empty().seed(P1, C1).settle(P1);

        // when
        PaneConversations next = settled.observe(Set.of(P1), Map.of()).observe(Set.of(P1), Map.of());

        // then
        assertThat(settled.byPane()).isEqualTo(Map.of(P1, C1));
        assertThat(next.byPane()).isEmpty();
    }

    @Test
    @DisplayName("이어 열지 않기로 하면(drop) 그 창의 대화를 지운다. 없는 창은 그대로다")
    void dropRemoves() {
        // given
        PaneConversations seeded = PaneConversations.empty().seed(P1, C1);

        // when
        PaneConversations next = seeded.drop(P1).drop(P2);

        // then
        assertThat(next.byPane()).isEmpty();
        assertThat(next.waiting(P1)).isFalse();
    }

    @Test
    @DisplayName("보인 창은 판정한 창 목록에 없어도 판정한 것으로 본다")
    void seenCountsAsJudged() {
        // when
        PaneConversations next = PaneConversations.empty().observe(Set.of(), Map.of(P2, C2));

        // then
        assertThat(next.byPane()).isEqualTo(Map.of(P2, C2));
    }

    @Test
    @DisplayName("기다리는 창은 대화가 있는 창이어야 한다")
    void waitingMustHaveConversation() {
        assertThatIllegalArgumentException().isThrownBy(() -> new PaneConversations(Map.of(), Set.of(P1), Map.of()));
    }

    @Test
    @DisplayName("바뀐 것이 없으면 같은 값이다 — 저장 · 알림 비교가 맞게")
    void unchangedIsEqual() {
        // given
        PaneConversations seen = PaneConversations.empty().observe(Set.of(P1), Map.of(P1, C1));

        // then
        assertThat(seen.observe(Set.of(P1), Map.of(P1, C1))).isEqualTo(seen);
    }
}
