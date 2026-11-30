package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.workspace.PanelState;
import tanager.ui.motion.Motion;

/** 도구함 패널 자리(#217): 오른쪽으로 밀어 넣고 빼는 접기 · 끌어서 폭 200~400. 화면 없이 배치만 본다. */
class ToolkitSlotTest {
    private static final Motion OFF = new Motion(Duration.ofMillis(180), false);
    private static final Motion ON = new Motion(Duration.ofMillis(180), true);

    private static void onEdt(Runnable action) throws Exception {
        SwingUtilities.invokeAndWait(action);
    }

    private static JPanel panel() {
        JPanel panel = new JPanel();
        panel.setPreferredSize(new Dimension(100, 0));
        return panel;
    }

    @Test
    @DisplayName("저장된 폭 264 가 자리의 선호 너비이고, 다 보이면 패널이 자리를 채운다")
    void savedWidth() throws Exception {
        onEdt(() -> {
            // given
            JPanel panel = panel();
            ToolkitSlot slot = new ToolkitSlot(panel, () -> OFF, new PanelState(true, 264));

            // when
            slot.component().setSize(264, 100);
            slot.component().doLayout();

            // then
            assertThat(slot.component().getPreferredSize().width).isEqualTo(264);
            assertThat(panel.getBounds()).isEqualTo(new Rectangle(0, 0, 264, 100));
            assertThat(slot.state()).isEqualTo(new PanelState(true, 264));
        });
    }

    @Test
    @DisplayName("전환 중에는 패널이 오른쪽으로 밀려 나간다 — 자리 크기는 그대로다")
    void slidesRight() throws Exception {
        onEdt(() -> {
            // given
            JPanel panel = panel();
            ToolkitSlot slot = new ToolkitSlot(panel, () -> OFF, new PanelState(true, 264));
            slot.component().setSize(264, 100);

            // when
            slot.reveal(0.25);

            // then
            assertThat(panel.getBounds()).isEqualTo(new Rectangle(198, 0, 264, 100));
            assertThat(slot.component().getPreferredSize().width).isEqualTo(264);
        });
    }

    @Test
    @DisplayName("OS 애니메이션을 끄면 toggle 은 바로 접는다 · 편다")
    void toggleInstantly() throws Exception {
        onEdt(() -> {
            // given
            ToolkitSlot slot = new ToolkitSlot(panel(), () -> OFF, new PanelState(true, 264));

            // when
            slot.toggle();

            // then
            assertThat(slot.shown()).isFalse();
            assertThat(slot.component().isVisible()).isFalse();

            // when
            slot.toggle();

            // then
            assertThat(slot.shown()).isTrue();
            assertThat(slot.component().isVisible()).isTrue();
        });
    }

    @Test
    @DisplayName("애니메이션이 켜져 있으면 숨기기는 전환 효과로 — 바로 자리를 숨기지 않는다")
    void hideAnimates() throws Exception {
        onEdt(() -> {
            // given
            ToolkitSlot slot = new ToolkitSlot(panel(), () -> ON, new PanelState(true, 264));

            // when
            slot.hide();

            // then
            assertThat(slot.shown()).isFalse();
            assertThat(slot.component().isVisible()).isTrue();
        });
    }

    @Test
    @DisplayName("접힌 채로 만들면 처음부터 자리가 보이지 않는다")
    void startsHidden() throws Exception {
        onEdt(() -> {
            // when
            ToolkitSlot slot = new ToolkitSlot(panel(), () -> OFF, new PanelState(false, 320));

            // then
            assertThat(slot.component().isVisible()).isFalse();
            assertThat(slot.state()).isEqualTo(new PanelState(false, 320));
        });
    }

    @Test
    @DisplayName("저장된 폭이 범위 밖이면 200 ~ 400 으로 줄인다")
    void clampsSavedWidth() throws Exception {
        onEdt(() -> {
            // when
            ToolkitSlot narrow = new ToolkitSlot(panel(), () -> OFF, new PanelState(true, 10));
            ToolkitSlot wide = new ToolkitSlot(panel(), () -> OFF, new PanelState(true, 900));

            // then
            assertThat(narrow.state().width()).isEqualTo(200);
            assertThat(wide.state().width()).isEqualTo(400);
        });
    }

    @Test
    @DisplayName("왼쪽 경계를 왼쪽으로 끌면 넓어지고 오른쪽으로 끌면 좁아진다(200 ~ 400)")
    void draggedWidth() {
        // then
        assertThat(ToolkitSlot.dragged(264, -56)).isEqualTo(320);
        assertThat(ToolkitSlot.dragged(264, 30)).isEqualTo(234);
        assertThat(ToolkitSlot.dragged(264, 500)).isEqualTo(200);
        assertThat(ToolkitSlot.dragged(264, -500)).isEqualTo(400);
    }

    @Test
    @DisplayName("끌기를 놓으면 폭을 한 번 바꾸고 알린다 — 같은 폭이면 알리지 않는다")
    void resizeOnRelease() throws Exception {
        onEdt(() -> {
            // given
            AtomicInteger changes = new AtomicInteger();
            ToolkitSlot slot = new ToolkitSlot(panel(), () -> OFF, new PanelState(true, 264));
            slot.onResized(changes::incrementAndGet);

            // when
            slot.resizeTo(320);
            slot.resizeTo(320);

            // then
            assertThat(slot.state()).isEqualTo(new PanelState(true, 320));
            assertThat(slot.component().getPreferredSize().width).isEqualTo(320);
            assertThat(changes).hasValue(1);
        });
    }
}
