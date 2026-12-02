package tanager.ui.usage;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.UsageReport;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.monitor.UsageLevel;
import tanager.domain.toolkit.ToolUsage;
import tanager.domain.toolkit.UsageLimit;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;

/** 사용률 보고 → 막대 줄과 기준 시각(순수, FR-TK-11, #326). */
final class UsageText {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Duration DAY = Duration.ofDays(1);

    private final Messages messages;
    private final Locale weekdays;
    private final ZoneId zone;

    /**
     * 막대 한 줄.
     *
     * @param ratio 막대를 채울 비율
     * @param percent 막대 옆 글자
     * @param reset 초기화 안내(모르면 빈 글자)
     * @param level 단계. 초기화 시각이 지난 값이면 empty
     */
    record Row(String name, double ratio, String percent, String reset, Optional<UsageLevel> level) {}

    /** 보일 줄들과 "어디 · 언제 기준". */
    record Shown(List<Row> rows, String basis) {}

    UsageText(Messages messages, Locale locale, ZoneId zone) {
        this.messages = Objects.requireNonNull(messages, "messages");
        this.weekdays = "ko".equals(locale.getLanguage()) ? Locale.KOREAN : Locale.ENGLISH;
        this.zone = Objects.requireNonNull(zone, "zone");
    }

    Optional<Shown> of(UsageReport report, Instant now) {
        return report.shown().map(usage -> shown(usage, now));
    }

    private Shown shown(ToolUsage usage, Instant now) {
        List<Row> rows = new ArrayList<>();
        for (UsageLimit limit : usage.limits()) {
            rows.add(row(limit, now));
        }
        return new Shown(rows, environment(usage.env()) + " · " + age(usage.at(), now));
    }

    private Row row(UsageLimit limit, Instant now) {
        String name = messages.text(
                switch (limit.window()) {
                    case FIVE_HOUR -> Msg.USAGE_FIVE_HOUR;
                    case SEVEN_DAY -> Msg.USAGE_SEVEN_DAY;
                });
        if (limit.passed(now)) {
            return new Row(
                    name, 0, messages.text(Msg.USAGE_UNKNOWN), messages.text(Msg.USAGE_RESET_PASSED), Optional.empty());
        }
        return new Row(
                name,
                limit.ratio(),
                messages.text(Msg.USAGE_PERCENT, Math.round(limit.ratio() * 100)),
                limit.resetsAt().map(at -> reset(at, now)).orElse(""),
                Optional.of(UsageReport.level(limit.ratio())));
    }

    private String reset(Instant at, Instant now) {
        Duration left = Duration.between(now, at);
        if (left.compareTo(DAY) >= 0) {
            ZonedDateTime local = at.atZone(zone);
            return messages.text(
                    Msg.USAGE_RESET_AT,
                    local.getDayOfWeek().getDisplayName(TextStyle.SHORT, weekdays),
                    local.format(TIME));
        }
        long minutes = Math.max(1, left.toMinutes());
        return minutes < 60
                ? messages.text(Msg.USAGE_RESET_MINUTES, minutes)
                : messages.text(Msg.USAGE_RESET_HOURS, minutes / 60, minutes % 60);
    }

    /** "3분 전 기준". 미래 시각(시계 차이)은 방금으로 본다. */
    String age(Instant at, Instant now) {
        long minutes = Duration.between(at, now).toMinutes();
        if (minutes < 1) {
            return messages.text(Msg.USAGE_AGE_NOW);
        }
        if (minutes < 60) {
            return messages.text(Msg.USAGE_AGE_MINUTES, minutes);
        }
        long hours = minutes / 60;
        return hours < 24 ? messages.text(Msg.USAGE_AGE_HOURS, hours) : messages.text(Msg.USAGE_AGE_DAYS, hours / 24);
    }

    /** 환경 이름 — 사이드바와 같은 모양. */
    static String environment(ShellEnvironment env) {
        return switch (env) {
            case ShellEnvironment.Wsl(String distro) -> "WSL · " + distro;
            case ShellEnvironment.Windows _ -> "Windows";
        };
    }
}
