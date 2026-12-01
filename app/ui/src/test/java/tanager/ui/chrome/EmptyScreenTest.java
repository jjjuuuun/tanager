package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.KeyConfig;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.Keymap;

/** 마지막 창을 닫은 뒤의 빈 화면(#291): 키 안내는 지금 키 표에서 읽는다. */
class EmptyScreenTest {

    @Test
    @DisplayName("기본 키 표면 새 탭(기본 셸) · 새 탭(셸 고르기) · 명령 팔레트 세 줄을 그 키와 함께 보인다")
    void defaultKeys() {
        // when
        List<EmptyScreen.Hint> hints = EmptyScreen.hints(Keymap.defaults());

        // then
        assertThat(hints)
                .containsExactly(
                        new EmptyScreen.Hint(Msg.MENU_NEW_TAB.text(), "Ctrl+Shift+T"),
                        new EmptyScreen.Hint(Msg.MENU_NEW_TAB_WITH.text(), "Ctrl+Shift+Space"),
                        new EmptyScreen.Hint(Msg.MENU_PALETTE.text(), "Ctrl+Shift+P"));
    }

    @Test
    @DisplayName("키를 바꾸면 바꾼 키를 보이고, 키를 잃은 동작의 줄은 뺀다")
    void followsOverrides() {
        // given: 명령 팔레트가 Ctrl+Shift+T 를 가져가 새 탭에는 키가 없다
        Keymap keymap = Keymap.resolve(
                        Keymap.defaults(), new KeyConfig(Optional.empty(), Map.of("palette.open", "ctrl shift T")))
                .keymap();

        // when
        List<EmptyScreen.Hint> hints = EmptyScreen.hints(keymap);

        // then
        assertThat(hints)
                .containsExactly(
                        new EmptyScreen.Hint(Msg.MENU_NEW_TAB_WITH.text(), "Ctrl+Shift+Space"),
                        new EmptyScreen.Hint(Msg.MENU_PALETTE.text(), "Ctrl+Shift+T"));
    }
}
