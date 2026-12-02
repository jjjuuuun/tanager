package tanager.ui.terminal;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import tanager.ui.keys.KeyChars;

/**
 * 안쪽 프로그램이 켠 방식({@link KeyProtocol})에 맞춘 키 → 바이트(#329). 순수 함수다. 비어 있으면 JediTerm 의 예전 방식 바이트를 쓴다.
 *
 * <p>kitty 키보드 프로토콜의 disambiguate(1) 규칙: 글자를 만드는 키와 수식키 없는 Enter · Tab · Backspace 는 그대로, 나머지는 CSI 로 수식키까지
 * 보낸다. 글자 키의 번호는 수식키 없이 나오는 글자다.
 */
final class ExtendedKeys {
    private static final int SHIFT = InputEvent.SHIFT_DOWN_MASK;
    private static final int ALT = InputEvent.ALT_DOWN_MASK;
    private static final int CTRL = InputEvent.CTRL_DOWN_MASK;
    private static final int META = InputEvent.META_DOWN_MASK;
    private static final int ALT_GRAPH = InputEvent.ALT_GRAPH_DOWN_MASK;
    private static final int KEYBOARD = SHIFT | ALT | CTRL | META | ALT_GRAPH;

    // CSI Vk ; Sc ; Uc ; Kd ; Cs ; Rc _ (Windows Terminal 의 win32-input-mode): Enter 의 누름 · 뗌, Cs 16 = Shift
    private static final String WIN32_SHIFT_ENTER = "\u001b[13;28;13;1;16;1_\u001b[13;28;13;0;16;1_";

    private ExtendedKeys() {}

    /** 누름({@link KeyEvent#KEY_PRESSED}) 하나의 바이트. */
    static Optional<byte[]> encode(KeyProtocol protocol, KeyEvent press) {
        return text(protocol, press).map(s -> s.getBytes(StandardCharsets.US_ASCII));
    }

    private static Optional<String> text(KeyProtocol protocol, KeyEvent press) {
        int modifiers = press.getModifiersEx() & KEYBOARD;
        if ((modifiers & ALT_GRAPH) != 0) {
            return Optional.empty();
        }
        if (protocol.disambiguate()) {
            return kitty(press, modifiers);
        }
        // ConPTY 는 Enter 의 Shift 를 VT 로는 받지 못한다. Ctrl+Enter 는 WSL 쪽에 LF 로 바뀌어 가므로 예전 방식 그대로 둔다
        if (protocol.win32Input() && press.getKeyCode() == KeyEvent.VK_ENTER && modifiers == SHIFT) {
            return Optional.of(WIN32_SHIFT_ENTER);
        }
        // JediTerm 은 Alt+↑ 를 ESC ESC [ A 로 보낸다(xterm · Windows Terminal 은 CSI 1;3 A)
        return (modifiers & ALT) == 0
                ? Optional.empty()
                : arrow(press.getKeyCode()).map(last -> csi(1, modifiers, last));
    }

    private static Optional<String> kitty(KeyEvent press, int modifiers) {
        int keyCode = press.getKeyCode();
        boolean numpad = press.getKeyLocation() == KeyEvent.KEY_LOCATION_NUMPAD;
        Optional<Integer> keypad = keypad(keyCode, numpad);
        if (keypad.isPresent()) {
            return Optional.of(csi(keypad.get(), modifiers, 'u'));
        }
        return switch (keyCode) {
            case KeyEvent.VK_ESCAPE -> Optional.of(csi(27, modifiers, 'u'));
            case KeyEvent.VK_ENTER -> unlessPlain(13, modifiers);
            case KeyEvent.VK_TAB -> unlessPlain(9, modifiers);
            case KeyEvent.VK_BACK_SPACE -> unlessPlain(127, modifiers);
            case KeyEvent.VK_HOME -> Optional.of(csi(1, modifiers, 'H'));
            case KeyEvent.VK_END -> Optional.of(csi(1, modifiers, 'F'));
            case KeyEvent.VK_INSERT -> Optional.of(csi(2, modifiers, '~'));
            case KeyEvent.VK_DELETE -> Optional.of(csi(3, modifiers, '~'));
            case KeyEvent.VK_PAGE_UP -> Optional.of(csi(5, modifiers, '~'));
            case KeyEvent.VK_PAGE_DOWN -> Optional.of(csi(6, modifiers, '~'));
            case KeyEvent.VK_F1 -> Optional.of(csi(1, modifiers, 'P'));
            case KeyEvent.VK_F2 -> Optional.of(csi(1, modifiers, 'Q'));
            // R 은 커서 위치 답과 겹쳐 프로토콜이 뺐다
            case KeyEvent.VK_F3 -> Optional.of(csi(13, modifiers, '~'));
            case KeyEvent.VK_F4 -> Optional.of(csi(1, modifiers, 'S'));
            case KeyEvent.VK_F5 -> Optional.of(csi(15, modifiers, '~'));
            case KeyEvent.VK_F6, KeyEvent.VK_F7, KeyEvent.VK_F8, KeyEvent.VK_F9, KeyEvent.VK_F10 ->
                Optional.of(csi(17 + keyCode - KeyEvent.VK_F6, modifiers, '~'));
            case KeyEvent.VK_F11, KeyEvent.VK_F12 -> Optional.of(csi(23 + keyCode - KeyEvent.VK_F11, modifiers, '~'));
            default ->
                arrow(keyCode)
                        .map(last -> csi(1, modifiers, last))
                        .or(() -> highFunctionKey(keyCode).map(code -> csi(code, modifiers, 'u')))
                        .or(() -> character(press, modifiers));
        };
    }

