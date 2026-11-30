package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 대화 줄의 절대 날짜(시안 B, ADR-0006 개정 #203) — 오늘 14:05 · 올해 11.27 · 다른 해 25.11.27(순수, #219). */
class ConversationDatesTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    // 서울 2026-11-30 (월) 10:00
    private static final Instant NOW = Instant.parse("2026-11-30T01:00:00Z");

    @Test
    @DisplayName("같은 지역 날짜면 시각 HH:mm 이다 — UTC 로는 전날이어도 서울로 오늘이면 오늘이다")
    void todayShowsTime() {
        // when · then: 서울 2026-11-30 00:30 = UTC 11-29 15:30
        assertThat(ConversationDates.compact(Instant.parse("2026-11-29T15:30:00Z"), NOW, SEOUL))
                .isEqualTo("00:30");
        assertThat(ConversationDates.compact(Instant.parse("2026-11-30T05:05:00Z"), NOW, SEOUL))
                .isEqualTo("14:05");
    }

    @Test
    @DisplayName("올해의 다른 날은 MM.dd, 다른 해는 yy.MM.dd 다")
    void otherDaysShowDate() {
        // when · then
        assertThat(ConversationDates.compact(Instant.parse("2026-11-27T03:00:00Z"), NOW, SEOUL))
                .isEqualTo("11.27");
        assertThat(ConversationDates.compact(Instant.parse("2026-01-02T03:00:00Z"), NOW, SEOUL))
                .isEqualTo("01.02");
        assertThat(ConversationDates.compact(Instant.parse("2025-11-27T03:00:00Z"), NOW, SEOUL))
                .isEqualTo("25.11.27");
    }

    @Test
    @DisplayName("툴팁의 시각은 '2026-11-25 (수) 09:41' — 요일은 화면 언어로 쓴다")
    void fullTimestamp() {
        // given: 서울 2026-11-25 09:41
        Instant at = Instant.parse("2026-11-25T00:41:00Z");

        // when · then
        assertThat(ConversationDates.full(at, SEOUL, Locale.KOREAN)).isEqualTo("2026-11-25 (수) 09:41");
        assertThat(ConversationDates.full(at, SEOUL, Locale.ENGLISH)).isEqualTo("2026-11-25 (Wed) 09:41");
    }
}
