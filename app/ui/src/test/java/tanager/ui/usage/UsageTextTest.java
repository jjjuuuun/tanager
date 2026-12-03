package tanager.ui.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.UsageReport;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.monitor.UsageLevel;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolUsage;
import tanager.domain.toolkit.UsageLimit;
import tanager.ui.i18n.Messages;

/** 사용률 막대의 글자(FR-TK-11, #326). */
class UsageTextTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    // 2026-12-02(수) 12:00 KST
    private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");
    private static final UsageText KO = new UsageText(Messages.of(Locale.KOREAN), SEOUL);
    private static final UsageText EN = new UsageText(Messages.of(Locale.ENGLISH), SEOUL);

    private static UsageLimit limit(UsageLimit.Window window, double ratio, Duration reset) {
        return new UsageLimit(window, ratio, Optional.of(NOW.plus(reset)));
    }

    private static UsageReport report(ShellEnvironment env, Duration age, UsageLimit... limits) {
        return new UsageReport(
                Optional.of(new ToolUsage(new ProviderId("claude-code"), env, NOW.minus(age), List.of(limits))));
    }

    @Test
    @DisplayName("줄마다 이름 · % · 초기화(요일 · 시각)와 단계, 아래에 환경 · 기준 시각")
    void rows() {
        // given
        UsageReport report = report(
                new ShellEnvironment.Wsl("Ubuntu"),
                Duration.ofMinutes(3),
                limit(UsageLimit.Window.FIVE_HOUR, 0.10, Duration.ofMinutes(3 * 60 + 5)),
                limit(UsageLimit.Window.SEVEN_DAY, 0.76, Duration.ofHours(54)));

        // when
        UsageText.Shown ko = KO.of(report, NOW).orElseThrow();
        UsageText.Shown en = EN.of(report, NOW).orElseThrow();

        // then
        assertThat(ko.rows())
                .containsExactly(
                        new UsageText.Row("5시간", 0.10, "10%", "수 15:05 초기화", Optional.of(UsageLevel.LOW)),
                        new UsageText.Row("주간", 0.76, "76%", "금 18:00 초기화", Optional.of(UsageLevel.HIGH)));
        assertThat(ko.basis()).isEqualTo("WSL · Ubuntu · 3분 전 기준");
        assertThat(en.rows().getFirst().reset()).isEqualTo("resets Wed 15:05");
        assertThat(en.rows().getLast().reset()).isEqualTo("resets Fri 18:00");
        assertThat(en.basis()).isEqualTo("WSL · Ubuntu · as of 3 min ago");
    }

    @Test
    @DisplayName("초기화까지 한 시간이 안 남아도 남은 시간이 아니라 같은 형식이다(#366)")
    void resetWithinAnHour() {
        // given
        UsageReport report = report(
                new ShellEnvironment.Windows(),
                Duration.ZERO,
                limit(UsageLimit.Window.FIVE_HOUR, 0.10, Duration.ofSeconds(30)),
                limit(UsageLimit.Window.SEVEN_DAY, 0.10, Duration.ofMinutes(59)));

        // when · then
        assertThat(KO.of(report, NOW).orElseThrow().rows())
                .extracting(UsageText.Row::reset)
                .containsExactly("수 12:00 초기화", "수 12:59 초기화");
        assertThat(EN.of(report, NOW).orElseThrow().rows())
                .extracting(UsageText.Row::reset)
                .containsExactly("resets Wed 12:00", "resets Wed 12:59");
    }

    @Test
    @DisplayName("초기화 시각이 지난 줄은 막대를 비우고 단계 없이 지났다고 밝힌다. 모르면 빈 글자다")
    void passedAndUnknownReset() {
        // given
        UsageReport report = report(
                new ShellEnvironment.Windows(),
                Duration.ZERO,
                limit(UsageLimit.Window.FIVE_HOUR, 0.95, Duration.ZERO),
                new UsageLimit(UsageLimit.Window.SEVEN_DAY, 0.95, Optional.empty()));

        // when
        List<UsageText.Row> rows = KO.of(report, NOW).orElseThrow().rows();

        // then
        assertThat(rows)
                .containsExactly(
                        new UsageText.Row("5시간", 0, "—", "초기화 시각이 지났다", Optional.empty()),
                        new UsageText.Row("주간", 0.95, "95%", "", Optional.of(UsageLevel.CRITICAL)));
    }

    @Test
    @DisplayName("기준 시각: 1분 안은 방금, 한 시간 안은 분, 하루 안은 시간, 그 뒤는 일. 미래 시각(시계 차이)은 방금이다")
    void age() {
        assertThat(KO.age(NOW.plusSeconds(90), NOW)).isEqualTo("방금 값");
        assertThat(KO.age(NOW.minusSeconds(59), NOW)).isEqualTo("방금 값");
        assertThat(KO.age(NOW.minusSeconds(3599), NOW)).isEqualTo("59분 전 기준");
        assertThat(KO.age(NOW.minusSeconds(3600), NOW)).isEqualTo("1시간 전 기준");
        assertThat(KO.age(NOW.minus(Duration.ofDays(2)), NOW)).isEqualTo("2일 전 기준");
    }

    @Test
    @DisplayName("읽은 값이 없으면 줄이 없다")
    void nothingRead() {
        assertThat(KO.of(UsageReport.none(), NOW)).isEmpty();
    }
}
