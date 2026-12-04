package tanager.ui.theme;

import java.awt.Color;

/**
 * 바뀐 내용 보기(#374)의 줄 바탕: 터미널 바탕에 {@code ok}(더한 줄) · {@code bad}(뺀 줄)를 조금 섞는다. 새 토큰을 두지 않고 토큰에서 얻는다 —
 * 본문 글자 대비는 {@code ChangeTintTest} 가 두 테마에서 검사한다.
 */
public enum ChangeTint {
    /** 더한 줄. */
    ADDED(ColorToken.OK),
    /** 뺀 줄. */
    REMOVED(ColorToken.BAD);

    /** 섞는 비율. */
    static final double LINE = 0.18;

    private final ColorToken token;

    ChangeTint(ColorToken token) {
        this.token = token;
    }

    /** 지금 테마의 줄 바탕. */
    public Color line() {
        return ThemeColors.mix(ColorToken.TERM, token, LINE);
    }

    /** 테마 파일 값으로 계산한 줄 바탕({@link ThemeColors#mix} 와 같은 반올림). */
    Rgb line(ThemeTokens tokens) {
        Rgb from = tokens.get(ColorToken.TERM);
        Rgb to = tokens.get(token);
        return new Rgb(
                channel(from.red(), to.red()), channel(from.green(), to.green()), channel(from.blue(), to.blue()));
    }

    private static int channel(int from, int to) {
        return (int) Math.round(from + (to - from) * LINE);
    }
}
