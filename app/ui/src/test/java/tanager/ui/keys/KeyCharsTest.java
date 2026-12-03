package tanager.ui.keys;

import static java.awt.event.InputEvent.ALT_DOWN_MASK;
import static java.awt.event.InputEvent.CTRL_DOWN_MASK;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.event.KeyEvent;
import javax.swing.JPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 키 코드 ↔ 글자(#329). */
class KeyCharsTest {
    private static final int CTRL_ALT = CTRL_DOWN_MASK | ALT_DOWN_MASK;

    private static boolean typesText(int keyCode, int modifiers, char c) {
        return KeyChars.typesWithCtrlAlt(new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, modifiers, keyCode, c));
    }

    @Test
    @DisplayName("글자 키의 원래 글자는 소문자다. 글자가 아닌 키는 비어 있다")
    void base() {
        assertThat(KeyChars.base(KeyEvent.VK_A)).contains((int) 'a');
        assertThat(KeyChars.base(KeyEvent.VK_MINUS)).contains((int) '-');
        assertThat(KeyChars.base(KeyEvent.VK_QUOTE)).contains((int) '\'');
        assertThat(KeyChars.base(KeyEvent.VK_BACK_QUOTE)).contains((int) '`');
        assertThat(KeyChars.base(KeyEvent.getExtendedKeyCodeForChar('я'))).contains((int) 'я');
        assertThat(KeyChars.base(KeyEvent.VK_LEFT)).isEmpty();
        assertThat(KeyChars.base(KeyEvent.VK_UNDEFINED)).isEmpty();
    }

    @Test
    @DisplayName("Ctrl+Alt 로 다른 글자가 나오면(독일어 0 → }, 프랑스어 0 → @) 글자 입력이다")
    void ctrlAltText() {
        assertThat(typesText(KeyEvent.VK_0, CTRL_ALT, '}')).isTrue();
        assertThat(typesText(KeyEvent.VK_0, CTRL_ALT, '@')).isTrue();
        assertThat(typesText(KeyEvent.VK_E, CTRL_ALT, '€')).isTrue();
    }

    @Test
    @DisplayName("글자가 없거나 그 키의 원래 글자면 단축키다. Ctrl+Alt 가 아니면 보지 않는다")
    void shortcut() {
        assertThat(typesText(KeyEvent.VK_0, CTRL_ALT, '0')).isFalse();
        assertThat(typesText(KeyEvent.VK_0, CTRL_ALT, KeyEvent.CHAR_UNDEFINED)).isFalse();
        assertThat(typesText(KeyEvent.VK_LEFT, CTRL_ALT, KeyEvent.CHAR_UNDEFINED))
                .isFalse();
        assertThat(typesText(KeyEvent.VK_0, CTRL_DOWN_MASK, '}')).isFalse();
    }
}
