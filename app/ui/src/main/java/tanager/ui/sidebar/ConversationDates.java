package tanager.ui.sidebar;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Objects;

/**
 * 대화 줄의 절대 날짜(시안 B, ADR-0006 개정 #203). 그 지역 날짜로 오늘은 {@code HH:mm}, 올해는 {@code MM.dd}, 다른 해는 {@code
 * yy.MM.dd}. 툴팁은 {@code yyyy-MM-dd (요일) HH:mm}. 순수.
 */
final class ConversationDates {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter THIS_YEAR = DateTimeFormatter.ofPattern("MM.dd");
    private static final DateTimeFormatter OTHER_YEAR = DateTimeFormatter.ofPattern("yy.MM.dd");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private ConversationDates() {}

    /** 줄 오른쪽의 짧은 날짜. */
    static String compact(Instant at, Instant now, ZoneId zone) {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(zone, "zone");
        ZonedDateTime local = at.atZone(zone);
        LocalDate today = now.atZone(zone).toLocalDate();
        if (local.toLocalDate().equals(today)) {
            return local.format(TIME);
        }
        return local.format(local.getYear() == today.getYear() ? THIS_YEAR : OTHER_YEAR);
    }

    /** 툴팁의 시각. 요일은 {@code locale} 이 한국어면 한국어, 그 밖은 영어 — 화면 번들과 같은 규칙이다. */
    static String full(Instant at, ZoneId zone, Locale locale) {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(locale, "locale");
        ZonedDateTime local = at.atZone(zone);
        Locale weekday = "ko".equals(locale.getLanguage()) ? Locale.KOREAN : Locale.ENGLISH;
        return local.format(DAY) + " (" + local.getDayOfWeek().getDisplayName(TextStyle.SHORT, weekday) + ") "
                + local.format(TIME);
    }
}
