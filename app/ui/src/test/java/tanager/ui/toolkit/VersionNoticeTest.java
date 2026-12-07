package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.CheckToolVersionsUseCase;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.OutdatedTool;
import tanager.domain.toolkit.ToolVersion;
import tanager.ui.toolkit.ToolkitController.ToolkitScreen;

/** 도구함 대상의 환경이 바뀌거나 다시 읽을 때 버전 확인을 묻고, 지금 대상의 답만 보인다(#392). */
class VersionNoticeTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final WorkspacePath WIN_WORK =
            WorkspacePath.of(WIN, "C:\\work").value().orElseThrow();
    private static final WorkspacePath WIN_OTHER =
            WorkspacePath.of(WIN, "C:\\other").value().orElseThrow();
    private static final OutdatedTool OLD_WIN =
            new OutdatedTool(Items.CLAUDE, WIN, new ToolVersion(2, 1, 275), new ToolVersion(2, 1, 200));
    private static final OutdatedTool OLD_UBUNTU =
            new OutdatedTool(Items.CLAUDE, Items.UBUNTU, new ToolVersion(2, 1, 275), new ToolVersion(2, 1, 100));

    /** 물은 환경을 기록하고 답은 테스트가 정한다. */
    private static final class FakeCheck implements CheckToolVersionsUseCase {
        final List<ShellEnvironment> asked = new ArrayList<>();
        final List<CompletableFuture<List<OutdatedTool>>> answers = new ArrayList<>();

        @Override
        public CompletionStage<List<OutdatedTool>> outdated(ShellEnvironment env) {
            asked.add(env);
            CompletableFuture<List<OutdatedTool>> answer = new CompletableFuture<>();
            answers.add(answer);
            return answer;
        }
    }

    private final FakeCheck check = new FakeCheck();
    private final List<List<OutdatedTool>> shown = new ArrayList<>();
    private final VersionNotice notice = new VersionNotice(check, Runnable::run, shown::add);

    private static ToolkitScreen loading(WorkspacePath path) {
        return new ToolkitScreen(Optional.of(path), Optional.empty(), true, false);
    }

    private static ToolkitScreen loaded(WorkspacePath path) {
        return new ToolkitScreen(Optional.of(path), Optional.empty(), false, false);
    }

    @Test
    @DisplayName("대상이 생기면 그 환경을 묻고 답을 보인다")
    void newTarget_asksAndShows() {
        // when
        notice.screen(loading(WIN_WORK));
        check.answers.getFirst().complete(List.of(OLD_WIN));

        // then
        assertThat(check.asked).containsExactly(WIN);
        assertThat(shown.getLast()).containsExactly(OLD_WIN);
    }

    @Test
    @DisplayName("같은 읽기의 진행 화면에는 다시 묻지 않고, 새 읽기가 시작되면 다시 묻는다")
    void sameQuery_asksOnce_newQuery_asksAgain() {
        // when
        notice.screen(loading(WIN_WORK));
        notice.screen(new ToolkitScreen(Optional.of(WIN_WORK), Optional.empty(), true, true));
        notice.screen(loaded(WIN_WORK));
        notice.screen(loading(WIN_OTHER));

        // then
        assertThat(check.asked).containsExactly(WIN, WIN);
    }

    @Test
    @DisplayName("늦게 온 이전 환경의 답은 버린다")
    void envChanged_ignoresStaleAnswer() {
        // given
        notice.screen(loading(WIN_WORK));

        // when
        notice.screen(loading(Items.WORK));
        check.answers.getFirst().complete(List.of(OLD_WIN));
        check.answers.get(1).complete(List.of(OLD_UBUNTU));

        // then
        assertThat(check.asked).containsExactly(WIN, Items.UBUNTU);
        assertThat(shown).containsExactly(List.of(OLD_UBUNTU));
    }

    @Test
    @DisplayName("다른 환경으로 바뀌면 보이던 띠를 바로 비운다")
    void envChanged_clearsShownBanner() {
        // given
        notice.screen(loading(WIN_WORK));
        check.answers.getFirst().complete(List.of(OLD_WIN));

        // when
        notice.screen(loading(Items.WORK));

        // then
        assertThat(shown).containsExactly(List.of(OLD_WIN), List.of());
    }

    @Test
    @DisplayName("대상이 없으면 묻지 않고 띠를 비운다")
    void noTarget_clears() {
        // given
        notice.screen(loading(WIN_WORK));
        check.answers.getFirst().complete(List.of(OLD_WIN));

        // when
        notice.screen(ToolkitScreen.NONE);

        // then
        assertThat(check.asked).containsExactly(WIN);
        assertThat(shown.getLast()).isEmpty();
    }

    @Test
    @DisplayName("확인이 실패하면 아무것도 보이지 않는다")
    void failure_showsNothing() {
        // when
        notice.screen(loading(WIN_WORK));
        check.answers.getFirst().completeExceptionally(new IllegalStateException("종료 중"));

        // then
        assertThat(shown).allSatisfy(list -> assertThat(list).isEmpty());
    }
}
