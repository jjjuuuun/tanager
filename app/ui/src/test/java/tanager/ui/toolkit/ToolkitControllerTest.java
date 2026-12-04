package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.ui.toolkit.Items.item;
import static tanager.ui.toolkit.Items.path;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.QueryToolkitUseCase.Freshness;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;
import tanager.ui.toolkit.ToolkitController.ToolkitScreen;
import tanager.ui.toolkit.ToolkitTarget.Signal;

/** 도구함 조회 흐름(#217, NFR-07): 늦게 온 이전 응답은 버리고, 150ms 를 넘길 때만 진행 표시를 보인다. 가짜 시계 · 바로 도는 실행기. */
class ToolkitControllerTest {
    private static final WorkspacePath A = path("/home/me/a");
    private static final WorkspacePath B = path("/home/me/b");

    private final FakeToolkitQuery query = new FakeToolkitQuery();
    private final ManualDelay delay = new ManualDelay();
    private final List<ToolkitScreen> screens = new ArrayList<>();
    private final ToolkitController controller = new ToolkitController(query, Runnable::run, delay, screens::add);

    private static ToolkitView viewOf(WorkspacePath path, String skill) {
        return new ToolkitView(path, List.of(item(ToolkitKind.SKILL, skill, ToolkitScope.PROJECT)), List.of());
    }

    private ToolkitScreen last() {
        return screens.getLast();
    }

    @Test
    @DisplayName("사이드바에서 폴더를 고르면 그 경로를 지난 결과 재사용으로 묻고, 같은 경로를 다시 고르면 묻지 않는다")
    void selectionQueriesOnce() {
        // when
        controller.signal(new Signal.Selected(A));
        controller.signal(new Signal.Selected(A));

        // then
        assertThat(query.calls()).containsExactly(new FakeToolkitQuery.Call(A, Freshness.REUSE_IF_UNCHANGED));
        assertThat(last().target()).contains(A);
        assertThat(last().loading()).isTrue();
    }

    @Test
    @DisplayName("a 조회가 끝나기 전에 b 를 고르면 a 의 응답은 버리고 b 만 보인다")
    void lateResponseIsDropped() {
        // given
        controller.signal(new Signal.Selected(A));
        controller.signal(new Signal.Selected(B));

        // when
        query.complete(A, viewOf(A, "from-a"));

        // then
        assertThat(last().view()).isEmpty();
        assertThat(last().target()).contains(B);

        // when
        query.complete(B, viewOf(B, "from-b"));

        // then
        assertThat(last().view()).map(ToolkitView::path).contains(B);
        assertThat(last().loading()).isFalse();
    }

    @Test
    @DisplayName("응답이 100ms 에 오면 진행 표시가 한 번도 보이지 않는다")
    void fastResponseShowsNoProgress() {
        // given
        controller.signal(new Signal.Selected(A));

        // when
        delay.advance(Duration.ofMillis(100));
        query.complete(A, viewOf(A, "a"));
        delay.advance(Duration.ofMillis(100));

        // then
        assertThat(screens).noneMatch(ToolkitScreen::progress);
        assertThat(last().view()).isPresent();
    }

    @Test
    @DisplayName("응답이 800ms 면 150ms 뒤 진행 표시가 보이고 이전 내용은 남는다. 응답이 오면 진행 표시가 사라진다")
    void slowResponseShowsProgressAfter150ms() {
        // given
        controller.signal(new Signal.Selected(A));
        query.complete(A, viewOf(A, "a"));
        controller.signal(new Signal.Selected(B));

        // when
        delay.advance(Duration.ofMillis(149));

        // then
        assertThat(last().progress()).isFalse();

        // when
        delay.advance(Duration.ofMillis(1));

        // then
        assertThat(last().progress()).isTrue();
        assertThat(last().view()).map(ToolkitView::path).contains(A);

        // when
        delay.advance(Duration.ofMillis(650));
        query.complete(B, viewOf(B, "b"));

        // then
        assertThat(last().progress()).isFalse();
        assertThat(last().view()).map(ToolkitView::path).contains(B);
    }

    @Test
    @DisplayName("창 A → B 로 포커스하면 b, B 에서 cd 하면 새 경로를 묻는다")
    void focusAndCdFollowTarget() {
        // given
        WorkspacePath c = path("/home/me/c");

        // when
        controller.signal(new Signal.Focused(Optional.of(A)));
        controller.signal(new Signal.Focused(Optional.of(B)));
        controller.signal(new Signal.Moved(true, c));
        controller.signal(new Signal.Moved(false, A));

        // then
        assertThat(query.calls()).extracting(FakeToolkitQuery.Call::path).containsExactly(A, B, c);
    }

