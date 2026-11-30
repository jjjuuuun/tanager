package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.keys.KeyInput;

/**
 * 메뉴 막대 키(#273, ADR-0006 개정 창 구성 A): Alt 를 혼자 눌렀다 떼면 메뉴 막대에 포커스, 밑줄 글자 F E V T H 로 그 메뉴를 연다. Alt+F 처럼 함께
 * 누르는 키는 셸로 간다(readline 단어 이동과 겹치지 않게).
 */
class MenuKeysTest {
    private static final List<Character> MNEMONICS = List.of('F', 'E', 'V', 'T', 'H');
    private static final int ALT = InputEvent.ALT_DOWN_MASK;

    private static MenuKeys.Step press(MenuKeys keys, int keyCode, int modifiers) {
        return keys.on(new KeyInput.Pressed(keyCode, modifiers), MNEMONICS);
    }

    private static MenuKeys.Step release(MenuKeys keys, int keyCode) {
        return keys.on(new KeyInput.Released(keyCode), MNEMONICS);
    }

    private static MenuKeys.Step type(MenuKeys keys, char c) {
        return keys.on(new KeyInput.Typed(c), MNEMONICS);
    }

    // Alt 를 눌렀다 뗀 뒤의 상태
    private static MenuKeys armed() {
        MenuKeys down = press(MenuKeys.idle(), KeyEvent.VK_ALT, ALT).next();
        return release(down, KeyEvent.VK_ALT).next();
    }

    @Test
    @DisplayName("Alt 를 혼자 눌렀다 떼면 첫 메뉴(파일)를 강조하고, 뗀 키는 셸로 보내지 않는다")
    void altTapHighlightsFirstMenu() {
        // given
        MenuKeys.Step down = press(MenuKeys.idle(), KeyEvent.VK_ALT, ALT);

        // when
        MenuKeys.Step up = release(down.next(), KeyEvent.VK_ALT);

        // then
        assertThat(down.consume()).isFalse();
        assertThat(down.menu()).isEmpty();
        assertThat(up.menu()).contains(new MenuKeys.Menu.Highlight(0));
        assertThat(up.consume()).isTrue();
        assertThat(up.next().armed()).isTrue();
    }

    @Test
    @DisplayName("Alt+F 를 함께 누르면 셸로 간다 — Alt 를 떼도 메뉴가 열리지 않는다")
    void altChordGoesToShell() {
        // given
        MenuKeys down = press(MenuKeys.idle(), KeyEvent.VK_ALT, ALT).next();

        // when
        MenuKeys.Step f = press(down, KeyEvent.VK_F, ALT);
        MenuKeys.Step typed = type(f.next(), 'f');
        MenuKeys.Step up = release(typed.next(), KeyEvent.VK_ALT);

        // then
        assertThat(f.consume()).isFalse();
        assertThat(f.menu()).isEmpty();
        assertThat(typed.consume()).isFalse();
        assertThat(up.consume()).isFalse();
        assertThat(up.menu()).isEmpty();
        assertThat(up.next().armed()).isFalse();
    }

    @Test
    @DisplayName("Ctrl 을 누른 채 Alt(AltGr 과 같음)를 떼도 메뉴가 열리지 않는다")
    void altWithCtrlIsNotATap() {
        // given
        MenuKeys ctrl = press(MenuKeys.idle(), KeyEvent.VK_CONTROL, InputEvent.CTRL_DOWN_MASK)
                .next();

        // when
        MenuKeys alt =
                press(ctrl, KeyEvent.VK_ALT, InputEvent.CTRL_DOWN_MASK | ALT).next();
        MenuKeys.Step up = release(alt, KeyEvent.VK_ALT);

        // then
        assertThat(up.menu()).isEmpty();
        assertThat(up.consume()).isFalse();
    }

