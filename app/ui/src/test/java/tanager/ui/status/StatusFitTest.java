package tanager.ui.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.MonitorItem;

/** 좁은 상태줄에서 숨길 항목(순수, #188). 그래프(#286) → WSL → 디스크 → 메모리 순으로 숨기고 CPU 는 남긴다. */
class StatusFitTest {
    // 실제 상태줄과 비슷한 폭(px, 간격 포함)
    private static final List<StatusFit.Width> ITEMS = List.of(
            new StatusFit.Width(MonitorItem.CPU, 70),
            new StatusFit.Width(MonitorItem.MEMORY, 170),
            new StatusFit.Width(MonitorItem.DISK, 150),
            new StatusFit.Width(MonitorItem.WSL, 140),
            new StatusFit.Width(MonitorItem.WSL, 130));

    @Test
    @DisplayName("폭이 넉넉하면 모두 보인다")
    void allFit() {
        // when
        var visible = StatusFit.fit(ITEMS, 660).items();

        // then
        assertThat(visible).containsExactly(MonitorItem.CPU, MonitorItem.MEMORY, MonitorItem.DISK, MonitorItem.WSL);
    }

    @Test
    @DisplayName("모자라면 WSL 두 항목을 한꺼번에 먼저 숨긴다")
    void wslFirst() {
        // when
        var visible = StatusFit.fit(ITEMS, 659).items();

        // then
        assertThat(visible).containsExactly(MonitorItem.CPU, MonitorItem.MEMORY, MonitorItem.DISK);
    }

    @Test
    @DisplayName("폭 700px 창(알림 · 왼쪽 몫을 뺀 300px)이면 WSL · 디스크를 숨기고 CPU · 메모리가 남는다")
    void narrowWindow() {
        // given: 700 - 좌우 여백 20 - 왼쪽 경로 몫 200 - 알림 180
        int available = 700 - 20 - 200 - 180;

        // when
        var visible = StatusFit.fit(ITEMS, available).items();

        // then
        assertThat(visible).containsExactly(MonitorItem.CPU, MonitorItem.MEMORY);
    }

    @Test
    @DisplayName("그래도 모자라면 메모리까지 숨기고, 폭이 0 이어도 CPU 는 남는다")
    void cpuStays() {
        assertThat(StatusFit.fit(ITEMS, 239).items()).containsExactly(MonitorItem.CPU);
        assertThat(StatusFit.fit(ITEMS, 0).items()).containsExactly(MonitorItem.CPU);
    }

    @Test
    @DisplayName("없는 항목은 결과에도 없다")
    void onlyGivenItems() {
        // when
        var visible = StatusFit.fit(
                        List.of(
                                new StatusFit.Width(MonitorItem.MEMORY, 100),
                                new StatusFit.Width(MonitorItem.DISK, 100)),
                        150)
                .items();

        // then
        assertThat(visible).containsExactly(MonitorItem.MEMORY);
    }

    // CPU · 메모리 앞의 작은 그래프(#286) — 글자 폭과 따로 준다
    private static final List<StatusFit.Width> WITH_GRAPHS = List.of(
            new StatusFit.Width(MonitorItem.CPU, 70, 50),
            new StatusFit.Width(MonitorItem.MEMORY, 170, 50),
            new StatusFit.Width(MonitorItem.DISK, 150),
            new StatusFit.Width(MonitorItem.WSL, 140),
            new StatusFit.Width(MonitorItem.WSL, 130));

    @Test
    @DisplayName("그래프까지 들어가면 모든 항목과 그래프가 보인다(#286)")
    void graphsFit() {
        // when
        StatusFit.Fit fit = StatusFit.fit(WITH_GRAPHS, 760);

        // then
        assertThat(fit.items()).containsExactly(MonitorItem.CPU, MonitorItem.MEMORY, MonitorItem.DISK, MonitorItem.WSL);
        assertThat(fit.graphs()).isTrue();
    }

    @Test
    @DisplayName("모자라면 항목보다 그래프를 먼저 숨긴다(#286)")
    void graphsFirst() {
        // when
        StatusFit.Fit fit = StatusFit.fit(WITH_GRAPHS, 759);

        // then
        assertThat(fit.items()).containsExactly(MonitorItem.CPU, MonitorItem.MEMORY, MonitorItem.DISK, MonitorItem.WSL);
        assertThat(fit.graphs()).isFalse();
    }

    @Test
    @DisplayName("그래프를 숨겨도 모자라면 그 다음은 WSL → 디스크 → 메모리 순이다(#286)")
    void thenItems() {
        // when
        StatusFit.Fit fit = StatusFit.fit(WITH_GRAPHS, 659);

        // then
        assertThat(fit.items()).containsExactly(MonitorItem.CPU, MonitorItem.MEMORY, MonitorItem.DISK);
        assertThat(fit.graphs()).isFalse();
    }

    @Test
    @DisplayName("설정에서 WSL · 디스크를 끄면 남은 폭에 그래프가 들어간다(#286)")
    void itemsOffLeaveRoomForGraphs() {
        // given: 설정에서 디스크 · WSL 을 끈 상태줄
        List<StatusFit.Width> cpuAndMemory = WITH_GRAPHS.subList(0, 2);

        // when
        StatusFit.Fit fit = StatusFit.fit(cpuAndMemory, 340);

        // then
        assertThat(fit.items()).containsExactly(MonitorItem.CPU, MonitorItem.MEMORY);
        assertThat(fit.graphs()).isTrue();
    }

    @Test
    @DisplayName("그래프 폭은 0 이상이어야 한다")
    void negativeGraph() {
        assertThatIllegalArgumentException().isThrownBy(() -> new StatusFit.Width(MonitorItem.CPU, 10, -1));
    }
}
