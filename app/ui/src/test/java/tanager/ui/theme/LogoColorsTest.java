package tanager.ui.theme;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import javax.swing.UIDefaults;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** 로고 Y6 의 색(#114 · ADR-0006 개정 #175): 창 세 장은 테마 파일의 로고 값, 한 획 t 는 accent. */
class LogoColorsTest {
    private static Rgb rgb(Color c) {
        return new Rgb(c.getRed(), c.getGreen(), c.getBlue());
    }

    private static UIDefaults defaults(SoftTheme theme) {
        return switch (theme) {
            case DARK -> new SoftDarkLaf().getDefaults();
            case LIGHT -> new SoftLightLaf().getDefaults();
        };
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("테마 파일의 로고 색이 결정 기록의 표와 같다")
    @CsvSource({"DARK, #4A5162, #2E3340, #1B1E26, #7AA2F7", "LIGHT, #C4BDB1, #DCD7CD, #FFFFFF, #2F6B5C"})
    void of_theme_matchesDecision(SoftTheme theme, String back, String middle, String front, String mark) {
        // when
        LogoColors colors = LogoColors.of(theme);

        // then
        assertThat(rgb(colors.back())).isEqualTo(Rgb.parse(back));
        assertThat(rgb(colors.middle())).isEqualTo(Rgb.parse(middle));
        assertThat(rgb(colors.front())).isEqualTo(Rgb.parse(front));
        assertThat(rgb(colors.mark())).isEqualTo(Rgb.parse(mark));
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("한 획 t 는 그 테마의 accent 토큰이다")
    void of_theme_markIsAccent(SoftTheme theme) {
        assertThat(rgb(LogoColors.of(theme).mark()))
                .isEqualTo(theme.load().tokens().get(ColorToken.ACCENT));
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("LaF 기본값의 로고 키가 테마 파일 값과 같다")
    void lafKeys_matchFile(SoftTheme theme) {
        // given
        UIDefaults d = defaults(theme);
        LogoColors expected = LogoColors.of(theme);

        // then
        assertThat(rgb(d.getColor(LogoColors.BACK_KEY))).isEqualTo(rgb(expected.back()));
        assertThat(rgb(d.getColor(LogoColors.MIDDLE_KEY))).isEqualTo(rgb(expected.middle()));
        assertThat(rgb(d.getColor(LogoColors.FRONT_KEY))).isEqualTo(rgb(expected.front()));
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("FlatLaf 제목 표시줄은 창 아이콘을 따로 그리지 않고 로고 칸이 왼쪽 끝에 붙는다")
    void titlePane_hidesWindowIcon(SoftTheme theme) {
        // given
        UIDefaults d = defaults(theme);

        // then — 로고는 메뉴 막대의 로고 칸이 그린다(창 아이콘을 보이면 로고가 두 번 나온다)
        assertThat(d.getBoolean("TitlePane.showIcon")).isFalse();
        assertThat(d.getInt("TitlePane.noIconLeftGap")).isZero();
    }
}
