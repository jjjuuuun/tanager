package tanager.ui.status;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 좁은 상태줄에서 보일 자리(순수, #188 · #290). 폭이 모자라면 먼저 CPU · 메모리의 그래프(WSL 포함)를 모두 숨기고(#286), 그래도 모자라면
 * 메모리 · 디스크 값의 괄호 퍼센트를 모두 숨긴다(#313 — 사용/전체가 퍼센트보다 많은 것을 알려 주고, 단계 색이 비율을 대신 알린다). 그래도 모자라면 WSL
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
     * @param pixels 글자 폭(간격 포함, 괄호 퍼센트 포함)
     * @param graph 그래프의 폭(간격 포함). 그래프가 없으면 0
     * @param percent 글자 폭 가운데 괄호 퍼센트가 차지하는 몫. 없으면 0
     */
    record Width(Slot slot, int pixels, int graph, int percent) {
        Width {
            Objects.requireNonNull(slot, "slot");
            if (pixels < 0 || graph < 0 || percent < 0) {
                throw new IllegalArgumentException("폭은 0 이상이어야 한다: " + pixels + ", " + graph + ", " + percent);
            }
            if (percent > pixels) {
                throw new IllegalArgumentException("퍼센트 몫이 글자 폭보다 크다: " + percent + " > " + pixels);
            }
        }

        Width(Slot slot, int pixels, int graph) {
            this(slot, pixels, graph, 0);
        }

        Width(Slot slot, int pixels) {
            this(slot, pixels, 0, 0);
        }
    }

    /**
     * @param slots 보일 자리(열거 순서)
     * @param graphs 그래프도 보이는지
     * @param percents 메모리 · 디스크 값의 괄호 퍼센트도 보이는지
     */
    record Fit(Set<Slot> slots, boolean graphs, boolean percents) {
        Fit {
            slots = Collections.unmodifiableSet(slots.isEmpty() ? EnumSet.noneOf(Slot.class) : EnumSet.copyOf(slots));
        }
    }

    /** {@code width} 안에 들어가는 자리와 그래프. 주어진 자리만 돌려준다. */
    static Fit fit(List<Width> widths, int width) {
        // 칸을 숨길 때는 퍼센트가 이미 빠진 폭으로 센다
        Map<Slot, Integer> bySlot = new EnumMap<>(Slot.class);
        long total = 0;
        long graphs = 0;
        long percents = 0;
        for (Width w : widths) {
            bySlot.merge(w.slot(), w.pixels() - w.percent(), Integer::sum);
            total += w.pixels();
            graphs += w.graph();
            percents += w.percent();
        }
        Set<Slot> shown = bySlot.isEmpty() ? EnumSet.noneOf(Slot.class) : EnumSet.copyOf(bySlot.keySet());
        if (total + graphs <= width) {
            return new Fit(shown, true, true);
        }
        if (total <= width) {
            return new Fit(shown, false, true);
        }
        total -= percents;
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
        return new Fit(shown, false, false);
    }
}
