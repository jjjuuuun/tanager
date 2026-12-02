package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Frame;
import java.awt.Rectangle;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.workspace.Bounds;
import tanager.domain.workspace.PanelState;
import tanager.domain.workspace.WindowState;
import tanager.ui.chrome.SidebarView;

/** 프레임의 자리 · 확장 상태 · 사이드바를 저장할 창 상태로 옮긴다(FR-RES-03, #180). 화면 없이 값만 본다. */
class WindowCaptureTest {
    private static final Bounds NORMAL = new Bounds(100, 80, 1200, 800);
    private static final WindowState PLACED =
            new WindowState(Optional.of(NORMAL), false, new PanelState(true, 236), new PanelState(false, 300));

    @Test
    @DisplayName("보통 상태에서 옮기거나 크기를 바꾸면 그 자리 · 크기를 쓴다")
    void normalFrameRecordsBounds() {
        // when
        WindowState next = WindowCapture.framed(PLACED, new Rectangle(300, 200, 1000, 700), Frame.NORMAL);

        // then
        assertThat(next.bounds()).contains(new Bounds(300, 200, 1000, 700));
        assertThat(next.maximized()).isFalse();
        assertThat(next.sidebar()).isEqualTo(PLACED.sidebar());
        assertThat(next.toolkit()).isEqualTo(PLACED.toolkit());
    }

    @Test
    @DisplayName("처음 여는 창(자리 없음)도 보통 상태의 자리를 쓴다")
    void defaultFrameRecordsBounds() {
        // when
        WindowState next = WindowCapture.framed(WindowState.DEFAULT, new Rectangle(360, 140, 1200, 800), Frame.NORMAL);

        // then
        assertThat(next.bounds()).contains(new Bounds(360, 140, 1200, 800));
    }

    @Test
    @DisplayName("최대화하면 최대화만 기록하고 bounds 는 최대화 전 보통 크기 그대로다")
    void maximizedKeepsNormalBounds() {
        // when
        WindowState next = WindowCapture.framed(PLACED, new Rectangle(-8, -8, 1936, 1056), Frame.MAXIMIZED_BOTH);

        // then
        assertThat(next.maximized()).isTrue();
        assertThat(next.bounds()).contains(NORMAL);
    }

    @Test
    @DisplayName("최대화를 풀면 최대화가 꺼지고 돌아온 보통 자리를 쓴다")
    void restoreFromMaximized() {
        // given
        WindowState maximized = WindowCapture.framed(PLACED, new Rectangle(-8, -8, 1936, 1056), Frame.MAXIMIZED_BOTH);

        // when
        WindowState next = WindowCapture.framed(maximized, new Rectangle(100, 80, 1200, 800), Frame.NORMAL);

        // then
        assertThat(next.maximized()).isFalse();
        assertThat(next.bounds()).contains(NORMAL);
    }

    @Test
    @DisplayName("최소화 중의 자리(-32000 등)는 기록하지 않는다 — 최대화였는지도 그대로다")
    void iconifiedIsIgnored() {
        // given
        WindowState maximized = WindowCapture.framed(PLACED, new Rectangle(-8, -8, 1936, 1056), Frame.MAXIMIZED_BOTH);

        // when
        WindowState minimizedNormal =
                WindowCapture.framed(PLACED, new Rectangle(-32000, -32000, 160, 28), Frame.ICONIFIED);
        WindowState minimizedMaximized = WindowCapture.framed(
                maximized, new Rectangle(-32000, -32000, 160, 28), Frame.ICONIFIED | Frame.MAXIMIZED_BOTH);

        // then
        assertThat(minimizedNormal).isEqualTo(PLACED);
        assertThat(minimizedMaximized).isEqualTo(maximized);
    }

    @Test
    @DisplayName("크기가 0 인 자리(아직 배치 전)는 기록하지 않는다")
    void emptyRectangleIsIgnored() {
        // when
        WindowState next = WindowCapture.framed(PLACED, new Rectangle(0, 0, 0, 0), Frame.NORMAL);

        // then
        assertThat(next).isEqualTo(PLACED);
    }

    @Test
    @DisplayName("사이드바를 접으면 보이지 않음만 바꾸고 폭은 기억한다")
    void sidebarHiddenKeepsWidth() {
        // when
        WindowState hidden = WindowCapture.sidebar(PLACED, new PanelState(false, 236), SidebarView.FOLDERS);
        WindowState shownAgain = WindowCapture.sidebar(hidden, new PanelState(true, 236), SidebarView.FOLDERS);

        // then
        assertThat(hidden.sidebar()).isEqualTo(new PanelState(false, 236));
        assertThat(hidden.bounds()).isEqualTo(PLACED.bounds());
        assertThat(hidden.toolkit()).isEqualTo(PLACED.toolkit());
        assertThat(shownAgain).isEqualTo(PLACED);
    }

