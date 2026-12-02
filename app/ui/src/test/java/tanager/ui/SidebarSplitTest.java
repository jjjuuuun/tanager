package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.workspace.PanelState;
import tanager.ui.chrome.SidebarView;
import tanager.ui.motion.Motion;

/**
 * 레일 · 사이드바 · 탭 줄과 터미널 영역을 한 줄에 놓고, 사이드바와 터미널 영역 사이 경계를 끌어 폭을 바꾼다(#294). 화면 없이 배치와 마우스 처리만 본다.
 */
class SidebarSplitTest {
    private static final Motion OFF = new Motion(Duration.ofMillis(180), false);
    private static final int RAIL = 48;
    private static final int HEIGHT = 500;

    private final AtomicInteger resized = new AtomicInteger();
    private final JPanel rail = new JPanel();
    private final JPanel main = new JPanel();

    private SidebarSlot slot(PanelState state) {
        rail.setPreferredSize(new Dimension(RAIL, 0));
        return new SidebarSlot(SidebarScreens.of(new JPanel(), new JPanel()), () -> OFF, state, SidebarView.FOLDERS);
    }

    private SidebarSplit split(SidebarSlot slot, int width) {
        SidebarSplit split = new SidebarSplit(rail, slot, main, resized::incrementAndGet);
        split.component().setSize(width, HEIGHT);
        split.component().doLayout();
        return split;
    }

    private static void onEdt(Runnable action) throws Exception {
        SwingUtilities.invokeAndWait(action);
    }

    private static MouseEvent mouse(JComponent source, int id, int screenX, int modifiers, int clicks, int button) {
        return new MouseEvent(source, id, 0L, modifiers, 1, 10, screenX, 10, clicks, false, button);
    }

    private static void press(JComponent sash, int screenX) {
        MouseEvent e =
                mouse(sash, MouseEvent.MOUSE_PRESSED, screenX, InputEvent.BUTTON1_DOWN_MASK, 1, MouseEvent.BUTTON1);
        for (MouseListener listener : sash.getMouseListeners()) {
            listener.mousePressed(e);
        }
    }

    private static void drag(JComponent sash, int screenX) {
        MouseEvent e =
                mouse(sash, MouseEvent.MOUSE_DRAGGED, screenX, InputEvent.BUTTON1_DOWN_MASK, 0, MouseEvent.NOBUTTON);
        for (MouseMotionListener listener : sash.getMouseMotionListeners()) {
            listener.mouseDragged(e);
        }
    }

    private static void release(JComponent sash, int screenX, int clicks) {
        MouseEvent e = mouse(sash, MouseEvent.MOUSE_RELEASED, screenX, 0, clicks, MouseEvent.BUTTON1);
        for (MouseListener listener : sash.getMouseListeners()) {
            listener.mouseReleased(e);
        }
    }

    private static void doubleClick(JComponent sash, int screenX) {
        press(sash, screenX);
        release(sash, screenX, 2);
        MouseEvent e = mouse(sash, MouseEvent.MOUSE_CLICKED, screenX, 0, 2, MouseEvent.BUTTON1);
        for (MouseListener listener : sash.getMouseListeners()) {
            listener.mouseClicked(e);
        }
    }

