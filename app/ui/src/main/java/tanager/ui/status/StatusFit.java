package tanager.ui.status;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 좁은 상태줄에서 보일 자리(순수, #188 · #290). 폭이 모자라면 먼저 CPU · 메모리의 그래프(WSL 포함)를 모두 숨기고(#286), 그래도 모자라면 WSL
 * 디스크 → Windows 디스크 → WSL 묶음 전체(태그 · CPU · 메모리, #295) → 메모리 순으로 숨긴다. CPU 는 끝까지 남긴다. 호스트 태그는 부르는 쪽이
 * 폭에서 미리 뺀다.
 */
final class StatusFit {
    private static final List<Set<Slot>> DROP_ORDER = List.of(
            EnumSet.of(Slot.WSL_DISK),
            EnumSet.of(Slot.DISK),
            EnumSet.of(Slot.WSL_TAG, Slot.WSL_CPU, Slot.WSL_MEMORY, Slot.WSL_DISK),
            EnumSet.of(Slot.MEMORY));

    private StatusFit() {}

    /**
     * 자리 하나가 차지하는 폭(px).
     *
     * @param pixels 글자 폭(간격 포함)
     * @param graph 그래프의 폭(간격 포함). 그래프가 없으면 0
     */
    record Width(Slot slot, int pixels, int graph) {
        Width {
            Objects.requireNonNull(slot, "slot");
            if (pixels < 0 || graph < 0) {
                throw new IllegalArgumentException("폭은 0 이상이어야 한다: " + pixels + ", " + graph);
            }
        }

        Width(Slot slot, int pixels) {
            this(slot, pixels, 0);
        }
    }

    /**
     * @param slots 보일 자리(열거 순서)
     * @param graphs 그래프도 보이는지
     */
    record Fit(Set<Slot> slots, boolean graphs) {
        Fit {
            slots = Collections.unmodifiableSet(slots.isEmpty() ? EnumSet.noneOf(Slot.class) : EnumSet.copyOf(slots));
        }
    }

    /** {@code width} 안에 들어가는 자리와 그래프. 주어진 자리만 돌려준다. */
    static Fit fit(List<Width> widths, int width) {
        Map<Slot, Integer> bySlot = new EnumMap<>(Slot.class);
        long total = 0;
        long graphs = 0;
        for (Width w : widths) {
            bySlot.merge(w.slot(), w.pixels(), Integer::sum);
            total += w.pixels();
            graphs += w.graph();
        }
        Set<Slot> shown = bySlot.isEmpty() ? EnumSet.noneOf(Slot.class) : EnumSet.copyOf(bySlot.keySet());
        if (total + graphs <= width) {
            return new Fit(shown, true);
        }
        for (Set<Slot> drop : DROP_ORDER) {
            if (total <= width) {
                break;
            }
            for (Slot slot : drop) {
                if (shown.remove(slot)) {
                    total -= bySlot.get(slot);
                }
            }
        }
        return new Fit(shown, false);
    }
}
