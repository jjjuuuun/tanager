package tanager.ui;

import static java.awt.event.InputEvent.ALT_DOWN_MASK;
import static java.awt.event.InputEvent.CTRL_DOWN_MASK;
import static java.awt.event.InputEvent.SHIFT_DOWN_MASK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.ui.TerminalPanel;
import java.awt.event.KeyEvent;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tanager.application.port.out.ScriptedTerminalStream;
import tanager.ui.chrome.MenuKeys;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.KeyInput;
import tanager.ui.keys.KeyRoute;
import tanager.ui.keys.Keymap;
import tanager.ui.terminal.StreamTtyConnector;
import tanager.ui.terminal.TanagerTermWidget;
import tanager.ui.terminal.TerminalSettings;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftDarkLaf;

/**
 * #329 대조표: Claude Code 단축키를 메인 창의 판정(메뉴 → 기본 키 표) → JediTerm 순서로 넣고 셸에 쓰인 바이트를 본다. 예전 방식 열은
 * OpenConsole 1.24(Windows Terminal 과 같은 입력 코드)가 같은 키에 내는 바이트와 맞춘 기준표다. 다른 두 줄은 이름에 적었다.
 */
class ClaudeCodeKeysTest {
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final char NONE = KeyEvent.CHAR_UNDEFINED;
    private static final List<Character> MNEMONICS = List.of('F', 'E', 'V', 'T', 'S', 'H');

    private final ManualTime time = new ManualTime();
    private final ScriptedTerminalStream stream = new ScriptedTerminalStream(1);
    private final ShortcutKeys keys = new ShortcutKeys(Keymap.defaults(), time, time, shown -> {});
    private final List<KeyAction> ran = new ArrayList<>();
    private final List<MenuKeys.Menu> menus = new ArrayList<>();
    private MenuKeys menuKeys = MenuKeys.idle();
    private StreamTtyConnector connector;
    private TanagerTermWidget widget;
    private LookAndFeel previous;
    private int marks;

    @BeforeEach
    void setUp() throws Exception {
        connector = StreamTtyConnector.attach(stream, "keys");
        SwingUtilities.invokeAndWait(() -> {
            previous = UIManager.getLookAndFeel();
            lookAndFeel(new SoftDarkLaf());
            widget = new TanagerTermWidget(new TerminalSettings(TerminalFontSet.fallback(), JediTermColors.current()));
            widget.setSize(800, 400);
            widget.getTerminalPanel().setSize(780, 400);
            widget.setTtyConnector(connector);
            widget.start();
        });
        stream.start();
        // 출력이 화면에 보여야 JediTerm 의 키 처리기가 붙은 것이다(그 전의 키는 버려진다)
        shellPrints("");
    }

