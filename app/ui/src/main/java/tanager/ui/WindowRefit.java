package tanager.ui;

import java.awt.Frame;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.layout.Rect;
import tanager.domain.workspace.Bounds;

/**
 * 모니터를 빼거나 해상도가 바뀌면 창을 남은 화면에 맞춘다(FR-RES-03, #421). 구성이 바뀐 때만 한 번 맞춘다 — 사용자가 화면 밖으로 걸쳐 둔 창을
 * 평소에 끌어들이지 않게. 프레임을 읽고 옮기는 일은 {@link WindowTracker} 가 한다. EDT 에서만 쓴다.
 */
final class WindowRefit {
    /** 최대화한 창은 보이지 않는 테두리만큼 작업 영역과 다르다. 이보다 더 다르면 옛 화면 크기로 남은 것이다. */
    private static final int MAXIMIZED_TOLERANCE = 40;

    /**
     * 창을 옮길 자리.
     *
     * @param bounds 보통 상태의 새 자리
     * @param maximize 최대화를 풀고 {@code bounds} 에 놓은 뒤 다시 최대화한다
     */
    record Move(Bounds bounds, boolean maximize) {
        Move {
            Objects.requireNonNull(bounds, "bounds");
        }
    }

    private enum Pending {
        NONE,
        /** 화면 밖이면 옮기고 크면 줄인다. */
        FIT,
        /** 최대화를 푼 뒤 화면보다 클 때만 줄인다. */
        SHRINK
    }

    private List<Rect> known;
    private Pending pending = Pending.NONE;

    /** @param screens 지금 모니터들의 작업 영역(작업 표시줄 제외), 주 모니터가 먼저 */
    WindowRefit(List<Rect> screens) {
        this.known = List.copyOf(screens);
    }

    /**
     * 지금 모습을 보고 옮겨야 하면 새 자리를 준다.
     *
     * @param frame 프레임의 지금 자리
     * @param extendedState 프레임의 확장 상태({@code getExtendedState()})
     * @param normal 최대화하기 전의 보통 자리
     */
    Optional<Move> next(List<Rect> screens, Bounds frame, int extendedState, Optional<Bounds> normal) {
        if (screens.isEmpty()) {
            // 구성이 바뀌는 도중이다 — 화면이 돌아오면 맞춘다
            return Optional.empty();
        }
        if (!known.equals(screens)) {
            known = List.copyOf(screens);
            pending = Pending.FIT;
        }
        if (pending == Pending.NONE || (extendedState & Frame.ICONIFIED) != 0) {
            return Optional.empty();
        }
        if ((extendedState & Frame.MAXIMIZED_BOTH) != 0) {
            boolean stale = pending == Pending.FIT
                    && (extendedState & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH
                    && known.stream().noneMatch(screen -> fills(frame, screen));
            pending = Pending.SHRINK;
            return stale
                    ? Optional.of(new Move(WindowPlacement.within(normal.orElse(frame), known), true))
                    : Optional.empty();
        }
        Bounds next =
                pending == Pending.FIT ? WindowPlacement.within(frame, known) : WindowPlacement.shrink(frame, known);
        pending = Pending.NONE;
        return next.equals(frame) ? Optional.empty() : Optional.of(new Move(next, false));
    }

    private static boolean fills(Bounds frame, Rect screen) {
        return Math.abs(frame.width() - screen.width()) <= MAXIMIZED_TOLERANCE
                && Math.abs(frame.height() - screen.height()) <= MAXIMIZED_TOLERANCE;
    }
}
