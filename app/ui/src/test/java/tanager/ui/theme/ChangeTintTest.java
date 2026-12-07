package tanager.ui.theme;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** 바뀐 줄 강조색(#374)은 토큰에서 얻고, 그 위의 본문 글자는 읽힌다. */
class ChangeTintTest {

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("더한 줄 · 뺀 줄 바탕 위에서 본문 글자 대비가 7 이상이고, 바탕은 터미널 바탕과 구분된다")
    void readableAndDistinct(SoftTheme theme) {
        ThemeTokens tokens = theme.load().tokens();

        for (ChangeTint tint : ChangeTint.values()) {
            Rgb background = tint.line(tokens);
            assertThat(Contrast.ratio(tokens.get(ColorToken.TEXT), background))
                    .as("%s text on %s", theme, tint)
                    .isGreaterThanOrEqualTo(7.0);
            assertThat(Contrast.ratio(tokens.get(ColorToken.TERM), background))
                    .as("%s %s vs term", theme, tint)
                    .isGreaterThan(1.1);
        }
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("같은 줄의 번호(흐린 글자)는 터미널 바탕 위에서 대비가 4.5 이상이다 — 강조 바탕 위 번호는 본문 글자색이다(ChangeViewTest)")
    void numbersReadable(SoftTheme theme) {
        ThemeTokens tokens = theme.load().tokens();

        assertThat(Contrast.ratio(tokens.get(ColorToken.MUTED), tokens.get(ColorToken.TERM)))
                .as("%s muted on term", theme)
                .isGreaterThanOrEqualTo(4.5);
    }
}