    @Test
    @DisplayName("사이드바가 도구함을 보이면 sidebar 는 안 보임 · toolkit 은 보임으로 쓴다 — 스키마는 그대로, 두 폭은 기억한다(#287)")
    void toolkitViewRecordsAsToolkitVisible() {
        // when
        WindowState toolkit = WindowCapture.sidebar(PLACED, new PanelState(true, 236), SidebarView.TOOLKIT);
        WindowState hidden = WindowCapture.sidebar(toolkit, new PanelState(false, 236), SidebarView.TOOLKIT);

        // then
        assertThat(toolkit.sidebar()).isEqualTo(new PanelState(false, 236));
        assertThat(toolkit.toolkit()).isEqualTo(new PanelState(true, 300));
        assertThat(hidden.sidebar()).isEqualTo(new PanelState(false, 236));
        assertThat(hidden.toolkit()).isEqualTo(new PanelState(false, 300));
    }

    @Test
    @DisplayName("도구함 섹션을 접거나 펴면 접은 섹션만 쓰고 나머지는 그대로다(#217 · #287)")
    void toolkitRecordsSections() {
        // when
        WindowState next = WindowCapture.toolkit(PLACED, List.of("MEMORY"));

        // then
        assertThat(next.toolkit()).isEqualTo(PLACED.toolkit());
        assertThat(next.toolkitCollapsed()).containsExactly("MEMORY");
        assertThat(next.sidebar()).isEqualTo(PLACED.sidebar());
        assertThat(next.bounds()).isEqualTo(PLACED.bounds());
    }

    @Test
    @DisplayName("프레임 · 사이드바를 기록해도 도구함의 접은 섹션은 남는다")
    void framedKeepsCollapsedSections() {
        // given
        WindowState folded = PLACED.withToolkitCollapsed(List.of("SKILL", "HOOK"));

        // when
        WindowState moved = WindowCapture.framed(folded, new Rectangle(1, 2, 300, 200), Frame.NORMAL);
        WindowState hidden = WindowCapture.sidebar(moved, new PanelState(false, 236), SidebarView.FOLDERS);

        // then
        assertThat(moved.toolkitCollapsed()).containsExactly("SKILL", "HOOK");
        assertThat(hidden.toolkitCollapsed()).containsExactly("SKILL", "HOOK");
    }

    @Test
    @DisplayName("사이드바 폭을 끌어 바꾸면 sidebar.width 에 쓴다 - 스키마 그대로, 도구함 폭은 그대로다(#294)")
    void sidebarRecordsWidth() {
        // when
        WindowState folders = WindowCapture.sidebar(PLACED, new PanelState(true, 320), SidebarView.FOLDERS);
        WindowState toolkit = WindowCapture.sidebar(PLACED, new PanelState(true, 320), SidebarView.TOOLKIT);
        WindowState hidden = WindowCapture.sidebar(PLACED, new PanelState(false, 320), SidebarView.TOOLKIT);

        // then
        assertThat(folders.sidebar()).isEqualTo(new PanelState(true, 320));
        assertThat(toolkit.sidebar()).isEqualTo(new PanelState(false, 320));
        assertThat(toolkit.toolkit()).isEqualTo(new PanelState(true, 300));
        assertThat(hidden.sidebar()).isEqualTo(new PanelState(false, 320));
    }

    @Test
    @DisplayName("산출물 화면은 sidebar 보임 + 화면 이름으로 쓴다 — 예전 앱은 작업 폴더로 읽는다. 다른 화면으로 바꾸거나 접으면 이름을 지운다(#330)")
    void artifactsRecordTheirName() {
        // when
        WindowState artifacts = WindowCapture.sidebar(PLACED, new PanelState(true, 236), SidebarView.ARTIFACTS);
        WindowState moved = WindowCapture.framed(artifacts, new Rectangle(1, 2, 300, 200), Frame.NORMAL);
        WindowState toolkit = WindowCapture.sidebar(artifacts, new PanelState(true, 236), SidebarView.TOOLKIT);
        WindowState hidden = WindowCapture.sidebar(artifacts, new PanelState(false, 236), SidebarView.ARTIFACTS);

        // then
        assertThat(artifacts.sidebar().visible()).isTrue();
        assertThat(artifacts.toolkit().visible()).isFalse();
        assertThat(moved.sidebarView()).contains("artifacts");
        assertThat(toolkit.sidebarView()).isEmpty();
        assertThat(hidden.sidebarView()).isEmpty();
        assertThat(hidden.sidebar().visible()).isFalse();
    }
}
