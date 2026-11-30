package tanager.ui.theme;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.TerminalConfig;
import tanager.application.port.out.TerminalScheme;
import tanager.application.port.out.Theme;

/**
 * 터미널 색 구성표(#274). 들어 있는 두 개 — Soft Midnight(소프트 다크 테마의 터미널 색) · Soft Paper(소프트 라이트 테마의 터미널 색) — 와 사용자가 가져온
 * 구성표({@link TerminalScheme})를 팔레트 · JediTerm 색 · 카드 견본으로 바꾼다. 색은 이 패키지에서만 만든다(테마 토큰 규칙).
 */
public final class TerminalSchemes {
    private static final String MIDNIGHT_NAME = "Soft Midnight";
    private static final String PAPER_NAME = "Soft Paper";
    private static final int SWATCH_ANSI = 8;

    private TerminalSchemes() {}

    /**
     * 설정 창 카드 하나.
     *
     * @param swatches 견본 8칸(ANSI 0..7)
     */
    public record Card(String id, String name, Theme kind, Color background, Color foreground, List<Color> swatches) {
        public Card {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(background, "background");
            Objects.requireNonNull(foreground, "foreground");
            swatches = List.copyOf(swatches);
        }
    }

    /** 그 id 의 팔레트. 들어 있는 id 는 테마 파일의 터미널 색이다. 없는 id 면 비어 있다. */
    static Optional<TerminalPalette> palette(String id, List<TerminalScheme> user) {
        Objects.requireNonNull(id, "id");
        if (id.equals(TerminalConfig.ColorSchemes.SOFT_MIDNIGHT)) {
            return Optional.of(SoftTheme.DARK.load().terminal());
        }
        if (id.equals(TerminalConfig.ColorSchemes.SOFT_PAPER)) {
            return Optional.of(SoftTheme.LIGHT.load().terminal());
        }
        for (TerminalScheme scheme : user) {
            if (scheme.id().equals(id)) {
                return Optional.of(paletteOf(scheme));
            }
        }
        return Optional.empty();
    }

    /** 그 테마에 고른 구성표의 팔레트. 그 id 의 구성표가 없으면 테마의 원래 터미널 색이다. */
    static TerminalPalette paletteFor(SoftTheme theme, TerminalConfig.ColorSchemes chosen, List<TerminalScheme> user) {
        String id = chosen.forTheme(theme.dark() ? Theme.DARK : Theme.LIGHT);
        return palette(id, user).orElseGet(() -> theme.load().terminal());
    }

    /** 그 테마에 고른 구성표의 JediTerm 색. */
    public static JediTermColors colorsFor(
            SoftTheme theme, TerminalConfig.ColorSchemes chosen, List<TerminalScheme> user) {
        return JediTermColors.from(paletteFor(theme, chosen, user));
    }

    /** 그 id 구성표의 JediTerm 색(미리 보기). 없는 id 면 비어 있다. */
    public static Optional<JediTermColors> colorsOf(String id, List<TerminalScheme> user) {
        return palette(id, user).map(JediTermColors::from);
    }

    /** 카드 목록 — 들어 있는 두 개 다음에 사용자 구성표(받은 순서). */
    public static List<Card> cards(List<TerminalScheme> user) {
        List<Card> cards = new ArrayList<>();
        cards.add(card(
                TerminalConfig.ColorSchemes.SOFT_MIDNIGHT,
                MIDNIGHT_NAME,
                Theme.DARK,
                SoftTheme.DARK.load().terminal()));
        cards.add(card(
                TerminalConfig.ColorSchemes.SOFT_PAPER,
                PAPER_NAME,
                Theme.LIGHT,
                SoftTheme.LIGHT.load().terminal()));
        for (TerminalScheme scheme : user) {
            cards.add(card(scheme.id(), scheme.name(), scheme.kind(), paletteOf(scheme)));
        }
        return List.copyOf(cards);
    }

    private static Card card(String id, String name, Theme kind, TerminalPalette palette) {
        List<Color> swatches = new ArrayList<>();
        for (int i = 0; i < SWATCH_ANSI; i++) {
            swatches.add(color(palette.ansi(i)));
        }
        return new Card(id, name, kind, color(palette.background()), color(palette.foreground()), swatches);
    }

    private static Color color(Rgb rgb) {
        return new Color(rgb.red(), rgb.green(), rgb.blue());
    }

    private static TerminalPalette paletteOf(TerminalScheme scheme) {
        List<Rgb> ansi = new ArrayList<>();
        for (String color : scheme.ansi()) {
            ansi.add(Rgb.parse(color));
        }
        return new TerminalPalette(
                Rgb.parse(scheme.foreground()),
                Rgb.parse(scheme.background()),
                Rgb.parse(scheme.cursor()),
                Rgb.parse(scheme.selection()),
                ansi);
    }
}
