package tanager.ui.theme;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.TerminalConfig.ColorSchemes;
import tanager.application.port.out.TerminalScheme;
import tanager.application.port.out.Theme;

/** 터미널 색 구성표(#274): 들어 있는 Soft Midnight · Soft Paper 는 테마 파일의 터미널 팔레트이고, 사용자 구성표는 그 색으로 만든다. */
class TerminalSchemesTest {
    private static final TerminalPalette MIDNIGHT = SoftTheme.DARK.load().terminal();
    private static final TerminalPalette PAPER = SoftTheme.LIGHT.load().terminal();

    private static TerminalScheme dusk() {
        List<String> ansi = new ArrayList<>(Collections.nCopies(16, "#445566"));
        ansi.set(1, "#AA0000");
        return new TerminalScheme("dusk", "Dusk", Theme.DARK, "#DDDDDD", "#101010", "#EEEEEE", "#333333", ansi);
    }

    @Test
    @DisplayName("들어 있는 구성표 두 개 — Soft Midnight(다크) · Soft Paper(라이트) — 의 팔레트는 각 테마 파일의 것이다")
    void builtIns() {
        assertThat(TerminalSchemes.palette("soft-midnight", List.of())).contains(MIDNIGHT);
        assertThat(TerminalSchemes.palette("soft-paper", List.of())).contains(PAPER);
        assertThat(TerminalSchemes.cards(List.of()))
                .extracting(TerminalSchemes.Card::id)
                .containsExactly("soft-midnight", "soft-paper");
        assertThat(TerminalSchemes.cards(List.of()))
                .extracting(TerminalSchemes.Card::kind)
                .containsExactly(Theme.DARK, Theme.LIGHT);
    }

    @Test
    @DisplayName("Soft Paper 를 다크 테마용으로 고르면 다크에서도 Soft Paper 터미널 색이다")
    void paperForDark() {
        // when
        TerminalPalette chosen =
                TerminalSchemes.paletteFor(SoftTheme.DARK, new ColorSchemes("soft-paper", "soft-paper"), List.of());

        // then
        assertThat(chosen).isEqualTo(PAPER);
    }

    @Test
    @DisplayName("기본 선택이면 각 테마의 원래 터미널 색이다")
    void defaultsFollowTheme() {
        assertThat(TerminalSchemes.paletteFor(SoftTheme.DARK, ColorSchemes.defaults(), List.of()))
                .isEqualTo(MIDNIGHT);
        assertThat(TerminalSchemes.paletteFor(SoftTheme.LIGHT, ColorSchemes.defaults(), List.of()))
                .isEqualTo(PAPER);
    }

    @Test
    @DisplayName("사용자 구성표는 그 색으로 팔레트를 만든다")
    void userScheme() {
        // when
        TerminalPalette palette =
                TerminalSchemes.paletteFor(SoftTheme.LIGHT, new ColorSchemes("soft-midnight", "dusk"), List.of(dusk()));

        // then
        assertThat(palette.background()).isEqualTo(Rgb.parse("#101010"));
        assertThat(palette.ansi(1)).isEqualTo(Rgb.parse("#AA0000"));
        assertThat(TerminalSchemes.cards(List.of(dusk())))
                .extracting(TerminalSchemes.Card::id)
                .containsExactly("soft-midnight", "soft-paper", "dusk");
    }

    @Test
    @DisplayName("없는 구성표 id 면 그 테마의 원래 터미널 색으로 물러선다")
    void unknownFallsBack() {
        assertThat(TerminalSchemes.paletteFor(SoftTheme.DARK, new ColorSchemes("gone", "soft-paper"), List.of()))
                .isEqualTo(MIDNIGHT);
        assertThat(TerminalSchemes.palette("gone", List.of())).isEmpty();
    }

    @Test
    @DisplayName("카드 견본은 배경 · 글자 · ANSI 8색이다")
    void swatches() {
        // when
        TerminalSchemes.Card card = TerminalSchemes.cards(List.of(dusk())).get(2);

        // then
        assertThat(card.swatches()).hasSize(8);
        assertThat(card.swatches().get(1).getRed()).isEqualTo(0xAA);
        assertThat(card.background().getRed()).isEqualTo(0x10);
        assertThat(card.name()).isEqualTo("Dusk");
    }
}
