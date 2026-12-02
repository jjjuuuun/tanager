package tanager.ui.keys;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** 키 코드와 글자 사이의 변환(#329). */
public final class KeyChars {
    private static final int CTRL_ALT = InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK;
    // AWT 는 VK_ 이름이 없는 글자의 키 코드를 이 값 + 유니코드로 준다(KeyEvent.getExtendedKeyCodeForChar)
    private static final int EXTENDED = 0x01000000;
    private static final Map<Integer, Integer> ASCII = ascii();

    private KeyChars() {}

    /** 수식키 없이 누르면 나오는 글자(소문자, 유니코드). 글자 키가 아니면 비어 있다. 숫자패드는 글자 키로 치지 않는다. */
    public static Optional<Integer> base(int keyCode) {
        if ((keyCode & EXTENDED) != 0) {
            return Optional.of(Character.toLowerCase(keyCode - EXTENDED));
        }
        return Optional.ofNullable(ASCII.get(keyCode));
    }

    /**
     * Ctrl+Alt 로 글자를 친 누름인가. Windows 는 AltGr 을 Ctrl+Alt 와 같게 다루는 자판(독일어 Ctrl+Alt+Q = @)이 있어, 그 글자는 단축키보다
     * 먼저다. 그 키의 원래 글자가 그대로 오면 글자가 아니라 단축키다.
     */
    public static boolean typesWithCtrlAlt(KeyEvent event) {
        char c = event.getKeyChar();
        if ((event.getModifiersEx() & CTRL_ALT) != CTRL_ALT
                || c == KeyEvent.CHAR_UNDEFINED
                || c == ' '
                || Character.isISOControl(c)) {
            return false;
        }
        Optional<Integer> base = base(event.getKeyCode());
        return base.isPresent() && base.get() != Character.toLowerCase(c);
    }

    private static Map<Integer, Integer> ascii() {
        Map<Integer, Integer> table = new HashMap<>();
        for (char c = ' '; c < 0x7f; c++) {
            table.putIfAbsent(KeyEvent.getExtendedKeyCodeForChar(c), (int) Character.toLowerCase(c));
        }
        // 키 코드를 모르는 글자(% · ?)는 VK_UNDEFINED 로 온다
        table.remove(KeyEvent.VK_UNDEFINED);
        return Map.copyOf(table);
    }
}
