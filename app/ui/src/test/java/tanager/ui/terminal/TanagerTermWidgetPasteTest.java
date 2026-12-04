package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ScriptedTerminalStream;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftTheme;

/** 끌어 놓은 경로를 붙여넣기처럼 보낸다 — 안쪽 프로그램이 bracketed paste 를 켰으면 감싼다(#384). */
class TanagerTermWidgetPasteTest {
    private static final Duration WAIT = Duration.ofSeconds(2);
    private static final String START = "\u001b[200~";
    private static final String END = "\u001b[201~";

    private TanagerTermWidget widget;
    private StreamTtyConnector connector;

    @AfterEach
    void close() throws Exception {
        SwingUtilities.invokeAndWait(widget::close);
        connector.close();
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

    private ScriptedTerminalStream start(ScriptedTerminalStream stream) throws Exception {
        TerminalSettings settings = new TerminalSettings(TerminalFontSet.fallback(), JediTermColors.of(SoftTheme.DARK));
        widget = onEdt(() -> new TanagerTermWidget(settings));
        connector = StreamTtyConnector.attach(stream, "paste");
        onEdt(() -> {
            widget.setSize(800, 400);
            widget.getTerminalPanel().setSize(780, 400);
            widget.setTtyConnector(connector);
            widget.start();
            return null;
        });
        stream.start();
        return stream;
    }

    @Test
    @DisplayName("bracketed paste 가 꺼져 있으면 글자 그대로다")
    void plainWhenBracketedPasteOff() throws Exception {
        // given
        start(new ScriptedTerminalStream(1).whenStarted(s -> s.emit("$ ")));
        await().atMost(WAIT)
                .until(() -> widget.getTerminalTextBuffer().getLine(0).getText().startsWith("$"));

        // when · then
        assertThat(onEdt(() -> widget.pasted("/mnt/c/a.txt"))).isEqualTo("/mnt/c/a.txt");
    }

    @Test
    @DisplayName("안쪽 프로그램이 bracketed paste 를 켜면(ESC[?2004h) 붙여넣기 표시로 감싸고, 끄면(ESC[?2004l) 다시 그대로다")
    void wrappedWhileBracketedPasteOn() throws Exception {
        // given
        ScriptedTerminalStream stream =
                start(new ScriptedTerminalStream(1).whenStarted(s -> s.emit("\u001b[?2004h$ ")));
        await().atMost(WAIT).until(() -> onEdt(() -> widget.pasted("x")).equals(START + "x" + END));

        // when
        String on = onEdt(() -> widget.pasted("'/mnt/c/my docs/b.txt'"));
        stream.emit("\u001b[?2004l");
        await().atMost(WAIT).until(() -> onEdt(() -> widget.pasted("x")).equals("x"));

        // then
        assertThat(on).isEqualTo(START + "'/mnt/c/my docs/b.txt'" + END);
    }
}
