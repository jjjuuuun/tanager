package tanager.ui.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 좁은 상태줄에서 숨길 칸(순수, #188 · #290). 그래프 → 괄호 퍼센트(#313) → WSL 디스크 → Windows 디스크 → WSL 묶음 전체(태그 · CPU · 메모리) → 메모리 순으로
 * 숨기고 CPU 는 남긴다.
 */
class StatusFitTest {
    // 실제 상태줄과 비슷한 폭(px, 간격 포함). WSL 태그 폭에는 앞의 구분선이 들어 있다
    private static final List<StatusFit.Width> ITEMS = List.of(
            new StatusFit.Width(Slot.CPU, 70),
            new StatusFit.Width(Slot.MEMORY, 170),
            new StatusFit.Width(Slot.DISK, 150),
            new StatusFit.Width(Slot.WSL_TAG, 140),
            new StatusFit.Width(Slot.WSL_CPU, 70),
            new StatusFit.Width(Slot.WSL_MEMORY, 160),
            new StatusFit.Width(Slot.WSL_DISK, 130));

    @Test
    @DisplayName("폭이 넉넉하면 모두 보인다")
    void allFit() {
        // when
        var visible = StatusFit.fit(ITEMS, 890).slots();

        // then
        assertThat(visible).containsExactly(Slot.values());
    }

    @Test
    @DisplayName("모자라면 WSL 디스크 → Windows 디스크 → WSL 묶음 전체(태그 · CPU · 메모리) → 메모리 순으로 숨긴다(#290, #295)")
    void dropOrder() {
        assertThat(StatusFit.fit(ITEMS, 889).slots())
                .containsExactly(Slot.CPU, Slot.MEMORY, Slot.DISK, Slot.WSL_TAG, Slot.WSL_CPU, Slot.WSL_MEMORY);
        assertThat(StatusFit.fit(ITEMS, 759).slots())
                .containsExactly(Slot.CPU, Slot.MEMORY, Slot.WSL_TAG, Slot.WSL_CPU, Slot.WSL_MEMORY);
        assertThat(StatusFit.fit(ITEMS, 609).slots()).containsExactly(Slot.CPU, Slot.MEMORY);
        assertThat(StatusFit.fit(ITEMS, 239).slots()).containsExactly(Slot.CPU);
    }

    @Test
    @DisplayName("폭이 0 이어도 CPU 는 남는다")
    void cpuStays() {
        assertThat(StatusFit.fit(ITEMS, 0).slots()).containsExactly(Slot.CPU);
    }

    @Test
    @DisplayName("없는 칸은 결과에도 없다")
    void onlyGivenSlots() {
        // when
        var visible = StatusFit.fit(
                        List.of(new StatusFit.Width(Slot.MEMORY, 100), new StatusFit.Width(Slot.DISK, 100)), 150)
                .slots();

        // then
        assertThat(visible).containsExactly(Slot.MEMORY);
    }

    // CPU · 메모리의 작은 그래프(#286) — 글자 폭과 따로 준다
    private static final List<StatusFit.Width> WITH_GRAPHS = List.of(
            new StatusFit.Width(Slot.CPU, 70, 50),
            new StatusFit.Width(Slot.MEMORY, 170, 50),
            new StatusFit.Width(Slot.DISK, 150),
            new StatusFit.Width(Slot.WSL_TAG, 140),
            new StatusFit.Width(Slot.WSL_CPU, 70, 50),
            new StatusFit.Width(Slot.WSL_MEMORY, 160, 50),
            new StatusFit.Width(Slot.WSL_DISK, 130));

    @Test
    @DisplayName("그래프까지 들어가면 모든 칸과 그래프가 보이고, 모자라면 칸보다 그래프(WSL CPU 포함)를 먼저 숨긴다(#286, #295)")
    void graphsFirst() {
        // when
        StatusFit.Fit wide = StatusFit.fit(WITH_GRAPHS, 1090);
        StatusFit.Fit narrower = StatusFit.fit(WITH_GRAPHS, 1089);

        // then
        assertThat(wide.slots()).containsExactly(Slot.values());
        assertThat(wide.graphs()).isTrue();
        assertThat(narrower.slots()).containsExactly(Slot.values());
        assertThat(narrower.graphs()).isFalse();
    }

    @Test
    @DisplayName("설정에서 디스크 · WSL 을 끄면 남은 폭에 그래프가 들어간다(#286)")
    void itemsOffLeaveRoomForGraphs() {
        // when
        StatusFit.Fit fit = StatusFit.fit(WITH_GRAPHS.subList(0, 2), 340);

        // then
        assertThat(fit.slots()).containsExactly(Slot.CPU, Slot.MEMORY);
        assertThat(fit.graphs()).isTrue();
    }

    // 메모리 · 디스크 값의 괄호 퍼센트(#313) — 글자 폭에 들어 있고, 뺄 수 있는 몫을 따로 준다
    private static final List<StatusFit.Width> WITH_PERCENTS = List.of(
            new StatusFit.Width(Slot.CPU, 70, 50, 0),
            new StatusFit.Width(Slot.MEMORY, 170, 50, 40),
            new StatusFit.Width(Slot.DISK, 150, 0, 40),
            new StatusFit.Width(Slot.WSL_TAG, 140),
            new StatusFit.Width(Slot.WSL_CPU, 70, 50, 0),
            new StatusFit.Width(Slot.WSL_MEMORY, 160, 50, 40),
            new StatusFit.Width(Slot.WSL_DISK, 130, 0, 40));

    @Test
    @DisplayName("그래프를 숨겨도 모자라면 칸보다 괄호 퍼센트를 먼저 숨긴다 — 그래도 모자라면 퍼센트 없이 기존 순서로 칸을 숨긴다(#313)")
    void percentsAfterGraphs() {
        // when
        StatusFit.Fit wide = StatusFit.fit(WITH_PERCENTS, 1090);
        StatusFit.Fit noGraphs = StatusFit.fit(WITH_PERCENTS, 890);
        StatusFit.Fit noPercents = StatusFit.fit(WITH_PERCENTS, 889);
        StatusFit.Fit briefFits = StatusFit.fit(WITH_PERCENTS, 730);
        StatusFit.Fit dropsWslDisk = StatusFit.fit(WITH_PERCENTS, 729);

        // then
        assertThat(wide.graphs()).isTrue();
        assertThat(wide.percents()).isTrue();
        assertThat(noGraphs.slots()).containsExactly(Slot.values());
        assertThat(noGraphs.graphs()).isFalse();
        assertThat(noGraphs.percents()).isTrue();
        assertThat(noPercents.slots()).containsExactly(Slot.values());
        assertThat(noPercents.percents()).isFalse();
        assertThat(briefFits.slots()).containsExactly(Slot.values());
        assertThat(dropsWslDisk.slots())
                .containsExactly(Slot.CPU, Slot.MEMORY, Slot.DISK, Slot.WSL_TAG, Slot.WSL_CPU, Slot.WSL_MEMORY);
        assertThat(dropsWslDisk.percents()).isFalse();
    }

    @Test
    @DisplayName("폭은 0 이상이어야 한다")
    void negativeWidth() {
        assertThatIllegalArgumentException().isThrownBy(() -> new StatusFit.Width(Slot.CPU, 10, -1));
        assertThatIllegalArgumentException().isThrownBy(() -> new StatusFit.Width(Slot.CPU, -1));
        assertThatIllegalArgumentException().isThrownBy(() -> new StatusFit.Width(Slot.CPU, 10, 0, -1));
        assertThatIllegalArgumentException().isThrownBy(() -> new StatusFit.Width(Slot.CPU, 10, 0, 11));
    }
}
