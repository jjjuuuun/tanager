package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.domain.history.Alias;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationKey;
import tanager.domain.history.ConversationLabel;
import tanager.domain.history.HistoryError;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.HistoryTree;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.TreeNode;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;

/** 사이드바가 대화 이름을 바꾸고 보관하는 입구(#377). 이력의 대화 표시 정보만 바꾸고 HistoryChanged 로 저장 · 다시 그리기를 부른다. */
class ConversationLabelUseCasesTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ImportOrigin ORIGIN = new ImportOrigin(VisitSource.CLAUDE_CODE, WIN);
    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");
    private static final WorkspacePath WORK =
            WorkspacePath.of(WIN, "C:\\work").value().orElseThrow();
    private static final PastConversation TALK =
            new PastConversation(VisitSource.CLAUDE_CODE, new ConversationId("c1"), WORK, Optional.of("요약"), T0);

    private final List<AppEvent> events = new ArrayList<>();

    private StateActor actor() {
        WorkHistory history = WorkHistory.empty(HistoryPolicy.DEFAULT).recordVisit(WORK, T0);
        StateActor actor = new StateActor(
                AppState.initial(history).withConversations(Map.of(ORIGIN, List.of(TALK))), Runnable::run);
        actor.subscribe(events::add);
        return actor;
    }

    private static <T> Result<T, HistoryError> join(CompletionStage<Result<T, HistoryError>> stage) {
        return stage.toCompletableFuture().join();
    }

    private static TreeNode.Folder work(HistoryTree tree) {
        return (TreeNode.Folder) tree.environments().getFirst().children().getFirst();
    }

    @Test
    @DisplayName("이름을 바꾸면 이력에 남고 HistoryChanged 가 한 번 나가며, 트리에 그 이름이 보인다")
    void renameShowsInTree() {
        // given
        StateActor state = actor();

        // when
        Result<ConversationLabel, HistoryError> result =
                join(new HistoryManager(state).renameConversation(TALK.key(), Optional.of("로그인 버그")));

        // then
        assertThat(result.value()).contains(new ConversationLabel(Optional.of(new Alias("로그인 버그")), false));
        assertThat(state.snapshot()
                        .history()
                        .conversationLabels()
                        .of(TALK.key())
                        .name())
                .contains(new Alias("로그인 버그"));
        assertThat(events).hasSize(1).first().isInstanceOf(AppEvent.HistoryChanged.class);
        TreeNode.Conversation row = (TreeNode.Conversation)
                work(new HistoryTreeQuery(state).tree("", false)).children().getFirst();
        assertThat(row.label()).contains("로그인 버그");
    }

    @Test
    @DisplayName("틀린 이름은 거부하고 상태 · 이벤트는 그대로다")
    void invalidNameRejected() {
        // given
        StateActor state = actor();

        // when
        Result<ConversationLabel, HistoryError> result =
                join(new HistoryManager(state).renameConversation(TALK.key(), Optional.of("가".repeat(65))));

        // then
        assertThat(result.error()).containsInstanceOf(HistoryError.InvalidAlias.class);
        assertThat(state.snapshot().history().conversationLabels().labels()).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("가져온 목록에 없는 대화는 거부한다 — 다른 환경의 같은 ID 도 없는 대화다")
    void unknownConversationRejected() {
        // given
        StateActor state = actor();
        ConversationKey otherEnv = new ConversationKey(
                new ImportOrigin(VisitSource.CLAUDE_CODE, new ShellEnvironment.Wsl("Ubuntu")), TALK.id());

        // when
        Result<ConversationLabel, HistoryError> result =
                join(new HistoryManager(state).archiveConversation(otherEnv, true));

        // then
        assertThat(result.error()).contains(new HistoryError.ConversationNotFound(otherEnv));
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("보관하면 트리 · 대화 수에서 빠지고, 보관한 대화 보기로 보이며, 꺼내면 다시 보인다")
    void archiveAndRestore() {
        // given
        StateActor state = actor();
        HistoryManager manager = new HistoryManager(state);
        HistoryTreeQuery query = new HistoryTreeQuery(state);

        // when
        join(manager.archiveConversation(TALK.key(), true));
        TreeNode.Folder archived = work(query.tree("", false));
        TreeNode.Folder shown = work(query.tree("", false, Map.of(), Set.of(WORK)));
        join(manager.archiveConversation(TALK.key(), false));
        TreeNode.Folder restored = work(query.tree("", false));

        // then
        assertThat(archived.children()).isEmpty();
        assertThat(archived.conversations()).isZero();
        assertThat(archived.archived()).isEqualTo(1);
        assertThat(shown.children())
                .singleElement()
                .satisfies(
                        n -> assertThat(((TreeNode.Conversation) n).archived()).isTrue());
        assertThat(restored.children()).hasSize(1);
        assertThat(restored.conversations()).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 그 상태면 이벤트를 내지 않는다")
    void unchangedEmitsNothing() {
        // given
        StateActor state = actor();

        // when
        Result<ConversationLabel, HistoryError> result =
                join(new HistoryManager(state).archiveConversation(TALK.key(), false));

        // then
        assertThat(result.value()).contains(ConversationLabel.NONE);
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("보관한 대화가 이 앱의 창에서 실행 중이면 트리에 보관 표시와 함께 남는다")
    void runningArchivedVisible() {
        // given
        StateActor state = actor();
        join(new HistoryManager(state).archiveConversation(TALK.key(), true));
        state.submit(current ->
                new tanager.application.state.Transition<>(current.withRunning(Set.of(TALK.ref())), List.of(), true));

        // when
        TreeNode.Folder folder = work(new HistoryTreeQuery(state).tree("", false));

        // then
        assertThat(folder.children()).singleElement().satisfies(n -> {
            TreeNode.Conversation row = (TreeNode.Conversation) n;
            assertThat(row.running()).isTrue();
            assertThat(row.archived()).isTrue();
        });
    }
}
