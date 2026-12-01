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
        return html(text, hits, List.of());
    }

    /** 위와 같고, {@code breaks} 자리의 공백({@link tanager.ui.html.WordWrap#breaks})에서 줄을 바꾼다. */
    static String html(String text, List<TextRange> hits, List<Integer> breaks) {
        StringBuilder html = new StringBuilder("<html>");
        int at = 0;
        String accent = hex(ThemeColors.get(ColorToken.ACCENT));
        for (TextRange hit : hits) {
            if (hit.start() < at || hit.end() > text.length()) {
                continue;
            }
            plain(html, text, at, hit.start(), breaks);
            html.append("<font color='").append(accent).append("'><u>");
            plain(html, text, hit.start(), hit.end(), breaks);
            html.append("</u></font>");
            at = hit.end();
        }
        plain(html, text, at, text.length(), breaks);
        return html.append("</html>").toString();
    }

    private static void plain(StringBuilder html, String text, int from, int to, List<Integer> breaks) {
        int at = from;
        for (int line : breaks) {
            if (line >= from && line < to) {
                html.append(Html.escape(text.substring(at, line))).append("<br>");
                at = line + 1;
            }
        }
        html.append(Html.escape(text.substring(at, to)));
    }

    private static String hex(Color color) {
        return String.format(Locale.ROOT, "#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }
}
