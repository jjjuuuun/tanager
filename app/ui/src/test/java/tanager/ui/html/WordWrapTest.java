package tanager.ui.html;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 설정 창 이름표 줄바꿈(#296): 낱말 사이(공백)에서만 끊는다 — 한글도 CSS {@code keep-all} 처럼. */
class WordWrapTest {
    // 한 글자 = 10px
    private static final ToIntFunction<String> TEN = text -> text.codePointCount(0, text.length()) * 10;

    @Test
    @DisplayName("한 줄에 들어가면 끊지 않는다")
    void fits() {
        assertThat(WordWrap.breaks("터미널 색 구성표 (다크 테마)", 170, TEN)).isEmpty();
    }

    @Test
    @DisplayName("폭을 넘으면 넘기 직전 낱말 사이 공백에서 끊는다 — 낱말 가운데서는 끊지 않는다")
    void breaksBetweenWords() {
        // given — '터미널 색 구성표' = 90px
        String text = "터미널 색 구성표 (다크 테마)";

        // when
        List<Integer> breaks = WordWrap.breaks(text, 95, TEN);

        // then
        assertThat(breaks).containsExactly(text.indexOf(" (다크"));
        assertThat(breaks).allSatisfy(at -> assertThat(text.charAt(at)).isEqualTo(' '));
    }

    @Test
    @DisplayName("한 낱말이 폭보다 길어도 그 낱말은 쪼개지 않고 한 줄에 둔다")
    void keepsLongWordWhole() {
        // given
        String text = "Terminal colorscheme";

        // when
        List<Integer> breaks = WordWrap.breaks(text, 30, TEN);

        // then
        assertThat(breaks).containsExactly(8);
    }

    @Test
    @DisplayName("가장 긴 낱말 폭: 공백으로 나눈 낱말 중 가장 넓은 것")
    void longestWord() {
        assertThat(WordWrap.longestWord("터미널 색 구성표 (라이트 테마)", TEN)).isEqualTo(40);
    }

    @Test
    @DisplayName("lines: 끊는 자리에서 나눈 줄들(공백은 버린다) — 한 줄에 들어가면 그 한 줄")
    void lines() {
        assertThat(WordWrap.lines("터미널 색 구성표 (다크 테마)", 95, TEN)).containsExactly("터미널 색 구성표", "(다크 테마)");
        assertThat(WordWrap.lines("짧은 글", 500, TEN)).containsExactly("짧은 글");
    }
}
