package tanager.ui.settings;

import java.awt.Color;
import java.util.List;
import java.util.Locale;
import tanager.application.port.in.SettingsRegistry.TextRange;
import tanager.ui.html.Html;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/** 설정 찾기에 걸린 글자를 {@code accent} 밑줄로 그린 HTML(ADR-0006 개정 설정 창 S1 "검색"). 색은 지금 테마 토큰에서 읽는다. */
final class Highlight {
    private Highlight() {}

    /** {@code text} 의 {@code hits} 범위를 밑줄로. 범위가 없으면 강조 없는 글자. */
    static String html(String text, List<TextRange> hits) {
        StringBuilder html = new StringBuilder("<html>");
        int at = 0;
        String accent = hex(ThemeColors.get(ColorToken.ACCENT));
        for (TextRange hit : hits) {
            if (hit.start() < at || hit.end() > text.length()) {
                continue;
            }
            html.append(Html.escape(text.substring(at, hit.start())))
                    .append("<font color='")
                    .append(accent)
                    .append("'><u>")
                    .append(Html.escape(text.substring(hit.start(), hit.end())))
                    .append("</u></font>");
            at = hit.end();
        }
        return html.append(Html.escape(text.substring(at))).append("</html>").toString();
    }

    private static String hex(Color color) {
        return String.format(Locale.ROOT, "#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }
}
