package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.text.AttributedString;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tanager.application.port.out.ScriptedTerminalStream;

/** IME 로 조합 중인 글자는 확정 뒤와 같은 칸 · 같은 기준선에 그린다(#320). IME 는 가짜 {@link InputMethodEvent} 다. */
class TerminalCompositionTest {
    private static TanagerTermWidget.BundledBoldPanel panel(TerminalCanvas canvas) {
        return (TanagerTermWidget.BundledBoldPanel) canvas.widget.getTerminalPanel();
    }

    /** 앞의 {@code committed} 글자는 확정, 나머지는 조합 중. */
    private static void compose(TerminalCanvas canvas, String text, int committed) throws Exception {
        TerminalCanvas.onEdt(() -> {
            panel(canvas)
                    .processInputMethodEvent(new InputMethodEvent(
                            panel(canvas),
                            InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                            text.isEmpty() ? null : new AttributedString(text).getIterator(),
                            committed,
                            null,
                            null));
            return null;
        });
    }

    // 두 그림이 다른 픽셀을 모두 담는 가장 작은 사각형. 같으면 비어 있다
    private static Rectangle difference(BufferedImage a, BufferedImage b) {
        Rectangle area = new Rectangle(-1, -1);
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    area.add(new Rectangle(x, y, 1, 1));
                }
            }
        }
        return area;
    }

    @ParameterizedTest
    @CsvSource({
        "14, 1.2, 1.0",
        "14, 1.2, 1.25",
        "14, 1.2, 1.5",
        "14, 1.0, 1.0",
        "14, 2.0, 1.0",
        "11, 1.5, 1.0",
        "20, 1.2, 2.0"
    })
    @DisplayName("조합 중인 글자는 확정 뒤와 픽셀까지 같은 자리다 — 다른 것은 아래 점선 밑줄뿐이고 윗줄도 건드리지 않는다")
    void composingTextSitsWhereItWillBeCommitted(int size, double lineHeight, double scale) throws Exception {
        try (TerminalCanvas composing = TerminalCanvas.open(size, lineHeight, scale);
                TerminalCanvas committed = TerminalCanvas.open(size, lineHeight, scale)) {
            // given
            composing.write("gjpq_ 한글 █▄█", "wsl에서 ");
            committed.write("gjpq_ 한글 █▄█", "wsl에서 한");

            // when
            compose(composing, "한", 0);
            BufferedImage shown = composing.paint();

            // then
            Rectangle cell = composing.pixels(8, 1, 2, 1);
            Rectangle different = difference(shown, committed.paint());
            assertThat(different.isEmpty()).as("밑줄").isFalse();
            assertThat(cell.contains(different)).as("%s in %s", different, cell).isTrue();
            assertThat(different.height).isLessThanOrEqualTo((int) Math.ceil(scale) + 1);
            assertThat(different.y).isGreaterThan(cell.y + cell.height / 2);
        }
    }

    @Test
    @DisplayName("ㅎ → 하 → 한 → 한글 로 바뀌는 동안 글자마다 확정 뒤 자리 그대로다")
    void everyStepOfTheSyllableStaysOnTheBaseline() throws Exception {
        try (TerminalCanvas composing = TerminalCanvas.open(14, 1.2, 1.0);
                TerminalCanvas committed = TerminalCanvas.open(14, 1.2, 1.0)) {
            composing.write("$ ");
            for (String step : new String[] {"ㅎ", "하", "한", "한글"}) {
                // given
                committed.write("$ " + step);

                // when
                compose(composing, step, 0);

                // then
                assertThat(difference(composing.paint(), committed.paint()).height)
                        .as(step)
                        .isEqualTo(1);
            }
        }
    }

    @Test
    @DisplayName("조합을 취소하면 화면이 조합 전과 같다")
    void cancelledCompositionLeavesNothingBehind() throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            canvas.write("gjpq_", "$ ");
            BufferedImage before = canvas.paint();
            compose(canvas, "한", 0);
            assertThat(difference(before, canvas.paint()).isEmpty()).isFalse();

            // when
            compose(canvas, "", 0);

            // then
            assertThat(difference(before, canvas.paint()).isEmpty()).isTrue();
        }
    }

    @Test
    @DisplayName("줄 끝에서 조합해도 두 칸이 모두 보인다")
    void compositionAtTheRightEdgeStaysVisible() throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            canvas.write("", "a".repeat(TerminalCanvas.COLUMNS - 1));
            BufferedImage before = canvas.paint();

            // when
            compose(canvas, "한", 0);

            // then
            Rectangle lastTwo = canvas.pixels(TerminalCanvas.COLUMNS - 2, 1, 2, 1);
            Rectangle different = difference(before, canvas.paint());
            assertThat(different.isEmpty()).isFalse();
            assertThat(lastTwo.contains(different)).isTrue();
        }
    }

    @Test
    @DisplayName("스크롤해서 커서 줄이 화면 밖이면 조합 글자를 그리지 않는다")
    void compositionFollowsTheCursorRowWhenScrolled() throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            for (int i = 0; i < 60; i++) {
                canvas.widget.getTerminal().carriageReturn();
                canvas.widget.getTerminal().newLine();
            }
            TerminalCanvas.onEdt(() -> {
                canvas.widget.getTerminalPanel().getVerticalScrollModel().setValue(-30);
                return null;
            });
            BufferedImage before = canvas.paint();

            // when
            compose(canvas, "한", 0);

            // then
            assertThat(difference(before, canvas.paint()).isEmpty()).isTrue();
        }
    }

    @Test
    @DisplayName("Swing 이 다른 영역만 다시 그리라고 하면 조합 글자 자리를 칠하지 않는다(#321 의 클립 규칙)")
    void compositionStaysInsideTheSwingClip() throws Exception {
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            canvas.write("", "$ ");
            compose(canvas, "한", 0);
            BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);

            // when
            TerminalCanvas.onEdt(() -> {
                Graphics2D g = image.createGraphics();
                // 조합 글자 두 칸 중 왼쪽 칸까지만
                g.setClip(0, 0, TerminalCanvas.INSET_X + 3 * canvas.cell.width, 100);
                panel(canvas).paintComponent(g);
                g.dispose();
                return null;
            });

            // then
            Rectangle rightHalf = canvas.pixels(3, 1, 1, 1);
            for (int y = rightHalf.y; y < rightHalf.y + rightHalf.height; y++) {
                for (int x = rightHalf.x; x < rightHalf.x + rightHalf.width; x++) {
                    assertThat(image.getRGB(x, y) & 0xFFFFFF).as("%d,%d", x, y).isZero();
                }
            }
        }
    }

    @Test
    @DisplayName("그린 뒤에도 조합 중에는 키가 셸로 가지 않고, 확정하면 확정 글자만 간다")
    void keysStayOutOfTheShellWhileComposing() throws Exception {
        ScriptedTerminalStream stream = new ScriptedTerminalStream(1);
        StreamTtyConnector connector = StreamTtyConnector.attach(stream, "ime");
        try (TerminalCanvas canvas = TerminalCanvas.open(14, 1.2, 1.0)) {
            // given
            TerminalCanvas.onEdt(() -> {
                canvas.widget.setTtyConnector(connector);
                canvas.widget.start();
                return null;
            });
            stream.start();
            compose(canvas, "하", 0);
            canvas.paint();

            // when
            TerminalCanvas.onEdt(() -> {
                panel(canvas)
                        .processKeyEvent(
                                new KeyEvent(panel(canvas), KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, 'x'));
                return null;
            });
            compose(canvas, "하느", 1);

            // then
            await().atMost(Duration.ofSeconds(2)).untilAsserted(() -> {
                StringBuilder written = new StringBuilder();
                for (byte[] chunk : stream.written()) {
                    written.append(new String(chunk, StandardCharsets.UTF_8));
                }
                assertThat(written.toString()).isEqualTo("하");
            });
        } finally {
            connector.close();
        }
    }
}
