package tanager.ui.html;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** HTML 글자 만들기(#188 에서 세 곳의 같은 코드를 모았다). */
class HtmlTest {

    @Test
    @DisplayName("& < > 를 엔터티로 바꾼다")
    void escapes() {
        // when
        String escaped = Html.escape("a<b> & c");

        // then
        assertThat(escaped).isEqualTo("a&lt;b&gt; &amp; c");
    }

    @Test
    @DisplayName("줄마다 escape 해 <br> 로 잇고 <html> 로 감싼다")
    void joinsLines() {
        // when
        String html = Html.lines(List.of("C:\\<x>", "two"));

        // then
        assertThat(html).isEqualTo("<html>C:\\&lt;x&gt;<br>two</html>");
        assertThat(Html.lines(List.of())).isEqualTo("<html></html>");
    }

    // 한 글자 = 10px
    private static final ToIntFunction<String> TEN = text -> text.codePointCount(0, text.length()) * 10;

    @Test
    @DisplayName("폭 안에 들어가면 글자 그대로다(HTML 로 감싸지 않는다)")
    void shortTextStaysPlain() {
        assertThat(Html.wrapped("끝낼까요?", 100, TEN)).isEqualTo("끝낼까요?");
    }

    @Test
    @DisplayName("폭을 넘으면 낱말 사이 공백에서만 <br> 로 나누고 escape 한다 — 한글 낱말 가운데서 끊지 않는다(#306)")
    void longTextBreaksBetweenWords() {
        // when '실행 중인 <셸>' = 90px
        String html = Html.wrapped("실행 중인 <셸> 모두 닫기", 95, TEN);

        // then
        assertThat(html).isEqualTo("<html>실행 중인 &lt;셸&gt;<br>모두 닫기</html>");
    }

    @Test
    @DisplayName("툴팁: 기준 폭보다 긴 문장은 여러 줄, 짧으면 그대로 · 여러 줄 툴팁은 줄마다 나눈다")
    void tooltipWrapsAtStandardWidth() {
        // given
        String longText = "스킬 설명이 아주 길어서 한 줄로 두면 화면 끝까지 늘어나는 문장 ".repeat(6).strip();

        // when
        String wrapped = Html.tooltip(longText);
        String many = Html.tooltip(List.of("CPU 23%", longText));

        // then
        assertThat(Html.tooltip("CPU 23%")).isEqualTo("CPU 23%");
        assertThat(wrapped).startsWith("<html>").contains("<br>");
        String body = wrapped.substring("<html>".length(), wrapped.length() - "</html>".length());
        assertThat(String.join(" ", body.split("<br>"))).isEqualTo(longText);
        assertThat(many).startsWith("<html>CPU 23%<br>");
        assertThat(many.split("<br>").length).isGreaterThan(2);
    }
}
