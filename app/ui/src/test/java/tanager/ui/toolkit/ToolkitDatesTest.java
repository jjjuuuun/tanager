package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 상세의 '수정' 날짜(#217, ADR-0006 개정 #203): 7일 이내는 상대, 그 뒤는 MM.dd, 다른 해는 yy.MM.dd. */
class ToolkitDatesTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    // 서울 2026-11-30 (월) 12:00
    private static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");

    private static String format(String modified) {
        return ToolkitDates.format(Instant.parse(modified), NOW, SEOUL);
    }

    @Test
    @DisplayName("오늘은 '오늘 HH:mm', 어제는 '어제 HH:mm'")
    void todayAndYesterday() {
        // then
        assertThat(format("2026-11-30T00:05:00Z")).isEqualTo("오늘 09:05");
        assertThat(format("2026-11-29T09:20:00Z")).isEqualTo("어제 18:20");
        // 서울 자정을 넘으면 어제다(UTC 날짜가 아니라 그 지역 날짜)
        assertThat(format("2026-11-29T14:59:00Z")).isEqualTo("어제 23:59");
    }

    @Test
    @DisplayName("2~6일 전은 'N일 전'")
    void daysAgo() {
        // then
        assertThat(format("2026-11-27T03:00:00Z")).isEqualTo("3일 전");
        assertThat(format("2026-11-24T03:00:00Z")).isEqualTo("6일 전");
    }

    @Test
    @DisplayName("7일 이상 전은 올해면 MM.dd, 다른 해면 yy.MM.dd")
    void absoluteAfterAWeek() {
        // then
        assertThat(format("2026-11-23T03:00:00Z")).isEqualTo("11.23");
        assertThat(format("2025-11-24T03:00:00Z")).isEqualTo("25.11.24");
    }

    @Test
    @DisplayName("미래 시각(시계 차이)은 오늘로 본다")
    void futureIsToday() {
        // then
        assertThat(format("2026-11-30T04:00:00Z")).isEqualTo("오늘 13:00");
    }
}
