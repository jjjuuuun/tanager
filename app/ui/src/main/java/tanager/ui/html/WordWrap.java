package tanager.ui.html;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * 낱말 단위 줄바꿈 자리 — 설정 창 이름표(#296)에서 시작해 대화 상자 문장 · 긴 툴팁 · 설정 안내 문구(#306)가 같이 쓴다. 낱말 사이 공백에서만 끊는다 — 한글도 CSS {@code word-break: keep-all} 처럼 낱말 가운데서 끊지 않는다(Swing
 * HTML 은 한글을 글자마다 끊어 좁은 칸에서 한 줄에 한 글자씩 보였다). 폭보다 긴 낱말은 쪼개지 않고 한 줄에 둔다.
 */
public final class WordWrap {
    private WordWrap() {}

    /** {@code text} 를 {@code width} 안에 놓을 때 줄을 바꿀 공백의 자리들(앞에서부터). 한 줄에 들어가면 비어 있다. */
    public static List<Integer> breaks(String text, int width, ToIntFunction<String> measure) {
        List<Integer> breaks = new ArrayList<>();
        int lineStart = 0;
        int at = text.indexOf(' ');
        while (at >= 0) {
            int next = text.indexOf(' ', at + 1);
            int end = next < 0 ? text.length() : next;
            // 지금 줄에 다음 낱말까지 붙여 본다
            if (measure.applyAsInt(text.substring(lineStart, end)) > width) {
                breaks.add(at);
                lineStart = at + 1;
            }
            at = next;
        }
        return List.copyOf(breaks);
    }

    /** {@code text} 를 {@link #breaks} 자리에서 나눈 줄들(공백은 버린다). 한 줄에 들어가면 그 한 줄. */
    public static List<String> lines(String text, int width, ToIntFunction<String> measure) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        for (int at : breaks(text, width, measure)) {
            lines.add(text.substring(start, at));
            start = at + 1;
        }
        lines.add(text.substring(start));
        return List.copyOf(lines);
    }

    /** 공백으로 나눈 낱말 중 가장 넓은 것의 폭 — 이름표 칸이 이보다 좁으면 낱말이 잘린다. */
    public static int longestWord(String text, ToIntFunction<String> measure) {
        int longest = 0;
        for (String word : text.split(" ")) {
            longest = Math.max(longest, measure.applyAsInt(word));
        }
        return longest;
    }
}
