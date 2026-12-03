package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.workspace.PanelState;
import tanager.domain.workspace.WindowState;
import tanager.ui.chrome.SidebarView;
import tanager.ui.motion.Motion;

/** 사이드바 자리(#152 · #287). 화면 없이 배치만 본다. 전환 진행은 AnimatorTest 가 본다. */
class SidebarSlotTest {
    private static final int WIDTH = 240;
    private static final Motion OFF = new Motion(Duration.ofMillis(180), false);
    private static final Motion ON = new Motion(Duration.ofMillis(180), true);

    private static JPanel sidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setPreferredSize(new Dimension(WIDTH, 0));
        return sidebar;
    }

    // 작업 폴더 화면으로, 사이드바의 지금 선호 너비로 보이는 자리
    private static SidebarSlot slot(JPanel sidebar, Supplier<Motion> motion) {
        return slot(sidebar, motion, new PanelState(true, sidebar.getPreferredSize().width));
    }

    private static SidebarSlot slot(JPanel sidebar, Supplier<Motion> motion, PanelState state) {
        return new SidebarSlot(SidebarScreens.of(sidebar, new JPanel()), motion, state, SidebarView.FOLDERS);
    }

    private static WindowState saved(boolean folders, boolean toolkit) {
        return new WindowState(Optional.empty(), false, new PanelState(folders, 250), new PanelState(toolkit, 300));
    }

    private static void onEdt(Runnable action) throws Exception {
        SwingUtilities.invokeAndWait(action);
    }

    @Test
    @DisplayName("다 보이면 사이드바를 자리 전체에 놓고 선호 너비는 사이드바 너비다")
    void fullyShown() throws Exception {
        onEdt(() -> {
            // given
            JPanel sidebar = sidebar();
            SidebarSlot slot = slot(sidebar, () -> OFF);

            // when
            slot.component().setSize(WIDTH, 100);
            slot.component().doLayout();

            // then
            assertThat(slot.shown()).isTrue();
            assertThat(slot.component().getPreferredSize().width).isEqualTo(WIDTH);
            assertThat(sidebar.getBounds()).isEqualTo(new Rectangle(0, 0, WIDTH, 100));
        });
    }

    @Test
    @DisplayName("전환 중에는 사이드바가 왼쪽으로 밀려 나간다 — 자리 크기는 그대로라 터미널 크기가 바뀌지 않는다")
    void slidesWithoutResizingSlot() throws Exception {
        onEdt(() -> {
            // given
            JPanel sidebar = sidebar();
            SidebarSlot slot = slot(sidebar, () -> OFF);
            slot.component().setSize(WIDTH, 100);

            // when
            slot.reveal(0.25);

            // then
            assertThat(sidebar.getBounds()).isEqualTo(new Rectangle(-180, 0, WIDTH, 100));
            assertThat(slot.component().getPreferredSize().width).isEqualTo(WIDTH);
        });
    }

    @Test
    @DisplayName("애니메이션이 꺼져 있으면 hide 는 바로 자리를 숨긴다")
    void hideInstantly() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(sidebar(), () -> OFF);

            // when
            slot.hide();

            // then
            assertThat(slot.shown()).isFalse();
            assertThat(slot.component().isVisible()).isFalse();
        });
    }

    @Test
    @DisplayName("숨긴 뒤 show 하면 자리가 다시 보이고 사이드바가 제자리에 있다")
    void showAgain() throws Exception {
        onEdt(() -> {
            // given
            JPanel sidebar = sidebar();
            SidebarSlot slot = slot(sidebar, () -> OFF);
            slot.hide();

            // when
            slot.show();
            slot.component().setSize(WIDTH, 100);
            slot.component().doLayout();

            // then
            assertThat(slot.shown()).isTrue();
            assertThat(slot.component().isVisible()).isTrue();
            assertThat(sidebar.getX()).isZero();
        });
    }

    @Test
    @DisplayName("접힌 상태로 만들면 처음부터 자리가 보이지 않는다 — 전환 없이 숨긴 채 뜬다")
    void startsHidden() throws Exception {
        onEdt(() -> {
            // given
            JPanel sidebar = sidebar();

            // when
            SidebarSlot slot = slot(sidebar, () -> OFF, new PanelState(false, 300));

            // then
            assertThat(slot.shown()).isFalse();
            assertThat(slot.component().isVisible()).isFalse();
            assertThat(slot.state()).isEqualTo(new PanelState(false, 300));
        });
    }

    @Test
    @DisplayName("접힌 채 만든 뒤 show 하면 저장된 폭으로 제자리에 보인다")
    void startsHiddenThenShows() throws Exception {
        onEdt(() -> {
            // given
            JPanel sidebar = sidebar();
            SidebarSlot slot = slot(sidebar, () -> OFF, new PanelState(false, 300));

            // when
            slot.show();
            slot.component().setSize(300, 100);
            slot.component().doLayout();

            // then
            assertThat(slot.state()).isEqualTo(new PanelState(true, 300));
            assertThat(slot.component().isVisible()).isTrue();
            assertThat(sidebar.getBounds()).isEqualTo(new Rectangle(0, 0, 300, 100));
        });
    }

    @Test
    @DisplayName("저장된 폭이 사이드바의 선호 너비가 된다")
    void savedWidthBecomesPreferredWidth() throws Exception {
        onEdt(() -> {
            // when
            SidebarSlot slot = slot(sidebar(), () -> OFF, new PanelState(true, 236));

            // then
            assertThat(slot.component().getPreferredSize().width).isEqualTo(236);
            assertThat(slot.state()).isEqualTo(new PanelState(true, 236));
        });
    }

    @Test
    @DisplayName("손으로 고친 터무니없는 폭(0 · 5000)은 쓸 수 있는 범위로 줄인다")
    void absurdWidthIsClamped() throws Exception {
        onEdt(() -> {
            // when
            SidebarSlot narrow = slot(sidebar(), () -> OFF, new PanelState(true, 0));
            SidebarSlot wide = slot(sidebar(), () -> OFF, new PanelState(true, 5000));

            // then
            assertThat(narrow.state().width()).isEqualTo(SidebarSlot.MIN_WIDTH);
            assertThat(wide.state().width()).isEqualTo(SidebarSlot.MAX_WIDTH);
        });
    }

    @Test
    @DisplayName("보이는 화면(작업 폴더)을 누르면 접고, 다시 누르면 편다")
    void pressSameViewToggles() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(sidebar(), () -> OFF);

            // when / then
            slot.press(SidebarView.FOLDERS);
            assertThat(slot.shown()).isFalse();
            slot.press(SidebarView.FOLDERS);
            assertThat(slot.shown()).isTrue();
        });
    }

    @Test
    @DisplayName("켜짐으로 시작해 실행 중 애니메이션을 끄면 다음 숨기기는 전환 없이 바로 자리를 숨긴다(#249)")
    void turnedOffWhileRunningHidesInstantly() throws Exception {
        onEdt(() -> {
            // given
            AtomicReference<Motion> live = new AtomicReference<>(ON);
            SidebarSlot slot = slot(sidebar(), live::get);

            // when
            live.set(OFF);
            slot.hide();

            // then
            assertThat(slot.component().isVisible()).isFalse();
        });
    }

    @Test
    @DisplayName("작업 폴더를 보이는 중 도구함을 누르면 같은 자리 · 같은 폭에 도구함이 보이고, 한 번 더 누르면 접힌다(#287)")
    void pressSwitchesThenCollapses() throws Exception {
        onEdt(() -> {
            // given
            JPanel folders = sidebar();
            JPanel toolkit = new JPanel();
            SidebarSlot slot = new SidebarSlot(
                    SidebarScreens.of(folders, toolkit), () -> OFF, new PanelState(true, WIDTH), SidebarView.FOLDERS);

            // when
            slot.press(SidebarView.TOOLKIT);
            slot.component().setSize(WIDTH, 100);
            slot.component().doLayout();

            // then
            assertThat(slot.shown()).isTrue();
            assertThat(slot.view()).isEqualTo(SidebarView.TOOLKIT);
            assertThat(slot.showing(SidebarView.TOOLKIT)).isTrue();
            assertThat(slot.showing(SidebarView.FOLDERS)).isFalse();
            assertThat(toolkit.isVisible()).isTrue();
            assertThat(folders.isVisible()).isFalse();
            assertThat(toolkit.getBounds()).isEqualTo(new Rectangle(0, 0, WIDTH, 100));
            assertThat(slot.component().getPreferredSize().width).isEqualTo(WIDTH);

            // when - 보이는 화면의 버튼을 다시 누른다
            slot.press(SidebarView.TOOLKIT);

            // then
            assertThat(slot.shown()).isFalse();
            assertThat(slot.component().isVisible()).isFalse();
            assertThat(slot.showing(SidebarView.TOOLKIT)).isFalse();
        });
    }

    @Test
    @DisplayName("접혀 있을 때 작업 폴더를 누르면 작업 폴더 화면으로 펼친다 - 마지막 화면이 도구함이었어도(#287)")
    void pressOpensCollapsed() throws Exception {
        onEdt(() -> {
            // given
            JPanel folders = sidebar();
            JPanel toolkit = new JPanel();
            SidebarSlot slot = new SidebarSlot(
                    SidebarScreens.of(folders, toolkit), () -> OFF, new PanelState(false, WIDTH), SidebarView.TOOLKIT);

            // when
            slot.press(SidebarView.FOLDERS);

            // then
            assertThat(slot.showing(SidebarView.FOLDERS)).isTrue();
            assertThat(slot.component().isVisible()).isTrue();
            assertThat(folders.isVisible()).isTrue();
            assertThat(toolkit.isVisible()).isFalse();
        });
    }

    @Test
    @DisplayName("open 은 접혀 있거나 다른 화면이어도 그 화면을 보인다 - 이미 보이면 그대로다(폴더 찾기, #287)")
    void openNeverCollapses() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = new SidebarSlot(
                    SidebarScreens.of(sidebar(), new JPanel()),
                    () -> OFF,
                    new PanelState(true, WIDTH),
                    SidebarView.TOOLKIT);

            // when
            slot.open(SidebarView.FOLDERS);
            slot.open(SidebarView.FOLDERS);

            // then
            assertThat(slot.showing(SidebarView.FOLDERS)).isTrue();
        });
    }

    @Test
    @DisplayName("예전 state.json 을 스키마 그대로 읽는다: 도구함만 보였으면 도구함 화면, 둘 다면 작업 폴더, 둘 다 아니면 접힘 - 폭은 사이드바 폭(#287)")
    void restoresFromSavedWindowState() throws Exception {
        onEdt(() -> {
            // when
            SidebarSlot toolkitOnly =
                    SidebarSlot.restored(SidebarScreens.of(sidebar(), new JPanel()), () -> OFF, saved(false, true));
            SidebarSlot both =
                    SidebarSlot.restored(SidebarScreens.of(sidebar(), new JPanel()), () -> OFF, saved(true, true));
            SidebarSlot folders =
                    SidebarSlot.restored(SidebarScreens.of(sidebar(), new JPanel()), () -> OFF, saved(true, false));
            SidebarSlot none =
                    SidebarSlot.restored(SidebarScreens.of(sidebar(), new JPanel()), () -> OFF, saved(false, false));

            // then
            assertThat(toolkitOnly.showing(SidebarView.TOOLKIT)).isTrue();
            assertThat(both.showing(SidebarView.FOLDERS)).isTrue();
            assertThat(folders.showing(SidebarView.FOLDERS)).isTrue();
            assertThat(none.shown()).isFalse();
            assertThat(none.view()).isEqualTo(SidebarView.FOLDERS);
            assertThat(toolkitOnly.state()).isEqualTo(new PanelState(true, 250));
        });
    }

    @Test
    @DisplayName("폭을 바꾸면 저장할 폭과 선호 너비가 바뀌고, 작업 폴더 · 도구함 두 화면이 같은 폭이다(#294)")
    void resizeAppliesToBothViews() throws Exception {
        onEdt(() -> {
            // given
            JPanel folders = sidebar();
            JPanel toolkit = new JPanel();
            SidebarSlot slot = new SidebarSlot(
                    SidebarScreens.of(folders, toolkit), () -> OFF, new PanelState(true, WIDTH), SidebarView.FOLDERS);

            // when
            boolean changed = slot.resize(320);
            slot.press(SidebarView.TOOLKIT);

            // then
            assertThat(changed).isTrue();
            assertThat(slot.width()).isEqualTo(320);
            assertThat(slot.state()).isEqualTo(new PanelState(true, 320));
            assertThat(slot.component().getPreferredSize().width).isEqualTo(320);
            assertThat(folders.getPreferredSize().width).isEqualTo(320);
            assertThat(toolkit.getPreferredSize().width).isEqualTo(320);
        });
    }

    @Test
    @DisplayName("같은 폭으로 바꾸면 아무 일도 없고, 범위 밖 폭은 160 ~ 640 으로 줄인다(#294)")
    void resizeSameOrClamped() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(sidebar(), () -> OFF);

            // when / then
            assertThat(slot.resize(WIDTH)).isFalse();
            slot.resize(10);
            assertThat(slot.width()).isEqualTo(SidebarSlot.MIN_WIDTH);
            slot.resize(5000);
            assertThat(slot.width()).isEqualTo(SidebarSlot.MAX_WIDTH);
        });
    }

    @Test
    @DisplayName("접었다 다시 펴면 마지막으로 바꾼 폭이다(#294)")
    void collapsedKeepsLastWidth() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(sidebar(), () -> OFF);
            slot.resize(300);

            // when
            slot.hide();
            slot.show();

            // then
            assertThat(slot.state()).isEqualTo(new PanelState(true, 300));
        });
    }

    @Test
    @DisplayName("산출물 화면도 같은 자리 · 폭에서 바꿔 보이고 다시 누르면 접힌다(#330)")
    void artifactsShareTheSlot() throws Exception {
        onEdt(() -> {
            // given
            var screens = SidebarScreens.of(sidebar(), new JPanel());
            SidebarSlot slot = new SidebarSlot(screens, () -> OFF, new PanelState(true, WIDTH), SidebarView.FOLDERS);

            // when
            slot.press(SidebarView.ARTIFACTS);

            // then
            assertThat(slot.showing(SidebarView.ARTIFACTS)).isTrue();
            assertThat(screens.get(SidebarView.ARTIFACTS).isVisible()).isTrue();
            assertThat(screens.get(SidebarView.FOLDERS).isVisible()).isFalse();
            assertThat(slot.component().getPreferredSize().width).isEqualTo(WIDTH);

            // when
            slot.press(SidebarView.ARTIFACTS);

            // then
            assertThat(slot.shown()).isFalse();
        });
    }

    @Test
    @DisplayName("저장된 화면 이름으로 되살린다 — 모르는 이름이면 작업 폴더, 접혀 있었으면 접힌 채다(#330)")
    void restoresNamedView() throws Exception {
        onEdt(() -> {
            // when
            SidebarSlot artifacts = restored(true, "artifacts");
            SidebarSlot data = restored(true, "data");
            SidebarSlot unknown = restored(true, "future");
            SidebarSlot hidden = restored(false, "artifacts");

            // then
            assertThat(artifacts.showing(SidebarView.ARTIFACTS)).isTrue();
            assertThat(data.showing(SidebarView.DATA)).isTrue();
            assertThat(unknown.showing(SidebarView.FOLDERS)).isTrue();
            assertThat(hidden.shown()).isFalse();
        });
    }

    private static SidebarSlot restored(boolean visible, String view) {
        return SidebarSlot.restored(
                SidebarScreens.of(sidebar(), new JPanel()),
                () -> OFF,
                new WindowState(
                        Optional.empty(),
                        false,
                        new PanelState(visible, WIDTH),
                        new PanelState(false, 300),
                        List.of(),
                        Optional.of(view)));
    }
}
