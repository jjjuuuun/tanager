package tanager.ui.toolkit;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import tanager.ui.i18n.Msg;

/**
 * 상세의 '수정' 날짜(ADR-0006 개정 #203). 그 지역 날짜로 오늘 · 어제는 {@code 오늘 HH:mm} · {@code 어제 HH:mm}, 2~6일 전은 {@code N일 전},
 * 그 뒤는 올해면 {@code MM.dd}, 다른 해면 {@code yy.MM.dd}. 미래 시각(시계 차이)은 오늘로 본다. 순수.
 */
public final class ToolkitDates {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter THIS_YEAR = DateTimeFormatter.ofPattern("MM.dd");
    private static final DateTimeFormatter OTHER_YEAR = DateTimeFormatter.ofPattern("yy.MM.dd");
    private static final int RELATIVE_DAYS = 7;

    private ToolkitDates() {}

    public static String format(Instant modified, Instant now, ZoneId zone) {
        Objects.requireNonNull(modified, "modified");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(zone, "zone");
        ZonedDateTime at = modified.atZone(zone);
        LocalDate today = now.atZone(zone).toLocalDate();
        long days = Math.max(0, ChronoUnit.DAYS.between(at.toLocalDate(), today));
        if (days == 0) {
            return Msg.TOOLKIT_DATE_TODAY.text(at.format(TIME));
        }
        if (days == 1) {
            return Msg.TOOLKIT_DATE_YESTERDAY.text(at.format(TIME));
        }
        if (days < RELATIVE_DAYS) {
            return Msg.TOOLKIT_DATE_DAYS_AGO.text(days);
        }
        return at.format(at.getYear() == today.getYear() ? THIS_YEAR : OTHER_YEAR);
    }
}
