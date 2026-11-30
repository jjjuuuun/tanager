package tanager.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 사용자가 가져온 터미널 색 구성표(#274). 색은 {@code #RRGGBB} 원문이다 — 색 객체로 바꾸는 일은 UI 테마가 한다. */
class TerminalSchemeTest {
    private static final List<String> ANSI = Collections.nCopies(16, "#112233");

    private static TerminalScheme scheme(String id, String foreground, List<String> ansi) {
        return new TerminalScheme(id, "Dusk", Theme.DARK, foreground, "#101010", "#EEEEEE", "#333333", ansi);
    }

    @Test
    @DisplayName("id · 이름 · 색 16개가 맞으면 만든다")
    void valid() {
        TerminalScheme dusk = scheme("dusk", "#a0B0c0", ANSI);
        assertThat(dusk.ansi()).hasSize(16);
        assertThat(dusk.kind()).isEqualTo(Theme.DARK);
    }

    @Test
    @DisplayName("색이 #RRGGBB 가 아니거나 ANSI 색이 16개가 아니면 만들 수 없다")
    void invalidColors() {
        assertThatThrownBy(() -> scheme("dusk", "red", ANSI)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> scheme("dusk", "#12345", ANSI)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> scheme("dusk", "#123456", ANSI.subList(0, 15)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("id 는 소문자 · 숫자 · - 만 쓴다(파일 이름이 된다)")
    void ids() {
        assertThat(TerminalScheme.isId("soft-midnight")).isTrue();
        assertThat(TerminalScheme.isId("dusk2")).isTrue();
        assertThat(TerminalScheme.isId("-dusk")).isFalse();
        assertThat(TerminalScheme.isId("Dusk")).isFalse();
        assertThat(TerminalScheme.isId("../x")).isFalse();
        assertThat(TerminalScheme.isId("a".repeat(65))).isFalse();
        assertThatThrownBy(() -> scheme("a/b", "#123456", ANSI)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("파일 이름에서 id 를 만든다 — 소문자로, 쓸 수 없는 글자는 - 로")
    void idFromFileName() {
        assertThat(TerminalScheme.idFrom("Soft Dusk.json")).contains("soft-dusk");
        assertThat(TerminalScheme.idFrom("__Moss__.JSON")).contains("moss");
        assertThat(TerminalScheme.idFrom("한글.json")).isEmpty();
    }

    @Test
    @DisplayName("기본으로 들어 있는 구성표는 Soft Midnight · Soft Paper 다")
    void builtIns() {
        assertThat(TerminalScheme.BUILT_IN_IDS).containsExactlyInAnyOrder("soft-midnight", "soft-paper");
        assertThat(TerminalConfig.ColorSchemes.defaults())
                .isEqualTo(new TerminalConfig.ColorSchemes("soft-midnight", "soft-paper"));
        assertThat(TerminalConfig.defaults().colorScheme()).isEqualTo(TerminalConfig.ColorSchemes.defaults());
        assertThat(TerminalConfig.ColorSchemes.defaults().forTheme(Theme.LIGHT)).isEqualTo("soft-paper");
    }
}
