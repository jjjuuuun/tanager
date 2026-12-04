package tanager.ui.notice;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import tanager.ui.html.WordWrap;
import tanager.ui.pane.PathEllipsis;

/** 알림 카드의 글자(#391, 순수): 한 줄 요약 · 시각 · 펼친 문장의 줄. */
final class NoticeLines {
    /** 요약 속 경로를 줄이는 폭(코드 포인트). 카드 한 줄에 문장 앞부분과 함께 들어가는 길이다. */
    static final int PATH_WIDTH = 24;

    private static final DateTimeFormatter TODAY = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter THIS_YEAR = DateTimeFormatter.ofPattern("MM.dd HH:mm");
    private static final DateTimeFormatter OTHER_YEAR = DateTimeFormatter.ofPattern("yy.MM.dd HH:mm");

    private NoticeLines() {}

    /** 첫 줄, 경로는 가운데를 줄여서({@code /tmp/…/git_tab2.py}). 넘치는 끝은 카드의 글자 칸이 말줄임으로 자른다. */
    static String summary(NoticeEntry entry) {
        String text = entry.text();
        int newline = text.indexOf('\n');
        String first = newline < 0 ? text : text.substring(0, newline);
        return entry.path()
                .filter(first::contains)
                .map(path -> first.replace(path, PathEllipsis.fit(path, PATH_WIDTH)))
                .orElse(first);
    }

    /** 오늘이면 시:분, 올해 다른 날이면 월.일 시:분, 다른 해면 연.월.일 시:분. */
    static String time(Instant at, Instant now, ZoneId zone) {
        ZonedDateTime when = at.atZone(zone);
        LocalDate today = now.atZone(zone).toLocalDate();
        if (when.toLocalDate().equals(today)) {
            return TODAY.format(when);
        }
        return (when.getYear() == today.getYear() ? THIS_YEAR : OTHER_YEAR).format(when);
    }

    /**
     * 펼친 문장의 줄: 줄바꿈 문자로 나누고, 낱말 사이에서 {@code width} 에 맞게 바꾸고({@link WordWrap}), 그래도 넘치는 낱말(긴 경로)은 폭에 맞게
     * 쪼갠다.
     */
    static List<String> wrap(String text, int width, ToIntFunction<String> measure) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            for (String line : WordWrap.lines(paragraph, width, measure)) {
                split(line, width, measure, lines);
            }
        }
        return List.copyOf(lines);
    }

    // 폭보다 넓은 줄을 코드 포인트 단위로 자른다. 한 글자도 안 들어가면 한 글자씩
    private static void split(String line, int width, ToIntFunction<String> measure, List<String> into) {
        String rest = line;
        while (measure.applyAsInt(rest) > width) {
            int end = rest.offsetByCodePoints(0, 1);
            while (end < rest.length()) {
                int next = rest.offsetByCodePoints(end, 1);
                if (measure.applyAsInt(rest.substring(0, next)) > width) {
                    break;
                }
                end = next;
            }
            into.add(rest.substring(0, end));
            rest = rest.substring(end);
        }
        into.add(rest);
    }
}