    @Test
    @DisplayName("레일 · 사이드바(저장된 폭) · 메인 영역 순으로 놓고, 끌 수 있는 곳은 사이드바 오른쪽 경계 좌우다")
    void layout() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(true, 240));

            // when
            SidebarSplit split = split(slot, 1200);

            // then
            assertThat(rail.getBounds()).isEqualTo(new Rectangle(0, 0, RAIL, HEIGHT));
            assertThat(slot.component().getBounds()).isEqualTo(new Rectangle(RAIL, 0, 240, HEIGHT));
            assertThat(main.getBounds()).isEqualTo(new Rectangle(RAIL + 240, 0, 1200 - RAIL - 240, HEIGHT));
            assertThat(split.sash().isVisible()).isTrue();
            assertThat(split.sash().getBounds()).isEqualTo(SidebarWidth.grip(RAIL + 240, HEIGHT));
            assertThat(split.sash().getCursor().getType()).isEqualTo(Cursor.E_RESIZE_CURSOR);
            assertThat(split.sash().getToolTipText()).isNotBlank();
        });
    }

    @Test
    @DisplayName("창이 좁으면 사이드바는 창 폭의 50% · 터미널 최소 폭 안으로 보이되 저장된 폭은 그대로다")
    void narrowWindowLimitsShownWidth() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(true, 400));

            // when
            split(slot, 700);

            // then
            assertThat(slot.component().getWidth()).isEqualTo(SidebarWidth.limit(400, 700, RAIL));
            assertThat(slot.width()).isEqualTo(400);
        });
    }

    @Test
    @DisplayName("사이드바가 접혀 있으면 메인 영역이 레일 바로 옆에서 시작하고 경계를 끌 수 없다")
    void collapsedHasNoSash() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(false, 240));

            // when
            SidebarSplit split = split(slot, 1200);

            // then
            assertThat(main.getBounds()).isEqualTo(new Rectangle(RAIL, 0, 1200 - RAIL, HEIGHT));
            assertThat(split.sash().isVisible()).isFalse();
        });
    }

    @Test
    @DisplayName("끄는 동안은 미리보기 선만 움직이고 폭은 그대로다 - 놓을 때 한 번 바꾸고 알린다")
    void dragPreviewsThenCommitsOnRelease() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(true, 240));
            SidebarSplit split = split(slot, 1200);
            JComponent sash = split.sash();

            // when
            press(sash, 1000);
            drag(sash, 1030);
            drag(sash, 1064);

            // then - 아직 폭은 그대로, 선은 새 경계 자리
            assertThat(slot.width()).isEqualTo(240);
            assertThat(resized).hasValue(0);
            assertThat(split.preview().isVisible()).isTrue();
            assertThat(split.preview().getX()).isEqualTo(RAIL + 304 - 1);

            // when
            release(sash, 1064, 1);

            // then
            assertThat(slot.width()).isEqualTo(304);
            assertThat(resized).hasValue(1);
            assertThat(split.preview().isVisible()).isFalse();
        });
    }

    @Test
    @DisplayName("끌어도 160 ~ 창 폭 50% 밖으로는 가지 않는다")
    void dragIsLimited() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(true, 240));
            SidebarSplit split = split(slot, 1200);

            // when
            press(split.sash(), 1000);
            release(split.sash(), 2500, 1);

            // then
            assertThat(slot.width()).isEqualTo(600);

            // when
            press(split.sash(), 1000);
            release(split.sash(), 0, 1);

            // then
            assertThat(slot.width()).isEqualTo(SidebarWidth.MIN);
        });
    }

    @Test
    @DisplayName("움직이지 않고 놓으면(클릭) 폭도 알림도 그대로다 - 좁은 창에서 줄여 보인 폭을 저장하지 않는다")
    void clickWithoutMoveKeepsWidth() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(true, 400));
            SidebarSplit split = split(slot, 700);

            // when
            press(split.sash(), 500);
            release(split.sash(), 500, 1);

            // then
            assertThat(slot.width()).isEqualTo(400);
            assertThat(resized).hasValue(0);
        });
    }

    @Test
    @DisplayName("경계를 더블클릭하면 기본 폭 236 으로 돌아간다")
    void doubleClickResets() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(true, 400));
            SidebarSplit split = split(slot, 1200);

            // when
            doubleClick(split.sash(), 700);

            // then
            assertThat(slot.width()).isEqualTo(SidebarWidth.DEFAULT);
            assertThat(resized).hasValue(1);
        });
    }

    @Test
    @DisplayName("키보드(보기 메뉴 · 명령 팔레트)로 한 칸씩 넓히고 좁힌다")
    void keyboardSteps() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(true, 236));
            SidebarSplit split = split(slot, 1200);

            // when
            split.wider();
            split.wider();
            split.narrower();

            // then
            assertThat(slot.width()).isEqualTo(260);
            assertThat(resized).hasValue(3);
        });
    }

    @Test
    @DisplayName("접혀 있으면 키보드로도 폭을 바꾸지 않는다")
    void keyboardIgnoredWhenCollapsed() throws Exception {
        onEdt(() -> {
            // given
            SidebarSlot slot = slot(new PanelState(false, 236));
            SidebarSplit split = split(slot, 1200);

            // when
            split.wider();

            // then
            assertThat(slot.width()).isEqualTo(236);
            assertThat(resized).hasValue(0);
        });
    }
}
