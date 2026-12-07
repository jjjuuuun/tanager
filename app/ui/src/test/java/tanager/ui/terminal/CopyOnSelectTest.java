package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import com.jediterm.terminal.Terminal;
import com.jediterm.terminal.emulator.mouse.MouseMode;
import com.jediterm.terminal.ui.TerminalPanel;
import java.awt.Dimension;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.ClipboardOwner;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.TerminalConfig;
import tanager.ui.measure.PaneMeter;

/**
 * 선택하면 복사(#388): 켜져 있으면 마우스로 끌어 선택을 끝내는 순간(버튼을 놓을 때) · 단어(더블클릭) · 줄(세 번 클릭)을 고르는 순간 시스템 클립보드에
 * 한 번 넣는다. 끌기 도중에는 넣지 않는다(Windows 클립보드 기록 Win+V 에 중간 선택이 쌓이지 않게).
 */
class CopyOnSelectTest {
    private static final String LINE = "hello world";
    private static final int WORLD_COLUMN = 8;

    private Clipboard clipboard = new RecordingClipboard();
    private TerminalSettings settings;
    private TanagerTermWidget widget;
    private TerminalPanel panel;
    private Dimension cell;

    private void open(boolean copyOnSelect) throws Exception {
        settings = TerminalCanvas.settings(14, 1.2);
        settings.apply(
                new TerminalConfig("D2Coding", 14, 1.2, 100, TerminalConfig.ColorSchemes.defaults(), copyOnSelect));
        TerminalCanvas.onEdt(() -> {
            Clipboard target = clipboard;
            widget = new TanagerTermWidget(settings, PaneMeter.OFF, () -> target);
            panel = widget.getTerminalPanel();
            cell = settings.cellArea(panel, 1, 1);
            panel.setSize(
                    TerminalCanvas.INSET_X + TerminalCanvas.COLUMNS * cell.width, TerminalCanvas.ROWS * cell.height);
            Terminal terminal = widget.getTerminal();
            terminal.cursorPosition(1, 1);
            terminal.writeCharacters(LINE);
            return null;
        });
    }

    @AfterEach
    void close() {
        if (widget != null) {
            SwingUtilities.invokeLater(widget::close);
        }
    }

    @Test
    @DisplayName("켜져 있으면 끌어서 고른 글자를 놓을 때 한 번 클립보드에 넣는다 — 끌기 도중에는 넣지 않는다")
    void dragCopiesOnRelease() throws Exception {
        // given
        open(true);

        // when
        mouse(MouseEvent.MOUSE_PRESSED, 0, 1, 0);
        drag(2, 0);
        drag(4, 0);

        // then
        assertThat(copied()).isEmpty();

        // when
        mouse(MouseEvent.MOUSE_RELEASED, 4, 1, 0);

        // then
        assertThat(copied()).containsExactly("hello");
    }

    @Test
    @DisplayName("켜져 있으면 더블클릭한 단어를 클립보드에 넣는다")
    void doubleClickCopiesWord() throws Exception {
        // given
        open(true);

        // when
        click(WORLD_COLUMN, 1);
        click(WORLD_COLUMN, 2);

        // then
        assertThat(copied()).containsExactly("world");
    }

    @Test
    @DisplayName("켜져 있으면 세 번 클릭한 줄을 클립보드에 넣는다(단어 다음에 줄)")
    void tripleClickCopiesLine() throws Exception {
        // given
        open(true);

        // when
        click(WORLD_COLUMN, 1);
        click(WORLD_COLUMN, 2);
        click(WORLD_COLUMN, 3);

        // then
        assertThat(copied()).hasSize(2);
        assertThat(copied().getLast().strip()).isEqualTo(LINE);
    }

    @Test
    @DisplayName("네 번째 클릭은 JediTerm 이 고르지 않으므로 줄을 다시 넣지 않는다")
    void fourthClickDoesNotCopyAgain() throws Exception {
        // given
        open(true);

        // when
        click(WORLD_COLUMN, 1);
        click(WORLD_COLUMN, 2);
        click(WORLD_COLUMN, 3);
        click(WORLD_COLUMN, 4);

        // then
        assertThat(copied()).hasSize(2);
    }

    @Test
    @DisplayName("클립보드가 거절해도(다른 프로그램이 잡고 있음) 끌기 · 놓기는 예외 없이 끝나고 선택은 남는다")
    void refusedClipboardKeepsSelection() throws Exception {
        // given
        clipboard = new BusyClipboard();
        open(true);

        // when
        mouse(MouseEvent.MOUSE_PRESSED, 0, 1, 0);
        drag(4, 0);
        mouse(MouseEvent.MOUSE_RELEASED, 4, 1, 0);

        // then
        assertThat(panel.getSelection()).isNotNull();
        assertThat(((BusyClipboard) clipboard).attempts).isEqualTo(1);
    }

    @Test
    @DisplayName("한 번 클릭(선택 없음)은 클립보드를 건드리지 않는다")
    void singleClickKeepsClipboard() throws Exception {
        // given
        open(true);

        // when
        click(WORLD_COLUMN, 1);

        // then
        assertThat(copied()).isEmpty();
    }