    @Test
    @DisplayName("메뉴 막대에 포커스가 있을 때 F · E · V · T · H 는 그 메뉴를 연다 — 친 글자도 셸로 새지 않는다")
    void mnemonicOpensMenu() {
        for (int i = 0; i < MNEMONICS.size(); i++) {
            // when
            MenuKeys.Step open = press(armed(), KeyEvent.getExtendedKeyCodeForChar(MNEMONICS.get(i)), 0);
            MenuKeys.Step typed = type(open.next(), Character.toLowerCase(MNEMONICS.get(i)));

            // then
            assertThat(open.menu()).contains(new MenuKeys.Menu.Open(i));
            assertThat(open.consume()).isTrue();
            assertThat(typed.consume()).isTrue();
            assertThat(typed.next().armed()).isFalse();
        }
    }

    @Test
    @DisplayName("← → 는 강조를 옮기고(끝에서 처음으로), ↓ · Enter 는 강조한 메뉴를 연다")
    void arrowsMoveAndOpen() {
        // when
        MenuKeys.Step left = press(armed(), KeyEvent.VK_LEFT, 0);
        MenuKeys.Step right = press(left.next(), KeyEvent.VK_RIGHT, 0);
        MenuKeys.Step right2 = press(right.next(), KeyEvent.VK_RIGHT, 0);
        MenuKeys.Step down = press(right2.next(), KeyEvent.VK_DOWN, 0);
        MenuKeys.Step enter = press(press(armed(), KeyEvent.VK_RIGHT, 0).next(), KeyEvent.VK_ENTER, 0);

        // then
        assertThat(left.menu()).contains(new MenuKeys.Menu.Highlight(4));
        assertThat(right.menu()).contains(new MenuKeys.Menu.Highlight(0));
        assertThat(right2.menu()).contains(new MenuKeys.Menu.Highlight(1));
        assertThat(down.menu()).contains(new MenuKeys.Menu.Open(1));
        assertThat(enter.menu()).contains(new MenuKeys.Menu.Open(1));
        assertThat(List.of(left, right, right2, down, enter)).allMatch(MenuKeys.Step::consume);
    }

    @Test
    @DisplayName("메뉴 막대에서 Esc 는 강조를 지우고 셸로 보내지 않는다")
    void escapeCloses() {
        // when
        MenuKeys.Step esc = press(armed(), KeyEvent.VK_ESCAPE, 0);
        MenuKeys.Step typed = type(esc.next(), (char) 27);

        // then
        assertThat(esc.menu()).contains(new MenuKeys.Menu.Close());
        assertThat(esc.consume()).isTrue();
        assertThat(typed.consume()).isTrue();
        assertThat(typed.next().armed()).isFalse();
    }

    @Test
    @DisplayName("메뉴 막대에서 밑줄 글자가 아닌 키는 강조를 지우고 그 키는 셸로 간다 — Alt 를 실수로 눌러도 입력을 잃지 않는다")
    void otherKeyClosesAndPasses() {
        // when
        MenuKeys.Step x = press(armed(), KeyEvent.VK_X, 0);
        MenuKeys.Step typed = type(x.next(), 'x');

        // then
        assertThat(x.menu()).contains(new MenuKeys.Menu.Close());
        assertThat(x.consume()).isFalse();
        assertThat(typed.consume()).isFalse();
        assertThat(x.next().armed()).isFalse();
    }

    @Test
    @DisplayName("메뉴 막대에서 Alt 를 다시 누르면 강조를 지운다")
    void altAgainCloses() {
        // when
        MenuKeys.Step again = press(armed(), KeyEvent.VK_ALT, ALT);
        MenuKeys.Step up = release(again.next(), KeyEvent.VK_ALT);

        // then
        assertThat(again.menu()).contains(new MenuKeys.Menu.Close());
        assertThat(up.menu()).isEmpty();
        assertThat(up.next().armed()).isFalse();
    }

    @Test
    @DisplayName("밖에서 메뉴가 닫히면(마우스 · Swing 의 Esc) idle 로 돌아간다")
    void resetGoesIdle() {
        // when
        MenuKeys idle = armed().reset();

        // then
        assertThat(idle.armed()).isFalse();
        assertThat(press(idle, KeyEvent.VK_F, 0).menu()).isEqualTo(Optional.empty());
    }
}
