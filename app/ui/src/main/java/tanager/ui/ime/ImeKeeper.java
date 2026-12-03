package tanager.ui.ime;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.im.InputContext;
import java.text.AttributedCharacterIterator;
import java.text.CharacterIterator;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

/**
 * 다른 프로그램에 다녀와도 한글 입력을 지킨다(#323). Windows 화면 캡처(Win+Shift+S)로 나가 있는 동안 IME 가 꺼져, 돌아오면 영어로 입력됐다.
 *
 * <p>마지막에 한글로 쳤고 돌아왔을 때 IME 가 꺼져 있으면 한글 · 반각으로 켠다. IME 가 켜져 있는지만 되돌리면 전각으로 바뀌는 일이 있었다(#365). 켜져
 * 있다고 한글인 것도 아니라(영어여도 켜져 있을 수 있다) 친 글자로 가른다. 영어로 쳤거나 한/영 키만 눌러 알 수 없으면 건드리지 않는다. 나가기 직전에 IME 를
 * 읽지 않는 것은 그때 이미 꺼졌을 수 있어서다. 키보드 언어가 바뀌었거나 다른 Tanager 창(대화 상자)으로 돌아오면 그대로 둔다.
 *
 * <p>IME 상태를 알 수 없는 OS 에서는 아무것도 하지 않는다. EDT 에서만 쓴다.
 */
public final class ImeKeeper {
    private static final long EVENTS =
            AWTEvent.FOCUS_EVENT_MASK | AWTEvent.KEY_EVENT_MASK | AWTEvent.INPUT_METHOD_EVENT_MASK;
    private static final int SHORTCUT =
            InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK;

    /** 지금 포커스를 가진 입력 컨텍스트. */
    interface Focused {
        /** 입력 컨텍스트를 가르는 값. */
        Object id();

        String locale();

        /** IME 가 켜져 있는가. 켜져 있어도 영어일 수 있다. */
        boolean open();

        /** IME 를 켜고 한글 · 반각으로 둔다. */
        void hangul();
    }

    private record Remembered(Object id, String locale) {}

    private final Supplier<Optional<Focused>> focused;
    private final Executor later;
    /** 마지막에 한글로 친 곳. 영어로 쳤거나 모르면 empty. */
    private Optional<Remembered> hangul = Optional.empty();

    private boolean away;

    /**
     * @param focused 포커스가 없거나 상태를 알 수 없으면 비어 있다
     * @param later 지금 이벤트의 처리가 끝난 뒤 실행한다
     */
    ImeKeeper(Supplier<Optional<Focused>> focused, Executor later) {
        this.focused = Objects.requireNonNull(focused, "focused");
        this.later = Objects.requireNonNull(later, "later");
    }

    /** 앱이 끝날 때까지 지킨다. EDT 에서 한 번 부른다. */
    public static void start() {
        ImeKeeper keeper = new ImeKeeper(ImeKeeper::current, SwingUtilities::invokeLater);
        Toolkit.getDefaultToolkit().addAWTEventListener(keeper::event, EVENTS);
    }

    /** AWT 이벤트 하나. */
    void event(AWTEvent event) {
        switch (event) {
            case FocusEvent focus
            when focus.getOppositeComponent() == null -> {
                if (focus.getID() == FocusEvent.FOCUS_LOST) {
                    away = true;
                } else if (away) {
                    // AWT 는 리스너를 부른 뒤에 IME 를 활성화한다 — 그다음에 바꾼다
                    later.execute(this::restore);
                }
            }
            case KeyEvent key when !away -> key(key);
            case InputMethodEvent composing when !away -> text(composing.getText());
            default -> {}
        }
    }

    private void key(KeyEvent key) {
        if (key.getID() == KeyEvent.KEY_TYPED) {
            if ((key.getModifiersEx() & SHORTCUT) == 0) {
                letter(key.getKeyChar());
            }
        } else if (togglesHangul(key.getKeyCode())) {
            hangul = Optional.empty();
        }
    }

    // 조합이 끝나거나 취소되면 글자가 없을 수 있다
    private void text(AttributedCharacterIterator text) {
        if (text == null) {
            return;
        }
        for (char c = text.first(); c != CharacterIterator.DONE; c = text.next()) {
            letter(c);
        }
    }

    // 공백 · 숫자 · 기호는 한글과 영어에서 같다
    private void letter(char c) {
        switch (Character.UnicodeScript.of(c)) {
            case HANGUL -> hangul = focused.get().map(now -> new Remembered(now.id(), now.locale()));
            case LATIN -> hangul = Optional.empty();
            default -> {}
        }
    }

    // 자판에 따라 오른쪽 Alt 가 한/영이다
    private static boolean togglesHangul(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.VK_KANA, KeyEvent.VK_INPUT_METHOD_ON_OFF, KeyEvent.VK_MODECHANGE, KeyEvent.VK_ALT_GRAPH ->
                true;
            default -> false;
        };
    }

    private void restore() {
        focused.get().ifPresent(now -> {
            away = false;
            hangul.filter(before -> before.id().equals(now.id())
                            && before.locale().equals(now.locale())
                            && now.locale().startsWith("ko")
                            && !now.open())
                    .ifPresent(before -> now.hangul());
        });
    }

    private static Optional<Focused> current() {
        Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        InputContext context = owner == null ? null : owner.getInputContext();
        if (context == null) {
            return Optional.empty();
        }
        try {
            boolean open = context.isCompositionEnabled();
            return Optional.of(new AwtFocused(context, String.valueOf(context.getLocale()), open));
        } catch (UnsupportedOperationException e) {
            return Optional.empty();
        }
    }

    private record AwtFocused(InputContext id, String locale, boolean open) implements Focused {
        // setCompositionEnabled 는 IME 를 켜기만 한다. 이것은 켠 뒤 변환 모드를 한글 · 반각으로 정한다(JDK WInputMethod).
        // 다시 null 로 풀지 않는다 — JDK 가 처음 만든 때의 모드로 되돌린다
        @Override
        public void hangul() {
            id.setCharacterSubsets(new Character.Subset[] {Character.UnicodeBlock.HANGUL_SYLLABLES});
        }
    }
}
