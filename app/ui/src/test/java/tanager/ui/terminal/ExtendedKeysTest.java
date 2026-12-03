package tanager.ui.terminal;

import static java.awt.event.InputEvent.ALT_DOWN_MASK;
import static java.awt.event.InputEvent.ALT_GRAPH_DOWN_MASK;
import static java.awt.event.InputEvent.CTRL_DOWN_MASK;
import static java.awt.event.InputEvent.SHIFT_DOWN_MASK;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.stream.Stream;
import javax.swing.JPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** kitty 키보드 프로토콜 disambiguate(1) 의 키 → 바이트(#329). 비어 있으면 예전(legacy) 바이트를 쓴다. */
class ExtendedKeysTest {
    private static final char NONE = KeyEvent.CHAR_UNDEFINED;
    private static final int ALT_SHIFT = ALT_DOWN_MASK | SHIFT_DOWN_MASK;
    private static final int CTRL_SHIFT = CTRL_DOWN_MASK | SHIFT_DOWN_MASK;
    private static final int CTRL_ALT = CTRL_DOWN_MASK | ALT_DOWN_MASK;
    private static final KeyProtocol KITTY = KeyProtocol.OFF.push(1);
    private static final KeyProtocol WIN32 = KeyProtocol.OFF.win32Input(true);

    private static KeyEvent press(int keyCode, int modifiers, char c, int location) {
        return new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, modifiers, keyCode, c, location);
    }

    private static Optional<String> encode(KeyProtocol protocol, int keyCode, int modifiers, char c) {
        return encode(protocol, press(keyCode, modifiers, c, KeyEvent.KEY_LOCATION_STANDARD));
    }

    private static Optional<String> encode(KeyProtocol protocol, KeyEvent event) {
        return ExtendedKeys.encode(protocol, event).map(b -> new String(b, StandardCharsets.US_ASCII));
    }

    static Stream<Arguments> kitty() {
        return Stream.of(
                Arguments.of("Shift+Enter", KeyEvent.VK_ENTER, SHIFT_DOWN_MASK, '\n', "[13;2u"),
                Arguments.of("Ctrl+Enter", KeyEvent.VK_ENTER, CTRL_DOWN_MASK, '\n', "[13;5u"),
                Arguments.of("Alt+Enter", KeyEvent.VK_ENTER, ALT_DOWN_MASK, '\n', "[13;3u"),
                Arguments.of("Shift+Tab", KeyEvent.VK_TAB, SHIFT_DOWN_MASK, '\t', "[9;2u"),
                Arguments.of("Ctrl+Backspace", KeyEvent.VK_BACK_SPACE, CTRL_DOWN_MASK, '\u007f', "[127;5u"),
                Arguments.of("Esc", KeyEvent.VK_ESCAPE, 0, '\u001b', "[27u"),
                Arguments.of("Ctrl+C", KeyEvent.VK_C, CTRL_DOWN_MASK, '\u0003', "[99;5u"),
                Arguments.of("Alt+P", KeyEvent.VK_P, ALT_DOWN_MASK, 'p', "[112;3u"),
                Arguments.of("Alt+Shift+M", KeyEvent.VK_M, ALT_SHIFT, 'M', "[109;4u"),
                Arguments.of("Ctrl+-", KeyEvent.VK_MINUS, CTRL_DOWN_MASK, NONE, "[45;5u"),
                Arguments.of("Ctrl+Shift+-", KeyEvent.VK_MINUS, CTRL_SHIFT, '\u001f', "[45;6u"),
                Arguments.of("Ctrl+[", KeyEvent.VK_OPEN_BRACKET, CTRL_DOWN_MASK, '\u001b', "[91;5u"),
                Arguments.of("Ctrl+'", KeyEvent.VK_QUOTE, CTRL_DOWN_MASK, NONE, "[39;5u"),
                Arguments.of("Ctrl+Space", KeyEvent.VK_SPACE, CTRL_DOWN_MASK, ' ', "[32;5u"),
                Arguments.of("Ctrl+Alt+G", KeyEvent.VK_G, CTRL_ALT, 'g', "[103;7u"),
                Arguments.of("↑", KeyEvent.VK_UP, 0, NONE, "[A"),
                Arguments.of("Alt+←", KeyEvent.VK_LEFT, ALT_DOWN_MASK, NONE, "[1;3D"),
                Arguments.of("Ctrl+End", KeyEvent.VK_END, CTRL_DOWN_MASK, NONE, "[1;5F"),
                Arguments.of("PgUp", KeyEvent.VK_PAGE_UP, 0, NONE, "[5~"),
                Arguments.of("Ctrl+Delete", KeyEvent.VK_DELETE, CTRL_DOWN_MASK, '\u007f', "[3;5~"),
                Arguments.of("F1", KeyEvent.VK_F1, 0, NONE, "[P"),
                Arguments.of("Shift+F3", KeyEvent.VK_F3, SHIFT_DOWN_MASK, NONE, "[13;2~"),
                Arguments.of("F12", KeyEvent.VK_F12, 0, NONE, "[24~"),
                Arguments.of("F13", KeyEvent.VK_F13, 0, NONE, "[57376u"),
                Arguments.of("Ctrl+숫자패드 5", KeyEvent.VK_NUMPAD5, CTRL_DOWN_MASK, NONE, "[57404;5u"));
    }

    @ParameterizedTest(name = "{0} → ESC{4}")
    @MethodSource("kitty")
    @DisplayName("kitty disambiguate: 글자를 만들지 않는 키는 CSI 로 수식키까지 보낸다")
    void kittyKeys(String name, int keyCode, int modifiers, char c, String expected) {
        assertThat(encode(KITTY, keyCode, modifiers, c)).contains("\u001b" + expected);
    }

    static Stream<Arguments> text() {
        return Stream.of(
                Arguments.of("a", KeyEvent.VK_A, 0, 'a'),
                Arguments.of("Shift+A", KeyEvent.VK_A, SHIFT_DOWN_MASK, 'A'),
                Arguments.of("Space", KeyEvent.VK_SPACE, 0, ' '),
                Arguments.of("Shift+Space", KeyEvent.VK_SPACE, SHIFT_DOWN_MASK, ' '),
                // 앱이 죽어도 reset 을 칠 수 있게 프로토콜이 남겨 둔 예외
                Arguments.of("Enter", KeyEvent.VK_ENTER, 0, '\n'),
                Arguments.of("Tab", KeyEvent.VK_TAB, 0, '\t'),
                Arguments.of("Backspace", KeyEvent.VK_BACK_SPACE, 0, '\b'),
                Arguments.of("AltGr+Q(독일어 @)", KeyEvent.VK_Q, CTRL_ALT | ALT_GRAPH_DOWN_MASK, '@'),
                Arguments.of("왼쪽 Ctrl+Alt+Q(독일어 @)", KeyEvent.VK_Q, CTRL_ALT, '@'),
                Arguments.of("Shift 만 누름", KeyEvent.VK_SHIFT, SHIFT_DOWN_MASK, NONE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("text")
    @DisplayName("글자를 만드는 키와 수식키 없는 Enter · Tab · Backspace 는 그대로다")
    void textKeysStay(String name, int keyCode, int modifiers, char c) {
        assertThat(encode(KITTY, keyCode, modifiers, c)).isEmpty();
    }

    @Test
    @DisplayName("숫자패드의 글자 없는 키는 따로 구분한다: Enter 57414 · Home 57423 · ← 57417")
    void numpad() {
        assertThat(encode(KITTY, press(KeyEvent.VK_ENTER, 0, '\n', KeyEvent.KEY_LOCATION_NUMPAD)))
                .contains("\u001b[57414u");
        assertThat(encode(KITTY, press(KeyEvent.VK_HOME, 0, NONE, KeyEvent.KEY_LOCATION_NUMPAD)))
                .contains("\u001b[57423u");
        assertThat(encode(KITTY, press(KeyEvent.VK_KP_LEFT, SHIFT_DOWN_MASK, NONE, KeyEvent.KEY_LOCATION_NUMPAD)))
                .contains("\u001b[57417;2u");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kitty")
    @DisplayName("켜지 않은 앱에는 Alt+화살표 말고는 손대지 않는다")
    void offIsLegacy(String name, int keyCode, int modifiers, char c, String expected) {
        Optional<String> expectedBytes = name.equals("Alt+←") ? Optional.of("\u001b[1;3D") : Optional.empty();

        assertThat(encode(KeyProtocol.OFF, keyCode, modifiers, c)).isEqualTo(expectedBytes);
    }

    @Test
    @DisplayName("켜지 않은 앱의 Alt+↑/↓ 는 xterm · Windows Terminal 과 같다(JediTerm 은 ESC ESC [ A 를 보낸다)")
    void altArrows() {
        assertThat(encode(KeyProtocol.OFF, KeyEvent.VK_UP, ALT_DOWN_MASK, NONE)).contains("\u001b[1;3A");
        assertThat(encode(KeyProtocol.OFF, KeyEvent.VK_DOWN, ALT_DOWN_MASK, NONE))
                .contains("\u001b[1;3B");
    }

    @Test
    @DisplayName("win32-input-mode: Shift+Enter 만 키 이벤트(누름 · 뗌)로 보낸다. kitty 가 켜져 있으면 kitty 가 먼저다")
    void win32ShiftEnter() {
        assertThat(encode(WIN32, KeyEvent.VK_ENTER, SHIFT_DOWN_MASK, '\n'))
                .contains("\u001b[13;28;13;1;16;1_\u001b[13;28;13;0;16;1_");
        assertThat(encode(WIN32, KeyEvent.VK_ENTER, 0, '\n')).isEmpty();
        assertThat(encode(WIN32, KeyEvent.VK_ENTER, CTRL_DOWN_MASK, '\n')).isEmpty();
        assertThat(encode(WIN32.push(1), KeyEvent.VK_ENTER, SHIFT_DOWN_MASK, '\n'))
                .contains("\u001b[13;2u");
    }
}
