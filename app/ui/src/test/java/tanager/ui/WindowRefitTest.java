package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Frame;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.layout.Rect;
import tanager.domain.workspace.Bounds;

/** 모니터 구성이 바뀌면 창을 남은 화면에 맞추는가(FR-RES-03, #421). 영역은 작업 표시줄을 뺀 작업 영역이다. */
class WindowRefitTest {
    private static final Rect LAPTOP = new Rect(0, 0, 1280, 680);
    private static final Rect EXTERNAL = new Rect(1280, 0, 2560, 1400);
    private static final List<Rect> BOTH = List.of(LAPTOP, EXTERNAL);
    private static final List<Rect> LEFT = List.of(LAPTOP);
    private static final Bounds BIG = new Bounds(100, 50, 2000, 1200);
    private static final Bounds FITTED = new Bounds(0, 0, 1280, 680);

    private final AtomicLong nanos = new AtomicLong();
    private final WindowRefit refit = new WindowRefit(BOTH, nanos::get);

    @Test
    @DisplayName("모니터를 빼 창이 남은 화면보다 크면 그 화면의 작업 영역으로 줄인다")
    void shrinksToRemainingScreen() {
        // when
        Optional<WindowRefit.Move> move = refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG));

        // then
        assertThat(move).contains(new WindowRefit.Move(FITTED, false));
    }

    @Test
    @DisplayName("크기는 맞는데 화면 밖으로 나갔으면 크기는 두고 안으로 옮긴다")
    void movesInside() {
        // when
        Optional<WindowRefit.Move> move =
                refit.next(LEFT, new Bounds(1500, 300, 800, 600), Frame.NORMAL, Optional.empty());

        // then
        assertThat(move).contains(new WindowRefit.Move(new Bounds(480, 80, 800, 600), false));
    }

    @Test
    @DisplayName("남은 화면 안에 다 보이면 그대로 둔다")
    void keepsVisibleWindow() {
        assertThat(refit.next(LEFT, new Bounds(100, 50, 800, 600), Frame.NORMAL, Optional.empty()))
                .isEmpty();
    }

    @Test
    @DisplayName("모니터 구성이 그대로면 사용자가 화면 밖으로 걸쳐 둔 창을 건드리지 않는다")
    void ignoresMovesWithoutScreenChange() {
        assertThat(refit.next(BOTH, new Bounds(3500, 300, 800, 600), Frame.NORMAL, Optional.empty()))
                .isEmpty();
    }

    @Test
    @DisplayName("맞춘 직후 OS 가 창을 다시 키우면 다시 맞춘다 — Windows 가 창을 늦게 옮긴다")
    void refitsAgainWhileSettling() {
        // given
        refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG));
        after(Duration.ofSeconds(1));

        // when · then
        assertThat(refit.settling()).isTrue();
        assertThat(refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG))).contains(new WindowRefit.Move(FITTED, false));
    }

    @Test
    @DisplayName("자리가 잡힌 뒤에는 사용자가 화면 밖으로 걸쳐도 다음 구성 변경까지 건드리지 않는다")
    void leavesWindowAloneAfterSettling() {
        // given
        refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG));
        after(WindowRefit.SETTLE);
        assertThat(refit.next(LEFT, FITTED, Frame.NORMAL, Optional.of(FITTED))).isEmpty();

        // when · then
        assertThat(refit.settling()).isFalse();
        assertThat(refit.next(LEFT, new Bounds(1000, 300, 800, 600), Frame.NORMAL, Optional.empty()))
                .isEmpty();
    }

    @Test
    @DisplayName("다시 최대화해도 맞지 않으면 두 번까지만 한다 — 깜빡임이 이어지지 않게")
    void limitsMaximizing() {
        // given
        Bounds stale = new Bounds(-8, -8, 2576, 1416);
        refit.next(LEFT, stale, Frame.MAXIMIZED_BOTH, Optional.of(BIG));
        refit.next(LEFT, stale, Frame.MAXIMIZED_BOTH, Optional.of(BIG));

        // when · then
        assertThat(refit.next(LEFT, stale, Frame.MAXIMIZED_BOTH, Optional.of(BIG)))
                .isEmpty();
    }

    @Test
    @DisplayName("최대화를 풀 때 줄인 크기를 OS 가 되돌리면 화면에 들어올 때까지 다시 줄인다")
    void shrinksUntilItFits() {
        // given
        refit.next(LEFT, new Bounds(-8, -8, 1296, 696), Frame.MAXIMIZED_BOTH, Optional.of(BIG));
        after(WindowRefit.SETTLE);
        refit.next(LEFT, new Bounds(-8, -8, 1296, 696), Frame.MAXIMIZED_BOTH, Optional.of(BIG));
        refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG));

        // when · then
        assertThat(refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG))).contains(new WindowRefit.Move(FITTED, false));
        assertThat(refit.next(LEFT, FITTED, Frame.NORMAL, Optional.of(FITTED))).isEmpty();
        assertThat(refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG))).isEmpty();
    }

    @Test
    @DisplayName("최대화 창이 옛 화면 크기로 남아 있으면 보통 자리를 줄여 다시 최대화한다")
    void maximizesAgain() {
        // when
        Optional<WindowRefit.Move> move =
                refit.next(LEFT, new Bounds(-8, -8, 2576, 1416), Frame.MAXIMIZED_BOTH, Optional.of(BIG));

        // then
        assertThat(move).contains(new WindowRefit.Move(FITTED, true));
    }

    @Test
    @DisplayName("OS 가 이미 새 화면에 맞춰 최대화했으면 두고, 최대화를 풀 때 화면보다 크면 줄인다")
    void shrinksWhenRestored() {
        // given
        Bounds filled = new Bounds(-8, -8, 1296, 696);

        // when · then
        assertThat(refit.next(LEFT, filled, Frame.MAXIMIZED_BOTH, Optional.of(BIG)))
                .isEmpty();
        assertThat(refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG))).contains(new WindowRefit.Move(FITTED, false));
    }

    @Test
    @DisplayName("최소화 중에는 건드리지 않고 다시 보일 때 맞춘다")
    void waitsWhileIconified() {
        // given
        Bounds iconified = new Bounds(-32000, -32000, 160, 28);

        // when · then
        assertThat(refit.next(LEFT, iconified, Frame.ICONIFIED, Optional.of(BIG)))
                .isEmpty();
        assertThat(refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG))).contains(new WindowRefit.Move(FITTED, false));
    }

    @Test
    @DisplayName("구성이 바뀌는 도중 모니터가 하나도 없으면 기다렸다가 돌아온 화면에 맞춘다")
    void waitsForScreens() {
        assertThat(refit.next(List.of(), BIG, Frame.NORMAL, Optional.of(BIG))).isEmpty();
        assertThat(refit.next(LEFT, BIG, Frame.NORMAL, Optional.of(BIG))).contains(new WindowRefit.Move(FITTED, false));
    }

    @Test
    @DisplayName("창의 최소 크기가 화면보다 커 끝내 안 맞으면 몇 번 뒤 그만둔다 — 창을 옮길 수 있게")
    void givesUpWhenWindowCannotFit() {
        // given
        List<Rect> tiny = List.of(new Rect(0, 0, 600, 340));
        Bounds smallest = new Bounds(0, 0, 640, 400);
        refit.next(tiny, smallest, Frame.NORMAL, Optional.empty());
        after(WindowRefit.SETTLE);

        // when
        long moves = Stream.generate(() -> refit.next(tiny, smallest, Frame.NORMAL, Optional.empty()))
                .limit(10)
                .filter(Optional::isPresent)
                .count();

        // then
        assertThat(moves).isEqualTo(3);
    }

    private void after(Duration elapsed) {
        nanos.addAndGet(elapsed.toNanos());
    }
}
