package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.VisitSource;
import tanager.domain.shared.PaneId;

/** 기다림 표시를 어디에 그릴지(#375): 창 머리줄 · 그 창이 있는 탭 · 그 창의 대화. 사용자가 보고 있는 창은 바로 본 것으로 한다. */
class AwaitingMarksTest {
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final PaneId P3 = new PaneId("p3");
    private static final ConversationRef TALK = new ConversationRef(VisitSource.CLAUDE_CODE, new ConversationId("c1"));
    private static final ConversationRef OTHER = new ConversationRef(VisitSource.CLAUDE_CODE, new ConversationId("c2"));

    private final AwaitingMarks marks = new AwaitingMarks();

    @Test
    @DisplayName("다른 창 B 를 보고 있으면 기다리는 창 A 에 표시가 보인다")
    void otherPaneShowsMark() {
        // when
        Optional<PaneId> seen = marks.awaitingChanged(Set.of(P1), Optional.of(P2));

        // then
        assertThat(seen).isEmpty();
        assertThat(marks.pane(P1)).isTrue();
        assertThat(marks.pane(P2)).isFalse();
    }

    @Test
    @DisplayName("지금 보고 있는 창이 기다리면 표시하지 않고 바로 본 것으로 알린다")
    void lookedAtPaneIsSeenAtOnce() {
        // when
        Optional<PaneId> seen = marks.awaitingChanged(Set.of(P1, P2), Optional.of(P2));

        // then
        assertThat(seen).contains(P2);
        assertThat(marks.pane(P2)).isFalse();
        assertThat(marks.pane(P1)).isTrue();
    }

    @Test
    @DisplayName("앱이 포커스를 잃었으면(보는 창 없음) 포커스 창도 표시한다")
    void inactiveAppShowsFocusedPaneToo() {
        // when
        Optional<PaneId> seen = marks.awaitingChanged(Set.of(P1), Optional.empty());

        // then
        assertThat(seen).isEmpty();
        assertThat(marks.pane(P1)).isTrue();
    }

    @Test
    @DisplayName("기다리는 창에 포커스를 주면 표시가 사라지고 본 것으로 알린다")
    void lookingAtAwaitingPaneClearsIt() {
        // given
        marks.awaitingChanged(Set.of(P1), Optional.of(P2));

        // when
        Optional<PaneId> seen = marks.looked(Optional.of(P1));

        // then
        assertThat(seen).contains(P1);
        assertThat(marks.pane(P1)).isFalse();
    }

    @Test
    @DisplayName("기다리지 않는 창을 보면 아무것도 알리지 않는다")
    void lookingAtOtherPaneSeesNothing() {
        // given
        marks.awaitingChanged(Set.of(P1), Optional.of(P2));

        // then
        assertThat(marks.looked(Optional.of(P3))).isEmpty();
        assertThat(marks.looked(Optional.empty())).isEmpty();
        assertThat(marks.pane(P1)).isTrue();
    }

    @Test
    @DisplayName("기다리는 창이 하나라도 든 탭에 표시한다")
    void tabWithAwaitingPaneIsMarked() {
        // given
        marks.awaitingChanged(Set.of(P1), Optional.empty());

        // then
        assertThat(marks.tab(List.of(P2, P1))).isTrue();
        assertThat(marks.tab(List.of(P2, P3))).isFalse();
    }

    @Test
    @DisplayName("기다리는 창에서 도는 대화에 표시한다 — 다른 창의 대화는 아니다")
    void conversationOfAwaitingPaneIsMarked() {
        // given
        marks.conversationsChanged(Map.of(P1, TALK, P2, OTHER));

        // when
        marks.awaitingChanged(Set.of(P1), Optional.empty());

        // then
        assertThat(marks.conversations()).containsExactly(TALK);
    }

    @Test
    @DisplayName("창별 대화가 나중에 알려져도 표시한다")
    void conversationsArrivingLaterAreMarked() {
        // given
        marks.awaitingChanged(Set.of(P1), Optional.empty());

        // when
        marks.conversationsChanged(Map.of(P1, TALK));

        // then
        assertThat(marks.conversations()).containsExactly(TALK);
    }

    @Test
    @DisplayName("상태가 기다림을 풀면 모든 표시가 사라진다")
    void clearingRemovesEverything() {
        // given
        marks.conversationsChanged(Map.of(P1, TALK));
        marks.awaitingChanged(Set.of(P1), Optional.empty());

        // when
        marks.awaitingChanged(Set.of(), Optional.empty());

        // then
        assertThat(marks.pane(P1)).isFalse();
        assertThat(marks.tab(List.of(P1))).isFalse();
        assertThat(marks.conversations()).isEmpty();
    }

    @Test
    @DisplayName("본 것으로 알린 창이 다시 기다리면 다시 표시한다")
    void awaitingAgainAfterSeenShowsAgain() {
        // given
        marks.awaitingChanged(Set.of(P1), Optional.empty());
        marks.looked(Optional.of(P1));
        marks.awaitingChanged(Set.of(), Optional.empty());

        // when
        marks.awaitingChanged(Set.of(P1), Optional.of(P2));

        // then
        assertThat(marks.pane(P1)).isTrue();
    }

    @Test
    @DisplayName("같은 기다림이 다시 알려지면 표시 중인 창은 그대로다 — 화면이 다시 그리지 않을 수 있다")
    void sameAwaitingKeepsShown() {
        // given
        marks.awaitingChanged(Set.of(P1), Optional.of(P2));
        Set<PaneId> before = marks.shown();

        // when
        marks.awaitingChanged(Set.of(P1), Optional.of(P2));

        // then
        assertThat(marks.shown()).isEqualTo(before).containsExactly(P1);
    }
}
