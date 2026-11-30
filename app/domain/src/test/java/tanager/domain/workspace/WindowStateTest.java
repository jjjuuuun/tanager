package tanager.domain.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 앱 창의 위치 · 크기 · 패널 상태(#178, FR-RES-03). */
class WindowStateTest {

    @Test
    @DisplayName("기본값은 OS 가 정한 자리 · 최대화 아님 · 사이드바 236px · 도구함 264px 이고 둘 다 보인다")
    void defaultFollowsMockupD() {
        // when
        WindowState state = WindowState.DEFAULT;

        // then
        assertThat(state.bounds()).isEmpty();
        assertThat(state.maximized()).isFalse();
        assertThat(state.sidebar()).isEqualTo(new PanelState(true, 236));
        assertThat(state.toolkit()).isEqualTo(new PanelState(true, 264));
    }

    @Test
    @DisplayName("창 위치는 음수일 수 있지만(왼쪽 모니터) 너비 · 높이는 1 이상이다")
    void boundsNeedPositiveSize() {
        // when
        Bounds left = new Bounds(-1600, -20, 1, 1);

        // then
        assertThat(left.x()).isEqualTo(-1600);
        assertThatIllegalArgumentException().isThrownBy(() -> new Bounds(0, 0, 0, 10));
        assertThatIllegalArgumentException().isThrownBy(() -> new Bounds(0, 0, 10, 0));
    }

    @Test
    @DisplayName("패널 폭은 0 이상이다")
    void panelWidthIsNotNegative() {
        // when
        PanelState hidden = new PanelState(false, 0);

        // then
        assertThat(hidden.width()).isZero();
        assertThatIllegalArgumentException().isThrownBy(() -> new PanelState(true, -1));
    }

    @Test
    @DisplayName("창 상태는 null 을 받지 않는다")
    void windowStateRejectsNull() {
        // given
        PanelState panel = new PanelState(true, 200);

        // then
        assertThat(new WindowState(Optional.of(new Bounds(1, 2, 3, 4)), true, panel, panel).maximized())
                .isTrue();
        assertThatNullPointerException().isThrownBy(() -> new WindowState(null, false, panel, panel));
        assertThatNullPointerException().isThrownBy(() -> new WindowState(Optional.empty(), false, null, panel));
        assertThatNullPointerException().isThrownBy(() -> new WindowState(Optional.empty(), false, panel, null));
    }

    @Test
    @DisplayName("도구함의 접은 종류 섹션은 기본 없음이고, 네 값 생성자도 없음으로 만든다(#217)")
    void collapsedSectionsDefaultEmpty() {
        // given
        PanelState panel = new PanelState(true, 200);

        // when
        WindowState four = new WindowState(Optional.empty(), false, panel, panel);

        // then
        assertThat(WindowState.DEFAULT.toolkitCollapsed()).isEmpty();
        assertThat(four.toolkitCollapsed()).isEmpty();
    }

    @Test
    @DisplayName("접은 섹션 id 는 순서를 지키고, 비었거나 겹치면 받지 않는다")
    void collapsedSectionsAreDistinct() {
        // given
        PanelState panel = new PanelState(true, 200);

        // when
        WindowState state = new WindowState(Optional.empty(), false, panel, panel, List.of("MEMORY", "SKILL"));

        // then
        assertThat(state.toolkitCollapsed()).containsExactly("MEMORY", "SKILL");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new WindowState(Optional.empty(), false, panel, panel, List.of("MCP", "MCP")));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new WindowState(Optional.empty(), false, panel, panel, List.of(" ")));
    }

    @Test
    @DisplayName("접은 섹션만 바꾼 창 상태")
    void withToolkitCollapsed() {
        // when
        WindowState next = WindowState.DEFAULT.withToolkitCollapsed(List.of("HOOK"));

        // then
        assertThat(next.toolkitCollapsed()).containsExactly("HOOK");
        assertThat(next.toolkit()).isEqualTo(WindowState.DEFAULT.toolkit());
        assertThat(next.sidebar()).isEqualTo(WindowState.DEFAULT.sidebar());
    }
}
