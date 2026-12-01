package tanager.ui;

import java.awt.Rectangle;
import tanager.domain.workspace.WindowState;

/**
 * 사이드바와 터미널 영역 사이 경계 끌기의 판정 · 제한(#294). 순수 계산 — 끌기 · 그리기는 {@link SidebarSplit} 이 한다.
 *
 * <p>사이드바 폭은 {@value #MIN}px 이상, 사이드바 + 메인 영역 폭의 절반 이하이고, 메인(탭 줄 · 터미널) 영역이 {@value #MAIN_MIN}px 아래로 줄지
 * 않게 한다. 둘이 부딪히면(아주 좁은 창) 최소 폭이 이긴다.
 */
final class SidebarWidth {
    /** 경계 더블클릭으로 돌아가는 폭 — 처음 여는 창의 사이드바 폭(ADR-0006 배치 D). */
    static final int DEFAULT = WindowState.DEFAULT.sidebar().width();

    static final int MIN = SidebarSlot.MIN_WIDTH;

    /** 사이드바를 넓혀도 남기는 메인 영역 폭. */
    static final int MAIN_MIN = 320;

    /** 보기 메뉴 · 명령 팔레트의 넓게 · 좁게 한 번. */
    static final int STEP = 24;

    /** 경계 좌우로 끌 수 있는 폭. */
    static final int GRIP = 4;

    private SidebarWidth() {}

    /**
     * 원하는 폭을 쓸 수 있는 범위로 줄인다.
     *
     * @param total 레일 · 사이드바 · 메인 영역을 합친 폭. 아직 놓이지 않았으면(0 이하) 저장 범위({@value #MIN} ~ {@link
     *     SidebarSlot#MAX_WIDTH})로만 줄인다
     * @param rail 레일 폭
     */
    static int limit(int wanted, int total, int rail) {
        int upper = SidebarSlot.MAX_WIDTH;
        if (total > 0) {
            upper = Math.min(upper, Math.min(total / 2, total - rail - MAIN_MIN));
        }
        return Math.max(MIN, Math.min(wanted, upper));
    }

    /** 경계를 {@code dx} 만큼 끈 뒤의 폭 — 오른쪽(양수)으로 끌면 넓어진다. */
    static int dragged(int start, int dx, int total, int rail) {
        return limit(Math.clamp((long) start + dx, MIN, SidebarSlot.MAX_WIDTH), total, rail);
    }

    static int wider(int width, int total, int rail) {
        return limit(width + STEP, total, rail);
    }

    static int narrower(int width, int total, int rail) {
        return limit(width - STEP, total, rail);
    }

    /** 경계(사이드바 오른쪽 끝 x)의 끌 수 있는 곳: 좌우 {@value #GRIP}px. 사이드바의 마지막 1px(경계 선)을 덮는다. */
    static Rectangle grip(int edge, int height) {
        return new Rectangle(edge - GRIP, 0, GRIP * 2, height);
    }
}
