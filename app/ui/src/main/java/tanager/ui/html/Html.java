package tanager.ui.html;

import java.awt.Font;
import java.awt.FontMetrics;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;
import javax.swing.JLabel;
import javax.swing.UIManager;
import tanager.ui.theme.Spacing;

/** Swing 의 HTML 글자(툴팁 · 렌더러)에 넣을 문장을 만든다. 경로 · 셸 이름의 {@code < > &} 가 태그로 읽히지 않게 한다. */
public final class Html {
    private Html() {}

    /** {@code & < >} 를 HTML 엔터티로. */
    public static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** 줄마다 escape 해 {@code <br>} 로 이은 {@code <html>…</html>}. */
    public static String lines(List<String> lines) {
        StringBuilder html = new StringBuilder("<html>");
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                html.append("<br>");
            }
            html.append(escape(lines.get(i)));
        }
        return html.append("</html>").toString();
    }

    /**
     * {@code width} 안에 들어가면 {@code text} 그대로, 넘치면 낱말 사이 공백에서 줄을 바꾼 {@code <html>}({@link WordWrap}). Swing HTML 의
     * {@code width} 로 감싸면 한글을 글자마다 끊는다 — 여기서는 CSS {@code word-break: keep-all} 처럼 낱말 가운데서 끊지 않는다(#306).
     */
    public static String wrapped(String text, int width, ToIntFunction<String> measure) {
        List<String> lines = WordWrap.lines(text, width, measure);
        return lines.size() <= 1 ? text : lines(lines);
    }

    /** 툴팁 글자: 툴팁 글꼴로 재어 기준 폭({@link Spacing#TOOLTIP_WIDTH})을 넘으면 낱말 사이에서 줄을 바꾼다. EDT 에서 부른다. */
    public static String tooltip(String text) {
        List<String> lines = tooltipLines(text);
        return lines.size() <= 1 ? text : lines(lines);
    }

    /** 여러 줄 툴팁: 줄마다 {@link #tooltip} 처럼 기준 폭에서 낱말 사이로 나눠 {@code <br>} 로 잇는다. EDT 에서 부른다. */
    public static String tooltip(List<String> lines) {
        List<String> wrapped = new ArrayList<>();
        for (String line : lines) {
            wrapped.addAll(tooltipLines(line));
        }
        return lines(wrapped);
    }

    /** {@link #tooltip} 의 줄들(escape 전) — 툴팁의 한 부분만 감쌀 때. EDT 에서 부른다. */
    public static List<String> tooltipLines(String text) {
        JLabel probe = new JLabel();
        Font font = Optional.ofNullable(UIManager.getFont("ToolTip.font")).orElseGet(probe::getFont);
        FontMetrics metrics = probe.getFontMetrics(font);
        return WordWrap.lines(text, Spacing.TOOLTIP_WIDTH.px(), metrics::stringWidth);
    }
}