    @Test
    @DisplayName("꺼져 있으면 끌어 고르거나 더블클릭해도 클립보드는 그대로다(선택은 된다)")
    void offKeepsClipboard() throws Exception {
        // given
        open(false);

        // when
        mouse(MouseEvent.MOUSE_PRESSED, 0, 1, 0);
        drag(4, 0);
        mouse(MouseEvent.MOUSE_RELEASED, 4, 1, 0);
        click(WORLD_COLUMN, 1);
        click(WORLD_COLUMN, 2);

        // then
        assertThat(copied()).isEmpty();
        assertThat(panel.getSelection()).isNotNull();
    }

    @Test
    @DisplayName("프로그램이 마우스를 쓰는 중이면 그냥 끌기는 프로그램 몫이라 복사하지 않고, Shift+끌기로 고르면 복사한다")
    void mouseReportingNeedsShift() throws Exception {
        // vim · tmux 마우스 모드처럼 프로그램이 마우스 보고를 켜면 그냥 끌기는 프로그램에 가고 터미널은 고르지 않는다.
        // JediTerm 처럼 Shift 를 누른 끌기만 터미널 선택이고, 그때만 복사한다(isLocalMouseAction 과 같은 판정)
        // given
        open(true);
        TerminalCanvas.onEdt(() -> {
            widget.getTerminal().setMouseMode(MouseMode.MOUSE_REPORTING_NORMAL);
            return null;
        });

        // when
        mouse(MouseEvent.MOUSE_PRESSED, 0, 1, 0);
        drag(4, 0);
        mouse(MouseEvent.MOUSE_RELEASED, 4, 1, 0);

        // then
        assertThat(copied()).isEmpty();

        // when
        mouse(MouseEvent.MOUSE_PRESSED, 0, 1, InputEvent.SHIFT_DOWN_MASK);
        drag(4, InputEvent.SHIFT_DOWN_MASK);
        mouse(MouseEvent.MOUSE_RELEASED, 4, 1, InputEvent.SHIFT_DOWN_MASK);

        // then
        assertThat(copied()).containsExactly("hello");
    }

    @Test
    @DisplayName("실행 중에 끄면 그다음 선택부터 복사하지 않는다")
    void turningOffAppliesToNextSelection() throws Exception {
        // given
        open(true);

        // when
        settings.apply(new TerminalConfig("D2Coding", 14, 1.2, 100, TerminalConfig.ColorSchemes.defaults(), false));
        click(WORLD_COLUMN, 1);
        click(WORLD_COLUMN, 2);

        // then
        assertThat(copied()).isEmpty();
    }

    private List<String> copied() {
        return ((RecordingClipboard) clipboard).copied;
    }

    private void click(int column, int count) throws Exception {
        mouse(MouseEvent.MOUSE_PRESSED, column, count, 0);
        mouse(MouseEvent.MOUSE_RELEASED, column, count, 0);
        mouse(MouseEvent.MOUSE_CLICKED, column, count, 0);
    }

    private void drag(int column, int modifiers) throws Exception {
        dispatch(new MouseEvent(
                panel,
                MouseEvent.MOUSE_DRAGGED,
                System.currentTimeMillis(),
                InputEvent.BUTTON1_DOWN_MASK | modifiers,
                x(column),
                y(),
                0,
                false,
                MouseEvent.NOBUTTON));
    }

    private void mouse(int id, int column, int count, int modifiers) throws Exception {
        int down = id == MouseEvent.MOUSE_PRESSED ? InputEvent.BUTTON1_DOWN_MASK : 0;
        dispatch(new MouseEvent(
                panel,
                id,
                System.currentTimeMillis(),
                down | modifiers,
                x(column),
                y(),
                count,
                false,
                MouseEvent.BUTTON1));
    }

    private void dispatch(MouseEvent event) throws Exception {
        TerminalCanvas.onEdt(() -> {
            panel.dispatchEvent(event);
            return null;
        });
    }

    // 칸 가운데
    private int x(int column) {
        return TerminalCanvas.INSET_X + column * cell.width + cell.width / 2;
    }

    private int y() {
        return cell.height / 2;
    }

    /** Windows 에서 다른 프로그램이 클립보드를 잡고 있을 때처럼 늘 거절하는 클립보드. */
    private static final class BusyClipboard extends Clipboard {
        int attempts;

        BusyClipboard() {
            super("busy");
        }

        @Override
        public synchronized void setContents(Transferable contents, ClipboardOwner owner) {
            attempts++;
            throw new IllegalStateException("cannot open system clipboard");
        }
    }

    /** 넣은 글자를 차례로 남기는 클립보드. 화면 없는(headless) 테스트에서 시스템 클립보드 대신 쓴다. */
    private static final class RecordingClipboard extends Clipboard {
        final List<String> copied = new ArrayList<>();

        RecordingClipboard() {
            super("test");
        }

        @Override
        public synchronized void setContents(Transferable contents, ClipboardOwner owner) {
            try {
                copied.add((String) contents.getTransferData(DataFlavor.stringFlavor));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            super.setContents(contents, owner);
        }
    }
}
