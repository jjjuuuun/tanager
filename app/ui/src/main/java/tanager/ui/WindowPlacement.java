package tanager.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import tanager.domain.layout.Rect;
import tanager.domain.workspace.Bounds;

/**
 * 저장된 창 자리를 지금 모니터들에 그대로 둘 수 있는지 판정한다(FR-RES-03, #180). 순수. 좌표는 Swing 논리 좌표 그대로다(DPI 배율 변환 없음).
 *
 * <p>기준은 제목 표시줄이다 — 그것을 잡아야 창을 옮길 수 있다. 제목 표시줄이 모니터 영역의 합 안에 가로 {@value #MIN_VISIBLE_WIDTH}px 이상,
 * 세로로 전부 보이면 그 자리다. 모니터를 빼 창이 화면 밖에 있게 되면 empty — 주 모니터의 기본 자리에 띄운다.
 */
final class WindowPlacement {
    /** 판정에 쓰는 제목 표시줄 높이(창 위쪽 띠). 창이 이보다 낮으면 창 높이 전체다. */
    static final int TITLE_BAR_HEIGHT = 32;
    /** 제목 표시줄이 가로로 이만큼은 보여야 잡을 수 있다. */
    static final int MIN_VISIBLE_WIDTH = 48;
    /** Windows 창의 보이지 않는 크기 조절 테두리. 화면 끝에 붙인 창은 이만큼 넘친다. */
    private static final int INVISIBLE_BORDER = 8;

    private WindowPlacement() {}

    /** {@code saved} 의 제목 표시줄이 {@code screens}(모니터 영역들) 안에 충분히 보이면 그 자리, 아니면 empty. */
    static Optional<Bounds> fit(Bounds saved, List<Rect> screens) {
        Objects.requireNonNull(saved, "saved");
        long visible = visibleWidth(saved, Math.min(TITLE_BAR_HEIGHT, saved.height()), List.copyOf(screens));
        return visible >= MIN_VISIBLE_WIDTH ? Optional.of(saved) : Optional.empty();
    }

    /**
     * 창이 화면보다 크면 {@link #within} 처럼 줄이고, 크기가 맞으면 그대로다 — 걸쳐 둔 자리는 지킨다(#421).
     *
     * @param areas 모니터들의 작업 영역(작업 표시줄 제외), 주 모니터가 먼저
     */
    static Bounds shrink(Bounds window, List<Rect> areas) {
        if (areas.isEmpty()) {
            return window;
        }
        Rect area = closest(window, areas);
        boolean fits = window.width() <= area.width() && window.height() <= area.height();
        return fits ? window : within(window, areas);
    }

    /**
     * 창이 작업 영역들 안에 다 보이게 한다: 이미 다 보이면(두 모니터에 걸친 것 포함) 그대로, 아니면 가장 많이 겹치는 모니터 안으로 크기를 줄이고
     * 옮긴다. 겹치는 모니터가 없으면 첫 모니터다(#421).
     */
    static Bounds within(Bounds window, List<Rect> areas) {
        if (areas.isEmpty()) {
            return window;
        }
        List<Rect> grown = areas.stream()
                .map(area -> new Rect(
                        area.x() - INVISIBLE_BORDER,
                        area.y() - INVISIBLE_BORDER,
                        area.width() + 2 * INVISIBLE_BORDER,
                        area.height() + 2 * INVISIBLE_BORDER))
                .toList();
        if (visibleWidth(window, window.height(), grown) == window.width()) {
            return window;
        }
        Rect area = closest(window, areas);
        int width = Math.min(window.width(), area.width());
        int height = Math.min(window.height(), area.height());
        return new Bounds(
                Math.clamp(window.x(), area.x(), area.x() + area.width() - width),
                Math.clamp(window.y(), area.y(), area.y() + area.height() - height),
                width,
                height);
    }

    /** 첫 모니터의 작업 영역 가운데. 그 영역보다 크면 줄인다(#421). {@code areas} 는 비어 있지 않다. */
    static Bounds centered(int width, int height, List<Rect> areas) {
        Rect area = areas.getFirst();
        int fittedWidth = Math.min(width, area.width());
        int fittedHeight = Math.min(height, area.height());
        return new Bounds(
                area.x() + (area.width() - fittedWidth) / 2,
                area.y() + (area.height() - fittedHeight) / 2,
                fittedWidth,
                fittedHeight);
    }

    private static Rect closest(Bounds window, List<Rect> areas) {
        Rect best = areas.getFirst();
        for (Rect area : areas) {
            if (overlap(window, area) > overlap(window, best)) {
                best = area;
            }
        }
        return best;
    }

    private static long overlap(Bounds window, Rect area) {
        long width = Math.min((long) window.x() + window.width(), (long) area.x() + area.width())
                - Math.max(window.x(), area.x());
        long height = Math.min((long) window.y() + window.height(), (long) area.y() + area.height())
                - Math.max(window.y(), area.y());
        return Math.max(0, width) * Math.max(0, height);
    }

    // 창 위쪽 height 띠에서 모니터들로 세로가 빈틈없이 덮이는 가로 폭
    private static long visibleWidth(Bounds window, int height, List<Rect> monitors) {
        long left = window.x();
        long right = left + window.width();
        long top = window.y();
        long bottom = top + height;
        // 모니터 가장자리에서만 덮임이 바뀐다 — 그 사이 구간마다 한 열을 보면 된다
        TreeSet<Long> edges = new TreeSet<>(List.of(left, right));
        for (Rect screen : monitors) {
            for (long edge : List.of((long) screen.x(), (long) screen.x() + screen.width())) {
                if (edge > left && edge < right) {
                    edges.add(edge);
                }
            }
        }
        List<Long> columns = List.copyOf(edges);
        long visible = 0;
        for (int i = 1; i < columns.size(); i++) {
            long from = columns.get(i - 1);
            if (covers(monitors, from, top, bottom)) {
                visible += columns.get(i) - from;
            }
        }
        return visible;
    }

    // 열 column 의 [top, bottom) 이 모니터들로 빈틈없이 덮이는가(위아래로 붙은 모니터 사이에 걸쳐도 된다)
    private static boolean covers(List<Rect> monitors, long column, long top, long bottom) {
        List<Rect> crossing = new ArrayList<>();
        for (Rect screen : monitors) {
            if (column >= screen.x() && column < (long) screen.x() + screen.width()) {
                crossing.add(screen);
            }
        }
        crossing.sort(Comparator.comparingInt(Rect::y));
        long reach = top;
        for (Rect screen : crossing) {
            if (screen.y() > reach) {
                return false;
            }
            reach = Math.max(reach, (long) screen.y() + screen.height());
            if (reach >= bottom) {
                return true;
            }
        }
        return reach >= bottom;
    }
}
