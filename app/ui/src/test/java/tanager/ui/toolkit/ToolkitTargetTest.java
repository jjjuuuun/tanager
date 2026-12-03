package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ConversationScope;
import tanager.ui.toolkit.ToolkitTarget.Signal;

/** 도구함이 무엇을 보일지(#217). 바뀌면 새 대상, 그대로면 empty(다시 묻지 않는다). */
class ToolkitTargetTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath A = path("/home/me/a");
    private static final WorkspacePath B = path("/home/me/b");
    private static final WorkspacePath C = path("/home/me/c");

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    @Test
    @DisplayName("사이드바에서 폴더 · 세션을 고르면 그 경로가 대상이다")
    void selectionBecomesTarget() {
        // when
        Optional<WorkspacePath> first = ToolkitTarget.next(Optional.empty(), new Signal.Selected(A));
        Optional<WorkspacePath> second = ToolkitTarget.next(Optional.of(A), new Signal.Selected(B));

        // then
        assertThat(first).contains(A);
        assertThat(second).contains(B);
    }

    @Test
    @DisplayName("대화를 골라도 도구함 대상은 그 폴더다 — 같은 폴더의 대화 사이를 오가면 다시 묻지 않는다(#353)")
    void conversationIsItsFolder() {
        // given
        Signal talk = new Signal.Selected(new ConversationScope(A, Optional.of(new ConversationId("c1"))));

        // when · then
        assertThat(ToolkitTarget.next(Optional.of(B), talk)).contains(A);
        assertThat(ToolkitTarget.next(Optional.of(A), talk)).isEmpty();
    }

    @Test
    @DisplayName("같은 경로를 다시 고르면 다시 묻지 않는다")
    void sameSelectionIsIgnored() {
        // when
        Optional<WorkspacePath> next = ToolkitTarget.next(Optional.of(A), new Signal.Selected(A));

        // then
        assertThat(next).isEmpty();
    }

    @Test
    @DisplayName("창 포커스가 바뀌면 그 창의 cwd, 모르면 대상 그대로다")
    void focusFollowsPaneCwd() {
        // when
        Optional<WorkspacePath> known = ToolkitTarget.next(Optional.of(A), new Signal.Focused(Optional.of(B)));
        Optional<WorkspacePath> unknown = ToolkitTarget.next(Optional.of(A), new Signal.Focused(Optional.empty()));

        // then
        assertThat(known).contains(B);
        assertThat(unknown).isEmpty();
    }

    @Test
    @DisplayName("포커스 창이 cd 로 옮기면 새 cwd, 다른 창의 cd 는 대상을 바꾸지 않는다")
    void focusedPaneCdMovesTarget() {
        // when
        Optional<WorkspacePath> focused = ToolkitTarget.next(Optional.of(B), new Signal.Moved(true, C));
        Optional<WorkspacePath> other = ToolkitTarget.next(Optional.of(B), new Signal.Moved(false, C));
        Optional<WorkspacePath> same = ToolkitTarget.next(Optional.of(C), new Signal.Moved(true, C));

        // then
        assertThat(focused).contains(C);
        assertThat(other).isEmpty();
        assertThat(same).isEmpty();
    }
}