    @Test
    @DisplayName("새로고침은 지금 대상을 늘 다시 읽는다. 대상이 없으면 아무 일도 없다")
    void refreshForcesCurrentTarget() {
        // when
        controller.refresh();
        controller.signal(new Signal.Selected(A));
        controller.refresh();

        // then
        assertThat(query.calls())
                .containsExactly(
                        new FakeToolkitQuery.Call(A, Freshness.REUSE_IF_UNCHANGED),
                        new FakeToolkitQuery.Call(A, Freshness.FORCE));
    }

    @Test
    @DisplayName("조회가 예외로 끝나면(종료 중) 읽는 중을 끝내고 이전 내용을 둔다")
    void failureKeepsPreviousView() {
        // given
        controller.signal(new Signal.Selected(A));
        query.complete(A, viewOf(A, "a"));
        controller.refresh();

        // when
        query.fail(A);

        // then
        assertThat(last().loading()).isFalse();
        assertThat(last().progress()).isFalse();
        assertThat(last().view()).map(ToolkitView::path).contains(A);
    }

    @Test
    @DisplayName("같은 대상에서 창 포커스가 바뀌거나 메인 창이 활성화되면 지난 결과 재사용 조회가 한 번 간다(FR-TK-08)")
    void recheckSameTargetQueriesOnceWithReuse() {
        // given
        controller.signal(new Signal.Selected(A));
        query.complete(A, viewOf(A, "a"));

        // when
        controller.signal(new Signal.Focused(Optional.of(A)));
        controller.recheck();

        // then
        assertThat(query.calls())
                .containsExactly(
                        new FakeToolkitQuery.Call(A, Freshness.REUSE_IF_UNCHANGED),
                        new FakeToolkitQuery.Call(A, Freshness.REUSE_IF_UNCHANGED));
    }

    @Test
    @DisplayName("다시 읽기는 조회 중이거나 대상이 없으면 묻지 않는다 — 대상이 바뀐 포커스 뒤에 겹쳐 묻지 않게")
    void recheckSkipsWhileLoadingOrWithoutTarget() {
        // when
        controller.recheck();
        controller.signal(new Signal.Focused(Optional.of(B)));
        controller.recheck();

        // then
        assertThat(query.calls()).containsExactly(new FakeToolkitQuery.Call(B, Freshness.REUSE_IF_UNCHANGED));
    }

    @Test
    @DisplayName("새로고침 중에 두 번 눌러도 조회는 하나이고, 읽는 동안 진행 표시다")
    void refreshTwiceWhileLoadingQueriesOnce() {
        // given
        controller.signal(new Signal.Selected(A));
        query.complete(A, viewOf(A, "a"));

        // when
        controller.refresh();
        delay.advance(Duration.ofMillis(200));
        controller.refresh();

        // then
        assertThat(query.calls())
                .containsExactly(
                        new FakeToolkitQuery.Call(A, Freshness.REUSE_IF_UNCHANGED),
                        new FakeToolkitQuery.Call(A, Freshness.FORCE));
        assertThat(last().progress()).isTrue();

        // when
        query.complete(A, viewOf(A, "a2"));
        controller.refresh();

        // then
        assertThat(query.calls()).hasSize(3);
    }

    @Test
    @DisplayName("조회가 10초를 넘기면 '아직 읽는 중'으로 다시 그리고, 답이 오면 풀린다 — 그 전에 다른 대상으로 바꾸면 이전 타이머는 무시한다(#387)")
    void slowQueryIsMarked() {
        // given
        controller.signal(new Signal.Selected(A));
        delay.advance(Duration.ofSeconds(5));
        controller.signal(new Signal.Selected(B));

        // when — A 의 10초가 지났다
        delay.advance(Duration.ofSeconds(5));

        // then
        assertThat(last().slow()).isFalse();
        assertThat(last().target()).contains(B);

        // when — B 의 10초
        delay.advance(Duration.ofSeconds(5));

        // then
        assertThat(last().slow()).isTrue();
        assertThat(last().progress()).isTrue();

        // when
        query.complete(B, viewOf(B, "b"));

        // then
        assertThat(last().slow()).isFalse();
        assertThat(last().loading()).isFalse();
    }

    @Test
    @DisplayName("10초 안에 답이 오면 '아직 읽는 중'은 한 번도 보이지 않는다(#387)")
    void fastQueryIsNeverSlow() {
        // given
        controller.signal(new Signal.Selected(A));
        delay.advance(Duration.ofSeconds(3));

        // when
        query.complete(A, viewOf(A, "a"));
        delay.advance(Duration.ofSeconds(30));

        // then
        assertThat(screens).noneMatch(ToolkitScreen::slow);
    }
}
