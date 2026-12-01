package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Rectangle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 사이드바와 터미널 영역 사이 경계 끌기의 판정 · 제한(#294). 순수 계산이라 화면 없이 본다. */
class SidebarWidthTest {
    // 사이드바 + 탭 줄 · 터미널 영역 전체 폭과 레일 폭
    private static final int TOTAL = 1200;
    private static final int RAIL = 48;

    @Test
    @DisplayName("기본 폭은 처음 여는 창의 사이드바 폭 236 이고 최소는 160 이다")
    void defaults() {
        assertThat(SidebarWidth.DEFAULT).isEqualTo(236);
        assertThat(SidebarWidth.MIN).isEqualTo(160);
    }

    @Test
    @DisplayName("범위 안의 폭은 그대로다")
    void withinRange() {
        assertThat(SidebarWidth.limit(300, TOTAL, RAIL)).isEqualTo(300);
    }

    @Test
    @DisplayName("160 보다 좁게는 줄지 않는다")
    void notBelowMinimum() {
        assertThat(SidebarWidth.limit(100, TOTAL, RAIL)).isEqualTo(160);
    }

    @Test
    @DisplayName("창 폭의 50% 보다 넓게는 늘지 않는다")
    void notAboveHalf() {
        assertThat(SidebarWidth.limit(900, TOTAL, RAIL)).isEqualTo(600);
    }

    @Test
    @DisplayName("50% 안이어도 터미널 영역이 최소 폭보다 좁아지지 않게 줄인다")
    void keepsMainMinimum() {
        // given: 700 의 50% 는 350 이지만 레일 48 과 터미널 최소 폭을 빼면 그보다 좁다
        int total = 700;

        // when
        int width = SidebarWidth.limit(350, total, RAIL);

        // then
        assertThat(width).isEqualTo(total - RAIL - SidebarWidth.MAIN_MIN);
        assertThat(total - RAIL - width).isGreaterThanOrEqualTo(SidebarWidth.MAIN_MIN);
    }

    @Test
    @DisplayName("창이 너무 좁아 위 한계가 160 아래면 160 이 이긴다")
    void minimumWinsOnTinyWindow() {
        assertThat(SidebarWidth.limit(300, 400, RAIL)).isEqualTo(160);
    }

    @Test
    @DisplayName("아직 놓이지 않은 창(폭 0)은 160 ~ 640 으로만 줄인다 - 저장된 폭을 읽을 때")
    void unknownTotalUsesStoredRange() {
        assertThat(SidebarWidth.limit(500, 0, RAIL)).isEqualTo(500);
        assertThat(SidebarWidth.limit(900, 0, RAIL)).isEqualTo(SidebarSlot.MAX_WIDTH);
        assertThat(SidebarWidth.limit(10, 0, RAIL)).isEqualTo(160);
    }

    @Test
    @DisplayName("경계를 오른쪽으로 끌면 넓어지고 왼쪽으로 끌면 좁아진다 - 범위로 줄인다")
    void dragged() {
        assertThat(SidebarWidth.dragged(236, 64, TOTAL, RAIL)).isEqualTo(300);
        assertThat(SidebarWidth.dragged(236, -50, TOTAL, RAIL)).isEqualTo(186);
        assertThat(SidebarWidth.dragged(236, -500, TOTAL, RAIL)).isEqualTo(160);
        assertThat(SidebarWidth.dragged(236, 2000, TOTAL, RAIL)).isEqualTo(600);
    }

    @Test
    @DisplayName("키보드 넓게 · 좁게는 한 번에 한 칸(24px)씩, 범위로 줄인다")
    void keyboardSteps() {
        assertThat(SidebarWidth.wider(236, TOTAL, RAIL)).isEqualTo(260);
        assertThat(SidebarWidth.narrower(236, TOTAL, RAIL)).isEqualTo(212);
        assertThat(SidebarWidth.narrower(170, TOTAL, RAIL)).isEqualTo(160);
        assertThat(SidebarWidth.wider(590, TOTAL, RAIL)).isEqualTo(600);
    }

    @Test
    @DisplayName("끌 수 있는 곳은 경계 좌우 4px 씩이다 - 경계 선(사이드바의 마지막 1px)을 덮는다")
    void gripAroundEdge() {
        // when
        Rectangle grip = SidebarWidth.grip(284, 500);

        // then
        assertThat(grip).isEqualTo(new Rectangle(280, 0, 8, 500));
        assertThat(grip.contains(283, 10)).isTrue();
        assertThat(grip.contains(287, 10)).isTrue();
        assertThat(grip.contains(279, 10)).isFalse();
        assertThat(grip.contains(288, 10)).isFalse();
    }
}
