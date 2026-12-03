package tanager.ui.trace;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.FocusEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.awt.im.InputContext;
import java.time.InstantSource;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.Timer;

/**
 * 입력 진단(#323 — 한/영 상태가 저절로 바뀌는 문제). 실행 옵션 {@code -Dtanager.inputTrace=true} 일 때만 켠다(조립 루트가 읽는다). 포커스 이동 · 창
 * 활성화 · 한/영 전환 키 · IME 상태가 바뀐 순간을 로그 한 줄씩으로 남겨, 상태가 바뀌기 직전에 무엇이 있었는지 본다.
 *
 * <p><b>입력한 글자는 남기지 않는다.</b> 글자 키의 이벤트는 적지 않고, IME 이벤트는 종류만 쓴다. 창 제목 · 컴포넌트 글자도 쓰지 않는다(경로가 들어
 * 있을 수 있다) — 클래스 이름만 쓴다. EDT 에서만 쓴다.
 */
public final class InputTrace {
    private static final System.Logger LOG = System.getLogger(InputTrace.class.getName());
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault());
    // 이벤트 없이 바뀌는 것도 본다. 사람이 다음 글자를 치기 전에 잡힐 만큼 짧고, 부담은 없을 만큼 길다
    private static final int POLL_MILLIS = 200;
    private static final long EVENTS = AWTEvent.FOCUS_EVENT_MASK
            | AWTEvent.WINDOW_EVENT_MASK
            | AWTEvent.WINDOW_FOCUS_EVENT_MASK
            | AWTEvent.KEY_EVENT_MASK
            | AWTEvent.INPUT_METHOD_EVENT_MASK;

    /**
     * 포커스를 가진 컴포넌트의 IME 상태.
     *
     * @param open 조합을 받는가(Windows 는 IME 열림 상태). 알 수 없으면 비어 있다
     * @param locale 입력 로캘(예 ko_KR)
     */
    record ImeState(Optional<Boolean> open, String locale) {
        ImeState {
            Objects.requireNonNull(open, "open");
            Objects.requireNonNull(locale, "locale");
        }

        private String text() {
            return "open=" + open.map(String::valueOf).orElse("?") + " locale=" + locale;
        }
    }

    private final InstantSource clock;
    private final Supplier<Optional<ImeState>> ime;
    private final Consumer<String> log;
    private Optional<ImeState> last = Optional.empty();

    /** @param ime 지금 IME 상태. 포커스가 없으면 비어 있다 */
    InputTrace(InstantSource clock, Supplier<Optional<ImeState>> ime, Consumer<String> log) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.ime = Objects.requireNonNull(ime, "ime");
        this.log = Objects.requireNonNull(log, "log");
    }

    /** 진단을 켠다. 끌 때까지가 아니라 앱이 끝날 때까지 돈다. EDT 에서 한 번 부른다. */
    public static void start() {
        InputTrace trace = new InputTrace(
                InstantSource.system(),
                InputTrace::current,
                line -> LOG.log(System.Logger.Level.INFO, "input-trace {0}", line));
        Toolkit.getDefaultToolkit().addAWTEventListener(trace::event, EVENTS);
        new Timer(POLL_MILLIS, e -> trace.poll()).start();
        trace.line("started");
    }

    /** AWT 이벤트 하나. */
    void event(AWTEvent event) {
        describe(event).ifPresent(this::line);
        state(kind(event));
    }

    /** 이벤트 없이 상태가 바뀌었는지 본다. */
    void poll() {
        state("poll");
    }

    // 포커스가 없는 동안은 비교하지 않는다 — 돌아왔을 때 나가기 전과 다르면 그것이 찾는 변화다
    private void state(String after) {
        Optional<ImeState> now = ime.get();
        if (now.isEmpty() || now.equals(last)) {
            return;
        }
        line("ime " + last.map(ImeState::text).orElse("-") + " -> " + now.get().text() + " after=" + after);
        last = now;
    }

    private void line(String text) {
        log.accept(TIME.format(clock.instant()) + " " + text);
    }

    private static Optional<String> describe(AWTEvent event) {
        return switch (event) {
            case FocusEvent focus ->
                Optional.of(kind(focus) + " " + name(focus.getComponent()) + " opposite="
                        + name(focus.getOppositeComponent()) + " temporary=" + focus.isTemporary() + " cause="
                        + focus.getCause());
            case WindowEvent window ->
                Optional.of(kind(window) + " " + name(window.getWindow()) + " opposite="
                        + name(window.getOppositeWindow()));
            case KeyEvent key
            when key.getID() == KeyEvent.KEY_PRESSED && imeKey(key.getKeyCode()) ->
                Optional.of("ime-key code=" + key.getKeyCode());
            default -> Optional.empty();
        };
    }

    private static String kind(AWTEvent event) {
        return switch (event.getID()) {
            case FocusEvent.FOCUS_GAINED -> "focus-gained";
            case FocusEvent.FOCUS_LOST -> "focus-lost";
            case WindowEvent.WINDOW_OPENED -> "window-opened";
            case WindowEvent.WINDOW_CLOSING -> "window-closing";
            case WindowEvent.WINDOW_CLOSED -> "window-closed";
            case WindowEvent.WINDOW_ICONIFIED -> "window-iconified";
            case WindowEvent.WINDOW_DEICONIFIED -> "window-deiconified";
            case WindowEvent.WINDOW_ACTIVATED -> "window-activated";
            case WindowEvent.WINDOW_DEACTIVATED -> "window-deactivated";
            case WindowEvent.WINDOW_GAINED_FOCUS -> "window-focus-gained";
            case WindowEvent.WINDOW_LOST_FOCUS -> "window-focus-lost";
            case KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED, KeyEvent.KEY_TYPED -> "key";
            case InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, InputMethodEvent.CARET_POSITION_CHANGED -> "ime-text";
            default -> "event-" + event.getID();
        };
    }

    // 글자를 만들지 않는 한/영 · 한자 · IME 전환 키만. 자판에 따라 오른쪽 Alt 가 한/영이다
    private static boolean imeKey(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.VK_KANA,
                    KeyEvent.VK_KANJI,
                    KeyEvent.VK_INPUT_METHOD_ON_OFF,
                    KeyEvent.VK_CONVERT,
                    KeyEvent.VK_NONCONVERT,
                    KeyEvent.VK_MODECHANGE,
                    KeyEvent.VK_ALT_GRAPH -> true;
            default -> false;
        };
    }

    private static String name(Component component) {
        if (component == null) {
            return "-";
        }
        Class<?> type = component.getClass();
        while (type.isAnonymousClass()) {
            type = type.getSuperclass();
        }
        return type.getSimpleName();
    }

    private static Optional<ImeState> current() {
        Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        InputContext context = owner == null ? null : owner.getInputContext();
        if (context == null) {
            return Optional.empty();
        }
        return Optional.of(new ImeState(open(context), String.valueOf(context.getLocale())));
    }

    private static Optional<Boolean> open(InputContext context) {
        try {
            return Optional.of(context.isCompositionEnabled());
        } catch (UnsupportedOperationException e) {
            return Optional.empty();
        }
    }
}
