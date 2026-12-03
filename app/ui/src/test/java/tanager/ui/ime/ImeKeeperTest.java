package tanager.ui.ime;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.Queue;
import javax.swing.JPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 다른 프로그램에 다녀와도 한/영 상태를 지킨다(#323). 실제 IME 는 쓰지 않는다. */
class ImeKeeperTest {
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
        public void open(boolean next) {
            open = next;
            changes++;
        }
    }

    private void type() {
        keeper.event(new KeyEvent(terminal, KeyEvent.KEY_RELEASED, 0, 0, KeyEvent.VK_S, 's'));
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

    @Test
    @DisplayName("한글로 치다 캡처로 나간 동안 영어로 바뀌면 돌아왔을 때 한글로 되돌린다")
    void restoresHangul() {
        // given
        type();
        leave();
        main.open = false;

        // when
        comeBack(main);
        runLater();

        // then
        assertThat(main.open).isTrue();
        assertThat(main.changes).isEqualTo(1);
    }

    @Test
    @DisplayName("나가기 직전에 이미 꺼져 있어도 마지막으로 친 때의 상태로 되돌린다")
    void remembersLastTypedState() {
        // given
        type();
        main.open = false;
        leave();

        // when
        comeBack(main);
        runLater();

        // then
        assertThat(main.open).isTrue();
    }

    @Test
    @DisplayName("영어로 치다 나갔으면 영어로 되돌린다")
    void restoresEnglish() {
        // given
        main.open = false;
        type();
        leave();
        main.open = true;

        // when
        comeBack(main);
        runLater();

        // then
        assertThat(main.open).isFalse();
    }

    @Test
    @DisplayName("상태가 그대로면 IME 를 건드리지 않는다")
    void leavesSameStateAlone() {
        // given
        type();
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
        type();
        leave();
        main.open = false;

        // when
        comeBack(main);

        // then
        assertThat(main.changes).isZero();
        assertThat(later).hasSize(1);
    }

    @Test
    @DisplayName("되돌리기 전에 온 키 이벤트(캡처 키를 떼는 것)가 기억을 덮지 않는다")
    void keyBeforeRestoreIsIgnored() {
        // given
        type();
        leave();
        main.open = false;
        comeBack(main);

        // when
        type();
        runLater();

        // then
        assertThat(main.open).isTrue();
    }

    @Test
    @DisplayName("Tanager 안에서 직접 바꾼 것은 되돌리지 않는다 — 다음에 나갔다 와도 바꾼 상태다")
    void keepsUserToggle() {
        // given
        type();
        main.open = false;
        type();

        // when
        leave();
        comeBack(main);
        runLater();

        // then
        assertThat(main.open).isFalse();
        assertThat(main.changes).isZero();
    }

    @Test
    @DisplayName("키보드 언어를 바꿨거나 다른 창으로 돌아왔으면 그대로 둔다")
    void ignoresOtherLayoutOrWindow() {
        // given
        type();
        leave();
        main.open = false;
        main.locale = "en_US";

        // when
        comeBack(main);
        runLater();

        // then
        assertThat(main.changes).isZero();

        // given
        main.locale = "ko_KR";
        main.open = true;
        type();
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
        type();
        Component other = new JPanel();

        // when
        keeper.event(new FocusEvent(terminal, FocusEvent.FOCUS_LOST, false, other, FocusEvent.Cause.UNKNOWN));
        main.open = false;
        keeper.event(new FocusEvent(other, FocusEvent.FOCUS_GAINED, false, terminal, FocusEvent.Cause.UNKNOWN));
        runLater();

        // then
        assertThat(main.changes).isZero();
    }
}
