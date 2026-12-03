package tanager.ui.ime;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.FocusEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.im.InputContext;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

/**
 * 다른 프로그램에 다녀와도 한/영 상태를 지킨다(#323). Windows 화면 캡처(Win+Shift+S)로 나가 있는 동안 IME 가 꺼져, 돌아오면 영어로 입력됐다.
 *
 * <p>마지막으로 친 때의 상태를 기억하고, 돌아왔을 때 다르면 한 번 되돌린다. 나가기 직전에 읽지 않는 것은 그때 이미 꺼졌을 수 있어서다. 다른
 * 프로그램에서 일부러 바꾼 한/영도 Tanager 에는 따라오지 않는다. 키보드 언어가 바뀌었거나 다른 Tanager 창(대화 상자)으로 돌아오면 그대로 둔다.
 *
 * <p>IME 상태를 알 수 없는 OS 에서는 아무것도 하지 않는다. EDT 에서만 쓴다.
 */
public final class ImeKeeper {
    private static final long EVENTS =
            AWTEvent.FOCUS_EVENT_MASK | AWTEvent.KEY_EVENT_MASK | AWTEvent.INPUT_METHOD_EVENT_MASK;

    /** 지금 포커스를 가진 입력 컨텍스트. */
    interface Focused {
        /** 입력 컨텍스트를 가르는 값. */
        Object id();

        String locale();

        /** 한글 등 조합 입력이 켜져 있는가. */
        boolean open();

        void open(boolean open);
    }

    private record Remembered(Object id, String locale, boolean open) {}

    private final Supplier<Optional<Focused>> focused;
    private final Executor later;
    private Optional<Remembered> remembered = Optional.empty();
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
            case KeyEvent key when key.getID() == KeyEvent.KEY_RELEASED -> remember();
            case InputMethodEvent composing -> remember();
            default -> {}
        }
    }

    private void remember() {
        if (!away) {
            focused.get()
                    .ifPresent(now -> remembered = Optional.of(new Remembered(now.id(), now.locale(), now.open())));
        }
    }

    private void restore() {
        focused.get().ifPresent(now -> {
            away = false;
            remembered
                    .filter(before -> before.id().equals(now.id())
                            && before.locale().equals(now.locale())
                            && before.open() != now.open())
                    .ifPresent(before -> now.open(before.open()));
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
        @Override
        public void open(boolean next) {
            try {
                id.setCompositionEnabled(next);
            } catch (UnsupportedOperationException e) {
                // 상태를 바꿀 수 없는 IME 다 — 그대로 둔다
            }
        }
    }
}
