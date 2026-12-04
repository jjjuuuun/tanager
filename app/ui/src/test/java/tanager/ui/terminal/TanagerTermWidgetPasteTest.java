package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jediterm.terminal.ui.TerminalAction;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ScriptedTerminalStream;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.measure.PaneMeter;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftTheme;

/**
 * 붙여넣기 연결(#384): 클립보드의 파일 목록 · 끌어 놓은 경로가 JediTerm 의 붙여넣기 동작을 거쳐 셸에 간다. 안쪽 프로그램이 bracketed paste 를
 * 켰으면 JediTerm 이 감싼다. 시스템 클립보드 대신 이 테스트의 클립보드를 쓴다.
 */
class TanagerTermWidgetPasteTest {
    private static final Duration WAIT = Duration.ofSeconds(2);
    private static final String START = "\u001b[200~";
    private static final String END = "\u001b[201~";

    private final Clipboard clipboard = new Clipboard("test");
    private final List<List<Path>> asked = new ArrayList<>();
    private TerminalSettings settings;
    private TanagerTermWidget widget;
    private StreamTtyConnector connector;

    @AfterEach
    void close() throws Exception {
        if (widget != null) {
            SwingUtilities.invokeAndWait(widget::close);
        }
        if (connector != null) {
            connector.close();
        }
    }

    private static <T> T onEdt(Callable<T> task) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Exception> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(task.call());
            } catch (Exception e) {
                failure.set(e);
            }
        });
        if (failure.get() != null) {
            throw failure.get();
        }
        return result.get();
    }

    /** 셸을 붙이고 {@code shown} 이 화면에 보일 때까지 기다린다(그 전의 출력 · 모드 전환이 에뮬레이터에 들어간 뒤). */
    private ScriptedTerminalStream start(String output, String shown) throws Exception {
        settings = new TerminalSettings(TerminalFontSet.fallback(), JediTermColors.of(SoftTheme.DARK));
        widget = onEdt(() -> new TanagerTermWidget(settings, PaneMeter.OFF, () -> clipboard));
        ScriptedTerminalStream stream = new ScriptedTerminalStream(1).whenStarted(s -> s.emit(output));
        connector = StreamTtyConnector.attach(stream, "paste");
        onEdt(() -> {
            widget.setSize(800, 400);
            widget.getTerminalPanel().setSize(780, 400);
            widget.setTtyConnector(connector);
            widget.start();
            return null;
        });
        stream.start();
        await().atMost(WAIT)
                .until(() -> widget.getTerminalTextBuffer().getLine(0).getText().startsWith(shown));
        return stream;
    }

    private static String sent(ScriptedTerminalStream stream) {
        StringBuilder all = new StringBuilder();
        for (byte[] chunk : stream.written()) {
            all.append(new String(chunk, StandardCharsets.UTF_8));
        }
        return all.toString();
    }

    // 키 · 메뉴 · 우클릭이 부르는 JediTerm 의 붙여넣기 동작
    private void pressPaste() throws Exception {
        onEdt(() -> {
            String name = settings.getPasteActionPresentation().getName();
            KeyEvent none = new KeyEvent(
                    widget.getTerminalPanel(),
                    KeyEvent.KEY_PRESSED,
                    0,
                    0,
                    KeyEvent.VK_UNDEFINED,
                    KeyEvent.CHAR_UNDEFINED);
            for (TerminalAction action : widget.getTerminalPanel().getActions()) {
                if (action.getName().equals(name)) {
                    action.actionPerformed(none);
                    return null;
                }
            }
            throw new AssertionError("붙여넣기 동작이 없다");
        });
    }

    /** 탐색기가 복사한 파일 목록. */
    private record Copied(List<File> files) implements Transferable {
        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[] {DataFlavor.javaFileListFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.javaFileListFlavor.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) {
                throw new UnsupportedFlavorException(flavor);
            }
            return files;
        }
    }

    @Test
    @DisplayName("클립보드에 파일 목록만 있으면 붙여넣기가 창의 형식으로 바꾼 경로를 셸에 보낸다 — bracketed paste 가 켜져 있으면 감싼다")
    void clipboardFilesArePastedThroughJediTerm() throws Exception {
        // given
        ScriptedTerminalStream stream = start("\u001b[?2004h$ ", "$");
        clipboard.setContents(new Copied(List.of(new File("C:\\my docs\\b.txt"))), null);
        onEdt(() -> {
            widget.pasteFilesAs(files -> {
                asked.add(files);
                return Optional.of("'/mnt/c/my docs/b.txt'");
            });
            return null;
        });

        // when
        pressPaste();

        // then
        await().atMost(WAIT).until(() -> sent(stream).contains(END));
        assertThat(sent(stream)).isEqualTo(START + "'/mnt/c/my docs/b.txt'" + END);
        assertThat(asked).containsExactly(List.of(Path.of("C:\\my docs\\b.txt")));
    }

    @Test
    @DisplayName("끌어 놓은 경로는 붙여넣기처럼 보낸다 — bracketed paste 가 꺼져 있으면 글자 그대로, 다음 붙여넣기는 다시 클립보드다")
    void droppedTextIsPastedOnce() throws Exception {
        // given
        ScriptedTerminalStream stream = start("$ ", "$");

        // when
        onEdt(() -> {
            widget.paste("/mnt/c/a.txt");
            return null;
        });
        await().atMost(WAIT).until(() -> sent(stream).equals("/mnt/c/a.txt"));
        pressPaste();

        // then: 클립보드가 비어 더 보낸 것이 없다
        assertThat(sent(stream)).isEqualTo("/mnt/c/a.txt");
    }

    @Test
    @DisplayName("안쪽 프로그램이 bracketed paste 를 켰으면(ESC[?2004h) 끌어 놓은 경로도 붙여넣기 표시로 감싼다")
    void droppedTextIsWrappedWhileBracketedPasteOn() throws Exception {
        // given
        ScriptedTerminalStream stream = start("\u001b[?2004h$ ", "$");

        // when
        onEdt(() -> {
            widget.paste("'/mnt/c/my docs/b.txt'");
            return null;
        });

        // then
        await().atMost(WAIT).until(() -> sent(stream).contains(END));
        assertThat(sent(stream)).isEqualTo(START + "'/mnt/c/my docs/b.txt'" + END);
    }
}
