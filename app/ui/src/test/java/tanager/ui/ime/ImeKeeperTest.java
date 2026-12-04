package tanager.ui.ime;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.im.InputContext;
import java.text.AttributedString;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import javax.swing.JPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 다른 프로그램에 다녀와도 한글 입력을 지킨다(#323 · #365). 실제 IME 는 쓰지 않는다. */
class ImeKeeperTest {
    /** 한국어 자판의 한/영 키. JDK 는 Windows 의 VK_HANGUL(0x15)을 모르는 키로 넘긴다(awt_Component.cpp). */
    private static final int HANGUL_KEY = KeyEvent.VK_UNDEFINED;

    /** 한자 키. JDK 는 Windows 의 VK_HANJA(0x19)를 이 값으로 넘긴다. */
    private static final int HANJA_KEY = KeyEvent.VK_INPUT_METHOD_ON_OFF;

    private final Component terminal = new JPanel();
    private final Queue<Runnable> later = new ArrayDeque<>();
    private final FakeIme main = new FakeIme("ko_KR", true);
    private Optional<ImeKeeper.Focused> focused = Optional.of(main);
    private final ImeKeeper keeper = new ImeKeeper(() -> focused, later::add);

    private static final class FakeIme implements ImeKeeper.Focused {
        private String locale;
        private boolean open;
        private int changes;

        FakeIme(String locale, boolean open) {
            this.locale = locale;
            this.open = open;
        }

        @Override
        public Object id() {
            return this;
        }

        @Override
        public String locale() {
            return locale;
        }

        @Override
        public boolean open() {
            return open;
        }

        @Override
        public void hangul() {
            open = true;
            changes++;
        }
    }

    private void compose(String text) {
        keeper.event(new InputMethodEvent(
                terminal,
                InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                new AttributedString(text).getIterator(),
                0,
                null,
                null));
    }

    private void typed(char c, int modifiers) {
        keeper.event(new KeyEvent(terminal, KeyEvent.KEY_TYPED, 0, modifiers, KeyEvent.VK_UNDEFINED, c));
    }

    private void press(int keyCode) {
        keeper.event(new KeyEvent(terminal, KeyEvent.KEY_PRESSED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED));
        keeper.event(new KeyEvent(terminal, KeyEvent.KEY_RELEASED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED));
    }

    private void leave() {
        keeper.event(new FocusEvent(terminal, FocusEvent.FOCUS_LOST, true, null, FocusEvent.Cause.ACTIVATION));
        focused = Optional.empty();
    }

    private void comeBack(FakeIme to) {
        focused = Optional.of(to);
        keeper.event(new FocusEvent(terminal, FocusEvent.FOCUS_GAINED, false, null, FocusEvent.Cause.ACTIVATION));
    }

    private void runLater() {
        while (!later.isEmpty()) {
            later.remove().run();
        }
    }

    /** 캡처로 나갔다 온다 — 그사이 IME 가 꺼진다. */
    private void capture() {
        leave();
        main.open = false;
        comeBack(main);
        runLater();
    }

    @Test
    @DisplayName("한글로 치다 캡처로 나간 동안 IME 가 꺼지면 돌아왔을 때 한글로 되돌린다")
    void restoresHangul() {
        // given
        compose("가");

        // when
        capture();

        // then
        assertThat(main.open).isTrue();
        assertThat(main.changes).isEqualTo(1);
    }

    @Test
    @DisplayName("캡처를 잇따라 해도 매번 한글로 되돌린다")
    void restoresEveryTime() {
        // given
        compose("가");

        // when
        capture();
        capture();

        // then
        assertThat(main.open).isTrue();
        assertThat(main.changes).isEqualTo(2);
    }

    @Test
    @DisplayName("한글 글자가 키 이벤트로 와도 한글로 친 것이다")
    void hangulAsTypedKey() {
        // given
        typed('가', 0);

        // when
        capture();

        // then
        assertThat(main.changes).isEqualTo(1);
    }

    @Test
    @DisplayName("한글 뒤의 공백 · 숫자 · Enter · 한자 키 · 단축키 · 조합이 비는 이벤트는 한글로 친 것을 잊게 하지 않는다")
    void neutralKeysKeepHangul() {
        // given
        compose("가");
        compose("");
        typed(' ', 0);
        typed('1', 0);
        typed('\n', 0);
        typed('v', InputEvent.ALT_DOWN_MASK);
        typed('\u0003', InputEvent.CTRL_DOWN_MASK);
        press(KeyEvent.VK_ENTER);
        press(HANJA_KEY);

        // when
        capture();

        // then
        assertThat(main.changes).isEqualTo(1);
    }

    @Test
    @DisplayName("나가기 직전에 이미 꺼져 있어도 마지막에 한글로 쳤으면 되돌린다")
    void remembersLastTyped() {
        // given
        compose("가");
        main.open = false;

        // when
        capture();

        // then
        assertThat(main.open).isTrue();
    }

    @Test
    @DisplayName("영어로 치다 나갔으면 잇따라 캡처해도 IME 를 건드리지 않는다 — 켜면 전각이 될 수 있다")
    void leavesEnglishAlone() {
        // given
        compose("가");
        press(HANGUL_KEY);
        typed('a', 0);

        // when
        capture();
        capture();

        // then
        assertThat(main.open).isFalse();
        assertThat(main.changes).isZero();
    }

    @Test
    @DisplayName("전각 영문자도 영어로 친 것이다")
    void fullwidthLatinIsEnglish() {
        // given
        compose("가");
        typed('ａ', 0);

        // when
        capture();

        // then
        assertThat(main.changes).isZero();
    }

    @Test
    @DisplayName("한/영 키만 누르고 아직 치지 않았으면 IME 를 건드리지 않는다")
    void unknownAfterToggleKey() {
        // given
        compose("가");
        press(HANGUL_KEY);

        // when
        capture();

        // then
        assertThat(main.changes).isZero();
    }

    @Test
    @DisplayName("아무것도 치지 않았으면 IME 를 건드리지 않는다")
    void nothingTyped() {
        // when
        capture();

        // then
        assertThat(main.changes).isZero();
    }

    @Test
    @DisplayName("IME 가 켜진 채로 돌아왔으면 건드리지 않는다")
    void leavesOpenAlone() {
        // given
        compose("가");
        leave();

        // when
        comeBack(main);
        runLater();

        // then
        assertThat(main.changes).isZero();
    }

    @Test
    @DisplayName("Java 가 IME 를 활성화한 뒤에 되돌린다 — 포커스 이벤트 안에서는 바꾸지 않는다")
    void restoresAfterActivation() {
        // given
        compose("가");
        leave();
        main.open = false;

        // when
        comeBack(main);

        // then
        assertThat(main.changes).isZero();
        assertThat(later).hasSize(1);
    }

    @Test
    @DisplayName("되돌리기 전에 온 키 이벤트가 기억을 덮지 않는다")
    void keyBeforeRestoreIsIgnored() {
        // given
        compose("가");
        leave();
        main.open = false;
        comeBack(main);

        // when
        typed('s', 0);
        runLater();

        // then
        assertThat(main.open).isTrue();
    }

    @Test
    @DisplayName("한국어가 아닌 입력기는 건드리지 않는다")
    void ignoresOtherLanguages() {
        // given
        main.locale = "ja_JP";
        compose("가");

        // when
        capture();

        // then
        assertThat(main.changes).isZero();
    }

    @Test
    @DisplayName("나간 동안 키보드 언어를 바꿨으면 그대로 둔다")
    void ignoresChangedLayout() {
        // given
        compose("가");
        leave();
        main.open = false;
        main.locale = "en_US";

        // when
        comeBack(main);
        runLater();

        // then
        assertThat(main.changes).isZero();
    }

    @Test
    @DisplayName("다른 Tanager 창으로 돌아왔으면 그대로 둔다")
    void ignoresOtherWindow() {
        // given
        compose("가");
        leave();
        FakeIme dialog = new FakeIme("ko_KR", false);

        // when
        comeBack(dialog);
        runLater();

        // then
        assertThat(dialog.changes).isZero();
    }

    @Test
    @DisplayName("Tanager 안에서 창 · 패널 사이를 옮긴 것은 나갔다 온 것이 아니다")
    void innerFocusMoveDoesNothing() {
        // given
        compose("가");
        Component other = new JPanel();

        // when
        keeper.event(new FocusEvent(terminal, FocusEvent.FOCUS_LOST, false, other, FocusEvent.Cause.UNKNOWN));
        main.open = false;
        keeper.event(new FocusEvent(other, FocusEvent.FOCUS_GAINED, false, terminal, FocusEvent.Cause.UNKNOWN));
        runLater();

        // then
        assertThat(main.changes).isZero();
    }

    /** 받은 호출만 적는다. */
    private static final class RecordingContext extends InputContext {
        private final List<String> calls = new ArrayList<>();

        @Override
        public void setCharacterSubsets(Character.Subset[] subsets) {
            calls.add("subsets " + List.of(subsets));
        }

        @Override
        public void setCompositionEnabled(boolean enable) {
            calls.add("composition " + enable);
        }
    }

    @Test
    @DisplayName("한글로 되돌릴 때 IME 를 켜기만 하지 않고 한글 · 반각 모드를 정한다 — 켜기만 하면 전각이 될 수 있다(#365)")
    void setsHalfwidthHangul() {
        // given
        RecordingContext context = new RecordingContext();

        // when
        new ImeKeeper.AwtFocused(context, "ko_KR", false).hangul();

        // then
        assertThat(context.calls).containsExactly("subsets [HANGUL_SYLLABLES]");
    }
}
