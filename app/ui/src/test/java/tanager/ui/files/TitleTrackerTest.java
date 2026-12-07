package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.domain.history.ConversationId;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;

/** 산출물 · Claude 데이터 화면의 대화 이름을 대화 목록과 Tanager 표시 정보에서 맞춘다(#408). */
class TitleTrackerTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ConversationId ID = new ConversationId("c1");
    private static final PastConversation TALK =
            ConversationTitlesTest.conversation(UBUNTU, ID, Optional.of("요약"), Optional.of("도구 이름"));
    private static final WorkHistory EMPTY = WorkHistory.empty(HistoryPolicy.DEFAULT);

    private final TitleTracker tracker = new TitleTracker();

    private static WorkHistory renamed(WorkHistory history, String name) {
        return history.renameConversation(TALK.key(), Optional.of(name)).value().orElseThrow();
    }

    private static AppEvent listed() {
        return new AppEvent.ConversationsChanged(ConversationTitlesTest.listed(TALK));
    }

    @Test
    @DisplayName("처음에는 아는 이름이 없고, 대화 목록이 오면 /rename 이름 · 요약으로 보인다")
    void conversationsGiveNames() {
        assertThat(tracker.current()).isEqualTo(ConversationTitles.NONE);

        // when
        Optional<ConversationTitles> next = tracker.accept(listed());

        // then
        assertThat(next)
                .hasValueSatisfying(titles -> assertThat(titles.of(UBUNTU, ID)).contains("도구 이름"));
        assertThat(tracker.current()).isEqualTo(next.orElseThrow());
    }

    @Test
    @DisplayName("Given 사이드바에서 대화 이름을 \"로그인 버그\" 로 바꿨다 When 이력이 바뀌었다고 온다 Then 새 이름을 준다")
    void renameReachesTheScreens() {
        // given
        tracker.accept(listed());

        // when
        Optional<ConversationTitles> next = tracker.accept(new AppEvent.HistoryChanged(renamed(EMPTY, "로그인 버그")));

        // then
        assertThat(next)
                .hasValueSatisfying(titles -> assertThat(titles.of(UBUNTU, ID)).contains("로그인 버그"));
    }

    @Test
    @DisplayName("Given 이름을 지웠다 When 이력이 바뀌었다고 온다 Then /rename 이름으로 돌아간다")
    void clearedNameFallsBack() {
        // given
        tracker.accept(listed());
        WorkHistory named = renamed(EMPTY, "로그인 버그");
        tracker.accept(new AppEvent.HistoryChanged(named));

        // when
        WorkHistory cleared =
                named.renameConversation(TALK.key(), Optional.empty()).value().orElseThrow();
        Optional<ConversationTitles> next = tracker.accept(new AppEvent.HistoryChanged(cleared));

        // then
        assertThat(next)
                .hasValueSatisfying(titles -> assertThat(titles.of(UBUNTU, ID)).contains("도구 이름"));
    }

    @Test
    @DisplayName("보관하면 새 값을 준다 — 화면이 흐리게 다시 그린다")
    void archiveReachesTheScreens() {
        // given
        tracker.accept(listed());

        // when
        Optional<ConversationTitles> next =
                tracker.accept(new AppEvent.HistoryChanged(EMPTY.archiveConversation(TALK.key(), true)));

        // then
        assertThat(next)
                .hasValueSatisfying(
                        titles -> assertThat(titles.archived(UBUNTU, ID)).isTrue());
    }

    @Test
    @DisplayName("이름 · 보관이 그대로인 이력 변화(경로 방문 등)나 같은 대화 목록은 아무것도 주지 않는다 — 화면을 다시 그리지 않는다")
    void unchangedGivesNothing() {
        // given
        tracker.accept(listed());
        WorkHistory named = renamed(EMPTY, "로그인 버그");
        tracker.accept(new AppEvent.HistoryChanged(named));
        WorkHistory visited =
                named.recordVisit(WorkspacePath.of(UBUNTU, "/w/b").value().orElseThrow(), Instant.EPOCH);

        // when · then
        assertThat(tracker.accept(new AppEvent.HistoryChanged(visited))).isEmpty();
        assertThat(tracker.accept(listed())).isEmpty();
        assertThat(tracker.accept(new AppEvent.MissingPathsChanged(Set.of()))).isEmpty();
        assertThat(tracker.current().of(UBUNTU, ID)).contains("로그인 버그");
    }

    @Test
    @DisplayName("표시 정보가 대화 목록보다 먼저 와도 목록이 오면 바꾼 이름으로 보인다 — 시작할 때 순서가 정해져 있지 않다")
    void labelsBeforeConversations() {
        // given
        assertThat(tracker.accept(new AppEvent.HistoryChanged(renamed(EMPTY, "로그인 버그"))))
                .isEmpty();

        // when
        Optional<ConversationTitles> next = tracker.accept(listed());

        // then
        assertThat(next)
                .hasValueSatisfying(titles -> assertThat(titles.of(UBUNTU, ID)).contains("로그인 버그"));
        assertThat(tracker.accept(new AppEvent.ConversationsChanged(Map.of()))).isPresent();
    }
}