    @AfterEach
    void tearDown() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            widget.close();
            lookAndFeel(previous);
        });
        connector.close();
    }

    private static void lookAndFeel(LookAndFeel next) {
        try {
            UIManager.setLookAndFeel(next);
        } catch (UnsupportedLookAndFeelException e) {
            throw new IllegalStateException(e);
        }
    }

    // 뒤에 붙인 표지가 화면에 보이면 JediTerm 이 그 앞 출력을 다 읽은 것이다
    private void shellPrints(String output) {
        String marker = "<" + marks++ + ">";
        stream.emit(output + marker);
        TerminalTextBuffer buffer = widget.getTerminalTextBuffer();
        await().atMost(WAIT).until(() -> buffer.getScreenLines().contains(marker));
    }

    private void press(int keyCode, int modifiers, char c) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            boolean alt = (modifiers & ALT_DOWN_MASK) != 0;
            if (alt) {
                key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ALT, ALT_DOWN_MASK, NONE);
            }
            key(KeyEvent.KEY_PRESSED, keyCode, modifiers, c);
            if (c != NONE) {
                key(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, modifiers, c);
            }
            key(KeyEvent.KEY_RELEASED, keyCode, modifiers, c);
            if (alt) {
                key(KeyEvent.KEY_RELEASED, KeyEvent.VK_ALT, 0, NONE);
            }
        });
    }

    // 메인 창의 KeyEventDispatcher 와 같은 순서: 메뉴 막대 → 키 표 → 터미널
    private void key(int id, int keyCode, int modifiers, char c) {
        TerminalPanel panel = widget.getTerminalPanel();
        KeyEvent event = new KeyEvent(panel, id, 0, modifiers, keyCode, c);
        MenuKeys.Step step = menuKeys.on(KeyInput.of(event).orElseThrow(), MNEMONICS);
        menuKeys = step.next();
        step.menu().ifPresent(menus::add);
        if (step.consume()) {
            return;
        }
        switch (keys.route(event)) {
            case KeyRoute.Pass pass -> panel.processKeyEvent(event);
            case KeyRoute.Swallow swallow -> {}
            case KeyRoute.Run(KeyAction action) -> ran.add(action);
        }
    }

    // 표지 글자까지 쓰이면 그 앞이 전부다(쓰기는 JediTerm 실행기에서 차례로 일어난다)
    private String shellReceived() throws Exception {
        press(KeyEvent.VK_Q, 0, 'q');
        await().atMost(WAIT).until(() -> written().endsWith("q"));
        String all = written();
        return all.substring(0, all.length() - 1);
    }

    private String written() {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        stream.written().forEach(all::writeBytes);
        return all.toString(StandardCharsets.UTF_8);
    }

    // 이름 · 키 · 수식키 · 글자 · 예전 방식 바이트 · Claude Code 가 kitty 프로토콜을 켠 뒤 바이트
    static Stream<Arguments> table() {
        int ctrl = CTRL_DOWN_MASK;
        int alt = ALT_DOWN_MASK;
        int shift = SHIFT_DOWN_MASK;
        int ctrlShift = ctrl | shift;
        return Stream.of(
                Arguments.of("Enter", KeyEvent.VK_ENTER, 0, '\n', "\r", "\r"),
                Arguments.of("Shift+Enter", KeyEvent.VK_ENTER, shift, '\n', "\r", "\u001b[13;2u"),
                Arguments.of("Ctrl+Enter(WT 는 LF)", KeyEvent.VK_ENTER, ctrl, '\n', "\r", "\u001b[13;5u"),
                Arguments.of("Alt+Enter", KeyEvent.VK_ENTER, alt, '\n', "\u001b\r", "\u001b[13;3u"),
                Arguments.of("Ctrl+J", KeyEvent.VK_J, ctrl, '\n', "\n", "\u001b[106;5u"),
                Arguments.of("Shift+Tab", KeyEvent.VK_TAB, shift, '\t', "\u001b[Z", "\u001b[9;2u"),
                Arguments.of("Alt+P", KeyEvent.VK_P, alt, 'p', "\u001bp", "\u001b[112;3u"),
                Arguments.of("Alt+O", KeyEvent.VK_O, alt, 'o', "\u001bo", "\u001b[111;3u"),
                Arguments.of("Alt+M", KeyEvent.VK_M, alt, 'm', "\u001bm", "\u001b[109;3u"),
                Arguments.of("Alt+F(메뉴 글자)", KeyEvent.VK_F, alt, 'f', "\u001bf", "\u001b[102;3u"),
                Arguments.of("Alt+E(메뉴 글자)", KeyEvent.VK_E, alt, 'e', "\u001be", "\u001b[101;3u"),
                Arguments.of("Alt+V(메뉴 글자)", KeyEvent.VK_V, alt, 'v', "\u001bv", "\u001b[118;3u"),
                Arguments.of("Alt+T(메뉴 글자)", KeyEvent.VK_T, alt, 't', "\u001bt", "\u001b[116;3u"),
                Arguments.of("Alt+S(메뉴 글자)", KeyEvent.VK_S, alt, 's', "\u001bs", "\u001b[115;3u"),
                Arguments.of("Alt+H(메뉴 글자)", KeyEvent.VK_H, alt, 'h', "\u001bh", "\u001b[104;3u"),
                Arguments.of("Alt+B", KeyEvent.VK_B, alt, 'b', "\u001bb", "\u001b[98;3u"),
                Arguments.of("Alt+D", KeyEvent.VK_D, alt, 'd', "\u001bd", "\u001b[100;3u"),
                Arguments.of("Alt+Y", KeyEvent.VK_Y, alt, 'y', "\u001by", "\u001b[121;3u"),
                Arguments.of("Ctrl+V", KeyEvent.VK_V, ctrl, '\u0016', "\u0016", "\u001b[118;5u"),
                Arguments.of("Ctrl+Shift+-", KeyEvent.VK_MINUS, ctrlShift, '\u001f', "\u001f", "\u001b[45;6u"),
                Arguments.of("Ctrl+-(WT 는 -)", KeyEvent.VK_MINUS, ctrl, NONE, "", "\u001b[45;5u"),
                Arguments.of("Backspace", KeyEvent.VK_BACK_SPACE, 0, '\b', "\u007f", "\u007f"),
                Arguments.of("Ctrl+Backspace", KeyEvent.VK_BACK_SPACE, ctrl, '\u007f', "\b", "\u001b[127;5u"),
                Arguments.of("Ctrl+C", KeyEvent.VK_C, ctrl, '\u0003', "\u0003", "\u001b[99;5u"),
                Arguments.of("Ctrl+D", KeyEvent.VK_D, ctrl, '\u0004', "\u0004", "\u001b[100;5u"),
                Arguments.of("Ctrl+R", KeyEvent.VK_R, ctrl, '\u0012', "\u0012", "\u001b[114;5u"),
                Arguments.of("Ctrl+O", KeyEvent.VK_O, ctrl, '\u000f', "\u000f", "\u001b[111;5u"),
                Arguments.of("Ctrl+T", KeyEvent.VK_T, ctrl, '\u0014', "\u0014", "\u001b[116;5u"),
                Arguments.of("Ctrl+B", KeyEvent.VK_B, ctrl, '\u0002', "\u0002", "\u001b[98;5u"),
                Arguments.of("Ctrl+G", KeyEvent.VK_G, ctrl, '\u0007', "\u0007", "\u001b[103;5u"),
                Arguments.of("Ctrl+X", KeyEvent.VK_X, ctrl, '\u0018', "\u0018", "\u001b[120;5u"),
                Arguments.of("Ctrl+[", KeyEvent.VK_OPEN_BRACKET, ctrl, '\u001b', "\u001b", "\u001b[91;5u"),
                Arguments.of("Ctrl+Space", KeyEvent.VK_SPACE, ctrl, ' ', "\u0000", "\u001b[32;5u"),
                Arguments.of("Esc", KeyEvent.VK_ESCAPE, 0, '\u001b', "\u001b", "\u001b[27u"),
                Arguments.of("Tab", KeyEvent.VK_TAB, 0, '\t', "\t", "\t"),
                Arguments.of("↑", KeyEvent.VK_UP, 0, NONE, "\u001b[A", "\u001b[A"),
                Arguments.of("Alt+←", KeyEvent.VK_LEFT, alt, NONE, "\u001b[1;3D", "\u001b[1;3D"),
                Arguments.of("Alt+→", KeyEvent.VK_RIGHT, alt, NONE, "\u001b[1;3C", "\u001b[1;3C"),
                Arguments.of("Alt+↑", KeyEvent.VK_UP, alt, NONE, "\u001b[1;3A", "\u001b[1;3A"),
                Arguments.of("Alt+↓", KeyEvent.VK_DOWN, alt, NONE, "\u001b[1;3B", "\u001b[1;3B"),
                Arguments.of("Ctrl+Shift+←", KeyEvent.VK_LEFT, ctrlShift, NONE, "\u001b[1;6D", "\u001b[1;6D"),
                Arguments.of("Ctrl+Shift+→", KeyEvent.VK_RIGHT, ctrlShift, NONE, "\u001b[1;6C", "\u001b[1;6C"),
                Arguments.of("/", KeyEvent.VK_SLASH, 0, '/', "/", "/"),
                Arguments.of("?", KeyEvent.VK_SLASH, shift, '?', "?", "?"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("table")
    @DisplayName("아무 모드도 켜지 않은 프로그램에는 예전 방식 바이트가 간다 — 메뉴도 Tanager 동작도 부르지 않는다")
    void legacy(String name, int keyCode, int modifiers, char c, String legacy, String kitty) throws Exception {
        // when
        press(keyCode, modifiers, c);

        // then
        assertThat(shellReceived()).isEqualTo(legacy);
        assertThat(ran).isEmpty();
        assertThat(menus).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("table")
    @DisplayName("Claude Code 가 켠 뒤(CSI > 5 u · CSI > 4 ; 2 m)에는 수식키가 구분돼 간다")
    void kitty(String name, int keyCode, int modifiers, char c, String legacy, String kitty) throws Exception {
        // given
        shellPrints("\u001b[>5u\u001b[>4;2m");

        // when
        press(keyCode, modifiers, c);

        // then
        assertThat(shellReceived()).isEqualTo(kitty);
        assertThat(ran).isEmpty();
        assertThat(menus).isEmpty();
    }

    @Test
    @DisplayName("Claude Code 가 시작할 때 묻는 순서(DA1 · ? u · DA1)대로 답한다")
    void answersInOrder() throws Exception {
        // when
        shellPrints("\u001b[c\u001b[?u\u001b[c");

        // then
        assertThat(shellReceived()).isEqualTo("\u001b[?6c\u001b[?0u\u001b[?6c");
    }

    @Test
    @DisplayName("끄지 않고 죽은 앱 뒤의 프롬프트(OSC 7)에서는 다시 예전 방식이다 — Ctrl+C 가 0x03 으로 간다")
    void promptResets() throws Exception {
        // given
        shellPrints("\u001b[>5u");
        shellPrints("\u001b]7;file://host/home/user\u001b\\$ ");

        // when
        press(KeyEvent.VK_C, CTRL_DOWN_MASK, '\u0003');

        // then
        assertThat(shellReceived()).isEqualTo("\u0003");
    }

    @Test
    @DisplayName("터미널 단축키(복사 Ctrl+Shift+C)는 kitty 가 켜져 있어도 터미널이 쓴다")
    void terminalActionsWin() throws Exception {
        // given
        shellPrints("\u001b[>1u");

        // when
        press(KeyEvent.VK_C, CTRL_DOWN_MASK | SHIFT_DOWN_MASK, '\u0003');

        // then
        assertThat(shellReceived()).isEmpty();
    }

    @Test
    @DisplayName("ConPTY 가 win32-input-mode 를 켰으면 Shift+Enter 는 키 이벤트로 간다(PSReadLine 줄 추가)")
    void win32ShiftEnter() throws Exception {
        // given
        shellPrints("\u001b[?9001h");

        // when
        press(KeyEvent.VK_ENTER, SHIFT_DOWN_MASK, '\n');

        // then
        assertThat(shellReceived()).isEqualTo("\u001b[13;28;13;1;16;1_\u001b[13;28;13;0;16;1_");
    }
}
