package tanager.ui.keys;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Set;

/** 재정의에 쓸 수 없는 키 · 경고할 키(SDD §8.2 "셸 · 에디터가 쓰는 키", #183). 레이아웃 키는 터미널보다 먼저 가로채므로 셸이 그 키를 잃는다. */
final class ReservedKeys {
    private static final int CTRL = InputEvent.CTRL_DOWN_MASK;
    private static final int SHIFT = InputEvent.SHIFT_DOWN_MASK;
    private static final int CTRL_SHIFT = CTRL | SHIFT;
    // 셸 · 에디터가 쓰는 Ctrl+글자: 끊기 · 끝 · 멈춤 · 이력 검색 · 화면 지우기 · 줄 처음 · 줄 끝 · 단어 · 줄 지우기
    private static final Set<Integer> SHELL_CTRL_LETTERS = Set.of(
            KeyEvent.VK_C,
            KeyEvent.VK_D,
            KeyEvent.VK_Z,
            KeyEvent.VK_R,
            KeyEvent.VK_L,
            KeyEvent.VK_A,
            KeyEvent.VK_E,
            KeyEvent.VK_W,
            KeyEvent.VK_U,
            KeyEvent.VK_K);
    // 터미널(JediTerm)의 복사 · 붙여넣기 · 스크롤 키(TerminalSettings). 가로채면 그 기능을 잃는다
    private static final Set<Key> TERMINAL_KEYS = Set.of(
            new Key(KeyEvent.VK_C, CTRL_SHIFT),
            new Key(KeyEvent.VK_V, CTRL_SHIFT),
            new Key(KeyEvent.VK_INSERT, CTRL),
            new Key(KeyEvent.VK_PAGE_UP, CTRL_SHIFT),
            new Key(KeyEvent.VK_PAGE_DOWN, CTRL_SHIFT),
            new Key(KeyEvent.VK_UP, CTRL_SHIFT),
            new Key(KeyEvent.VK_DOWN, CTRL_SHIFT));

    // 아래는 경고만 하는 키(#329): Claude Code(code.claude.com/docs/en/interactive-mode · keybindings, 2026-12-02) · readline ·
    // PSReadLine
    private static final int ALT = InputEvent.ALT_DOWN_MASK;
    private static final Set<Integer> EDITING = Set.of(
            KeyEvent.VK_LEFT,
            KeyEvent.VK_RIGHT,
            KeyEvent.VK_UP,
            KeyEvent.VK_DOWN,
            KeyEvent.VK_HOME,
            KeyEvent.VK_END,
            KeyEvent.VK_ENTER,
            KeyEvent.VK_BACK_SPACE,
            KeyEvent.VK_DELETE);
    // Ctrl 과 함께 제어 문자가 되는 글자 아닌 키, 되돌리기(^_)로 치는 -
    private static final Set<Integer> CTRL_SYMBOLS = Set.of(
            KeyEvent.VK_SPACE,
            KeyEvent.VK_OPEN_BRACKET,
            KeyEvent.VK_BACK_SLASH,
            KeyEvent.VK_CLOSE_BRACKET,
            KeyEvent.VK_MINUS,
            KeyEvent.VK_UNDERSCORE);
    // PSReadLine 의 선택 · 되돌리기(Ctrl+Shift+-). Ctrl+Shift+↑/↓ 는 터미널 스크롤이다
    private static final Set<Key> CTRL_SHIFT_KEYS = Set.of(
            new Key(KeyEvent.VK_LEFT, CTRL_SHIFT),
            new Key(KeyEvent.VK_RIGHT, CTRL_SHIFT),
            new Key(KeyEvent.VK_HOME, CTRL_SHIFT),
            new Key(KeyEvent.VK_END, CTRL_SHIFT),
            new Key(KeyEvent.VK_ENTER, CTRL_SHIFT),
            new Key(KeyEvent.VK_MINUS, CTRL_SHIFT));

    private ReservedKeys() {}

    /**
     * 셸 · Claude Code 가 쓰는 키인가(#329). 예약 키({@link #reserved})와 달리 쓸 수는 있다 — 그 키는 셸에 가지 않으므로 설정 창이 알린다. Ctrl+글자 ·
     * Alt+글자는 모두 셸 쪽 키로 본다.
     */
    static boolean shellKey(Key key) {
        int code = key.keyCode();
        boolean letter = code >= KeyEvent.VK_A && code <= KeyEvent.VK_Z;
        return switch (key.modifiers()) {
            case CTRL -> letter || EDITING.contains(code) || CTRL_SYMBOLS.contains(code);
            case ALT -> letter || EDITING.contains(code) || code == KeyEvent.VK_PERIOD;
            case CTRL_SHIFT -> CTRL_SHIFT_KEYS.contains(key);
            default -> false;
        };
    }

    /** 수식키가 없거나 Shift 뿐인 키(글자 · 편집 키, 기능 키 F1~F24 는 예외), Ctrl+셸 글자, 터미널 키. */
    static boolean reserved(Key key) {
        boolean typing = (key.modifiers() & ~SHIFT) == 0;
        if (typing) {
            return !functionKey(key.keyCode());
        }
        return (key.modifiers() == CTRL && SHELL_CTRL_LETTERS.contains(key.keyCode())) || TERMINAL_KEYS.contains(key);
    }

    /** AltGr(Windows 는 Ctrl+Alt 로 온다)로 치는 글자와 겹칠 수 있는 키. 쓸 수는 있다. */
    static boolean altGraphLike(Key key) {
        return key.has(CTRL | InputEvent.ALT_DOWN_MASK) || key.has(InputEvent.ALT_GRAPH_DOWN_MASK);
    }

    private static boolean functionKey(int keyCode) {
        return (keyCode >= KeyEvent.VK_F1 && keyCode <= KeyEvent.VK_F12)
                || (keyCode >= KeyEvent.VK_F13 && keyCode <= KeyEvent.VK_F24);
    }
}
