package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ConversationScope;
import tanager.ui.toolkit.ToolkitTarget.Signal;

/** 산출물 · Claude 데이터가 무엇을 보일지(#353). 바뀌면 새 대상, 그대로면 empty(다시 읽지 않는다). */
class ScopeTargetTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath A = path("/home/user/a");
    private static final WorkspacePath B = path("/home/user/b");
    private static final ConversationScope FOLDER_A = ConversationScope.of(A);
    private static final ConversationScope FOLDER_B = ConversationScope.of(B);
    private static final ConversationScope ONE = new ConversationScope(A, Optional.of(new ConversationId("c1")));
    private static final ConversationScope TWO = new ConversationScope(A, Optional.of(new ConversationId("c2")));

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private static Optional<ConversationScope> next(ConversationScope current, Signal signal) {
        return ScopeTarget.next(Optional.of(current), signal);
    }

    @Test
    @DisplayName("사이드바에서 고른 폴더 · 대화가 대상이다 — 같은 폴더의 다른 대화 · 폴더 자체로도 바뀐다")
    void selectionBecomesTarget() {
        assertThat(ScopeTarget.next(Optional.empty(), new Signal.Selected(ONE))).contains(ONE);
        assertThat(next(ONE, new Signal.Selected(TWO))).contains(TWO);
        assertThat(next(ONE, new Signal.Selected(FOLDER_A))).contains(FOLDER_A);
        assertThat(next(FOLDER_A, new Signal.Selected(ONE))).contains(ONE);
        assertThat(next(ONE, new Signal.Selected(ONE))).isEmpty();
    }

    @Test
    @DisplayName("대화를 고른 뒤 같은 폴더의 창 포커스 · cd, 경로를 모르는 창, 다른 창의 cd 는 대화 대상을 지킨다")
    void sameFolderKeepsConversation() {
        assertThat(next(ONE, new Signal.Focused(Optional.of(A)))).isEmpty();
        assertThat(next(ONE, new Signal.Focused(Optional.empty()))).isEmpty();
        assertThat(next(ONE, new Signal.Moved(true, A))).isEmpty();
        assertThat(next(ONE, new Signal.Moved(false, B))).isEmpty();
    }

    @Test
    @DisplayName("다른 폴더의 창에 포커스하거나 그 창이 cd 로 옮기면 그 폴더로 바뀐다")
    void otherFolderReplacesConversation() {
        assertThat(next(ONE, new Signal.Focused(Optional.of(B)))).contains(FOLDER_B);
        assertThat(next(ONE, new Signal.Moved(true, B))).contains(FOLDER_B);
    }
}