    // 글자 키: Ctrl · Alt 와 함께일 때만. 그 밖에는 글자(KEY_TYPED)로 간다
    private static Optional<String> character(KeyEvent press, int modifiers) {
        if ((modifiers & (CTRL | ALT)) == 0 || KeyChars.typesWithCtrlAlt(press)) {
            return Optional.empty();
        }
        return keypadText(press.getKeyCode())
                .or(() -> KeyChars.base(press.getKeyCode()))
                .map(code -> csi(code, modifiers, 'u'));
    }

    private static Optional<Integer> keypadText(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.VK_DECIMAL -> Optional.of(57409);
            case KeyEvent.VK_DIVIDE -> Optional.of(57410);
            case KeyEvent.VK_MULTIPLY -> Optional.of(57411);
            case KeyEvent.VK_SUBTRACT -> Optional.of(57412);
            case KeyEvent.VK_ADD -> Optional.of(57413);
            default ->
                keyCode >= KeyEvent.VK_NUMPAD0 && keyCode <= KeyEvent.VK_NUMPAD9
                        ? Optional.of(57399 + keyCode - KeyEvent.VK_NUMPAD0)
                        : Optional.empty();
        };
    }

    private static Optional<String> unlessPlain(int code, int modifiers) {
        return modifiers == 0 ? Optional.empty() : Optional.of(csi(code, modifiers, 'u'));
    }

    private static Optional<Character> arrow(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.VK_UP -> Optional.of('A');
            case KeyEvent.VK_DOWN -> Optional.of('B');
            case KeyEvent.VK_RIGHT -> Optional.of('C');
            case KeyEvent.VK_LEFT -> Optional.of('D');
            default -> Optional.empty();
        };
    }

    private static Optional<Integer> highFunctionKey(int keyCode) {
        return keyCode >= KeyEvent.VK_F13 && keyCode <= KeyEvent.VK_F24
                ? Optional.of(57376 + keyCode - KeyEvent.VK_F13)
                : Optional.empty();
    }

    // 글자를 만들지 않는 숫자패드 키의 kitty 번호. 글자를 만드는 키(숫자 · 연산자)는 character 가 본다
    private static Optional<Integer> keypad(int keyCode, boolean numpad) {
        Optional<Integer> named = switch (keyCode) {
            case KeyEvent.VK_KP_LEFT -> Optional.of(57417);
            case KeyEvent.VK_KP_RIGHT -> Optional.of(57418);
            case KeyEvent.VK_KP_UP -> Optional.of(57419);
            case KeyEvent.VK_KP_DOWN -> Optional.of(57420);
            default -> Optional.empty();
        };
        if (named.isPresent() || !numpad) {
            return named;
        }
        return switch (keyCode) {
            case KeyEvent.VK_ENTER -> Optional.of(57414);
            case KeyEvent.VK_LEFT -> Optional.of(57417);
            case KeyEvent.VK_RIGHT -> Optional.of(57418);
            case KeyEvent.VK_UP -> Optional.of(57419);
            case KeyEvent.VK_DOWN -> Optional.of(57420);
            case KeyEvent.VK_PAGE_UP -> Optional.of(57421);
            case KeyEvent.VK_PAGE_DOWN -> Optional.of(57422);
            case KeyEvent.VK_HOME -> Optional.of(57423);
            case KeyEvent.VK_END -> Optional.of(57424);
            case KeyEvent.VK_INSERT -> Optional.of(57425);
            case KeyEvent.VK_DELETE -> Optional.of(57426);
            case KeyEvent.VK_CLEAR, KeyEvent.VK_BEGIN -> Optional.of(57427);
            default -> Optional.empty();
        };
    }

    // CSI code ; modifiers last. 수식키가 없으면 매개변수를 줄인다(code 1 은 기본값이라 뺀다)
    private static String csi(int code, int modifiers, char last) {
        if (modifiers == 0) {
            return "\u001b[" + (code == 1 ? "" : code) + last;
        }
        return "\u001b[" + code + ";" + parameter(modifiers) + last;
    }

    private static int parameter(int modifiers) {
        int bits = 0;
        bits |= (modifiers & SHIFT) != 0 ? 1 : 0;
        bits |= (modifiers & ALT) != 0 ? 2 : 0;
        bits |= (modifiers & CTRL) != 0 ? 4 : 0;
        // AWT 의 Meta 는 Windows 키 · Command 다 — kitty 의 super
        bits |= (modifiers & META) != 0 ? 8 : 0;
        return 1 + bits;
    }
}
