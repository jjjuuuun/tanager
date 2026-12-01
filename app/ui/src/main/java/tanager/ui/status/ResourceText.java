package tanager.ui.status;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import tanager.application.port.in.ResourceReport;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.ProbeError;
import tanager.domain.monitor.DiskUsage;
import tanager.domain.monitor.ResourceSample;
import tanager.domain.monitor.Thresholds;
import tanager.domain.monitor.Usage;
import tanager.domain.monitor.UsageBands;
import tanager.domain.monitor.UsageLevel;
import tanager.domain.monitor.WslUsage;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;

/**
 * 리소스 보고 → 상태줄 항목(순수, FR-MON-01~03, #188). 항목마다 무엇의 사용량인지 명칭(CPU · 메모리 · 디스크)과 값을 따로 준다 — 화면은 명칭 →
 * 그래프 → 값 순이다(#269, #290). WSL 항목은 한 줄 오른쪽 WSL 묶음에 태그("WSL 배포판") · CPU · 메모리 · 디스크 순으로 놓인다(#286, #290,
 * #295). WSL CPU 는 첫 표본에 값이 없어 그때는 빠진다.
 * 메모리 · 디스크 값은 사용/전체 뒤 괄호에 사용 비율이다(10.3/15.7 GB (66%), #313) — 좁을 때는 괄호를 뺀 줄인 값을 쓴다({@link StatusFit}).
 * 퍼센트는 정수, GB · MB 는 소수 한 자리이고 100 이상이면 정수다. 단위는 전체 크기로 고른다(1 GB 미만이면 MB). 1 GB = 2^30 바이트 — 작업
 * 관리자 · 탐색기와 같은 값이 나온다. 값 항목의 툴팁에는 단계(낮음 · 보통 · 높음 · 위험)와 그 경계가 있다(#295).
 */
final class ResourceText {
    private static final long MIB = 1024L * 1024;
    private static final long GIB = 1024L * MIB;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private ResourceText() {}

    /** 보일 항목들(CPU → 메모리 → 디스크 → WSL 순). 끈 항목과 표본에 없는 항목은 빠진다. {@code zone} 은 마지막 갱신 시각을 보일 시간대다. */
    static List<ItemText> format(ResourceReport report, Locale locale, ZoneId zone) {
        return new Writer(Messages.of(locale), report.sample().at(), zone, report.thresholds()).items(report);
    }

    private record Amount(String used, String total, String available, String unit) {}

    private record Writer(Messages messages, Instant at, ZoneId zone, Thresholds thresholds) {

        String t(Msg msg, Object... args) {
            return messages.text(msg, args);
        }

        List<ItemText> items(ResourceReport report) {
            ResourceSample sample = report.sample();
            List<ItemText> items = new ArrayList<>();
            if (report.items().contains(MonitorItem.CPU)) {
                items.add(cpu(sample, report.levels().cpu()));
            }
            if (report.items().contains(MonitorItem.MEMORY)) {
                items.add(memory(
                        sample.memory(), report.levels().memory(), sample.wsl().isPresent()));
            }
            if (report.items().contains(MonitorItem.DISK) && sample.disk().isPresent()) {
                items.add(disk(sample.disk().get(), level(report.levels().disk())));
            }
            if (report.items().contains(MonitorItem.WSL)) {
                report.wslUnavailable().ifPresent(error -> items.add(wslUnavailable(error)));
                sample.wsl().ifPresent(wsl -> {
                    items.add(wslName(wsl));
                    wsl.cpuLoad()
                            .ifPresent(load -> items.add(wslCpu(
                                    wsl.distro(), load, level(report.levels().wslCpu()))));
                    items.add(wslMemory(wsl, level(report.levels().wslMemory())));
                    items.add(wslDisk(wsl, level(report.levels().wslDisk())));
                });
            }
            return List.copyOf(items);
        }

        ItemText cpu(ResourceSample sample, UsageLevel level) {
            long percent = Math.round(sample.cpuLoad() * 100);
            return item(
                    MonitorItem.CPU,
                    Slot.CPU,
                    t(Msg.STATUS_MENU_CPU),
                    t(Msg.STATUS_CPU, percent),
                    t(Msg.STATUS_CPU, percent),
                    level,
                    true,
                    List.of(
                            t(Msg.STATUS_TIP_CORES, percent, sample.cores()),
                            cpuScale(level),
                            t(Msg.STATUS_TIP_GRAPH)));
        }

        // WSL 값이 같이 보일 때만 Windows 라고 밝힌다 — WSL 은 Windows 에만 있다. 그 밖에는 OS 를 모른다
        ItemText memory(Usage memory, UsageLevel level, boolean wslShown) {
            Amount a = amount(memory);
            String name = t(Msg.STATUS_MENU_MEMORY);
            String brief = t(Msg.STATUS_MEMORY, a.used(), a.total(), a.unit());
            String value = withPercent(brief, memory);
            String whose = t(wslShown ? Msg.STATUS_TIP_MEMORY_WINDOWS : Msg.STATUS_TIP_MEMORY);
            return item(
                    MonitorItem.MEMORY,
                    Slot.MEMORY,
                    name,
                    value,
                    brief,
                    level,
                    true,
                    List.of(
                            whose,
                            name + " " + value,
                            available(a),
                            scale(level, thresholds.memory()),
                            t(Msg.STATUS_TIP_GRAPH)));
        }

        ItemText disk(DiskUsage disk, UsageLevel level) {
            Amount a = amount(disk.usage());
            String brief = t(Msg.STATUS_DISK, driveName(disk.root()), a.used(), a.total(), a.unit());
            List<String> lines = List.of(
                    t(Msg.STATUS_TIP_DRIVE, disk.root()), used(a), available(a), scale(level, thresholds.disk()));
            return item(
                    MonitorItem.DISK,
                    Slot.DISK,
                    t(Msg.STATUS_MENU_DISK),
                    withPercent(brief, disk.usage()),
                    brief,
                    level,
                    false,
                    lines);
        }

        ItemText wslName(WslUsage wsl) {
            return item(
                    MonitorItem.WSL,
                    Slot.WSL_TAG,
                    t(Msg.STATUS_WSL_NAME, wsl.distro()),
                    "",
                    "",
                    UsageLevel.LOW,
                    false,
                    List.of(t(Msg.STATUS_TIP_WSL_GROUP, wsl.distro())));
        }

        ItemText wslCpu(String distro, double load, UsageLevel level) {
            long percent = Math.round(load * 100);
            List<String> lines = List.of(
                    t(Msg.STATUS_TIP_WSL_CPU, distro),
                    t(Msg.STATUS_TIP_WSL_HOST_CPU),
                    scale(level, thresholds.cpu()),
                    t(Msg.STATUS_TIP_GRAPH));
            return item(
                    MonitorItem.WSL,
                    Slot.WSL_CPU,
                    t(Msg.STATUS_MENU_CPU),
                    t(Msg.STATUS_CPU, percent),
                    t(Msg.STATUS_CPU, percent),
                    level,
                    true,
                    lines);
        }

        ItemText wslMemory(WslUsage wsl, UsageLevel level) {
            Amount a = amount(wsl.vmMemory());
            String brief = t(Msg.STATUS_MEMORY, a.used(), a.total(), a.unit());
            List<String> lines = List.of(
                    t(Msg.STATUS_TIP_WSL_MEMORY, wsl.distro()),
                    t(Msg.STATUS_TIP_WSL_HOST_MEMORY),
                    used(a),
                    available(a),
                    scale(level, thresholds.memory()),
                    t(Msg.STATUS_TIP_GRAPH));
            return item(
                    MonitorItem.WSL,
                    Slot.WSL_MEMORY,
                    t(Msg.STATUS_MENU_MEMORY),
                    withPercent(brief, wsl.vmMemory()),
                    brief,
                    level,
                    true,
                    lines);
        }

        ItemText wslDisk(WslUsage wsl, UsageLevel level) {
            Amount a = amount(wsl.rootDisk());
            String brief = t(Msg.STATUS_WSL_DISK, a.used(), a.total(), a.unit());
            List<String> lines = List.of(
                    t(Msg.STATUS_TIP_WSL_DISK, wsl.distro()), used(a), available(a), scale(level, thresholds.disk()));
            return item(
                    MonitorItem.WSL,
                    Slot.WSL_DISK,
                    t(Msg.STATUS_MENU_DISK),
                    withPercent(brief, wsl.rootDisk()),
                    brief,
                    level,
                    false,
                    lines);
        }

        ItemText wslUnavailable(ProbeError error) {
            String reason = t(Msg.STATUS_WSL_UNAVAILABLE, reason(error));
            return item(
                    MonitorItem.WSL,
                    Slot.WSL_TAG,
                    t(Msg.STATUS_WSL_NONE),
                    "",
                    "",
                    UsageLevel.LOW,
                    false,
                    List.of(reason));
        }

        String reason(ProbeError error) {
            return switch (error) {
                case ProbeError.TimedOut(var after) -> t(Msg.STATUS_WSL_TIMED_OUT, after.toMillis());
                case ProbeError.Failed(String reason) -> t(Msg.STATUS_WSL_FAILED, reason);
                case ProbeError.Unreadable(String reason) -> t(Msg.STATUS_WSL_UNREADABLE, reason);
                case ProbeError.Unsupported() -> t(Msg.STATUS_WSL_UNSUPPORTED);
            };
        }

        // 항목마다 붙는 줄: 경고 · 마지막 갱신 · 누르기 안내
        ItemText item(
                MonitorItem item,
                Slot slot,
                String name,
                String value,
                String brief,
                UsageLevel level,
                boolean graph,
                List<String> details) {
            List<String> lines = new ArrayList<>(details);
            if (level == UsageLevel.CRITICAL) {
                lines.add(t(Msg.STATUS_TIP_WARN));
            }
            lines.add(t(Msg.STATUS_TIP_UPDATED, TIME.format(at.atZone(zone))));
            lines.add(t(Msg.STATUS_TIP_CLICK));
            return new ItemText(item, slot, name, value, brief, level, graph, lines);
        }

        // 단계와 경계: 단계 보통 — 보통 50% · 높음 75% · 위험 85% 부터
        String scale(UsageLevel level, double threshold) {
            UsageBands b = UsageBands.of(threshold);
            return t(
                    Msg.STATUS_TIP_LEVEL,
                    levelName(level),
                    percent(b.moderate()),
                    percent(b.high()),
                    percent(b.critical()));
        }

        // CPU 의 위험은 지속 시간을 채워야 한다(CpuWindow)
        String cpuScale(UsageLevel level) {
            UsageBands b = UsageBands.of(thresholds.cpu());
            return t(
                    Msg.STATUS_TIP_LEVEL_CPU,
                    levelName(level),
                    percent(b.moderate()),
                    percent(b.high()),
                    percent(b.critical()),
                    thresholds.cpuSustain().toSeconds());
        }

        String levelName(UsageLevel level) {
            return t(
                    switch (level) {
                        case LOW -> Msg.STATUS_LEVEL_LOW;
                        case MODERATE -> Msg.STATUS_LEVEL_MODERATE;
                        case HIGH -> Msg.STATUS_LEVEL_HIGH;
                        case CRITICAL -> Msg.STATUS_LEVEL_CRITICAL;
                    });
        }

        // 9.1/31.8 GB → 9.1/31.8 GB (29%). 비율은 반올림한 표시 값이 아니라 바이트로 잰다
        String withPercent(String brief, Usage usage) {
            return t(Msg.STATUS_WITH_PERCENT, brief, percent(usage.ratio()));
        }

        String used(Amount a) {
            return t(Msg.STATUS_TIP_USED, a.used(), a.total(), a.unit());
        }

        String available(Amount a) {
            return t(Msg.STATUS_TIP_AVAILABLE, a.available(), a.unit());
        }

        Amount amount(Usage usage) {
            boolean gigabytes = usage.total() >= GIB;
            long unit = gigabytes ? GIB : MIB;
            return new Amount(
                    number(usage.used(), unit),
                    number(usage.total(), unit),
                    number(usage.total() - usage.used(), unit),
                    t(gigabytes ? Msg.STATUS_UNIT_GB : Msg.STATUS_UNIT_MB));
        }
    }

    private static UsageLevel level(Optional<UsageLevel> level) {
        return level.orElse(UsageLevel.LOW);
    }

    private static long percent(double ratio) {
        return Math.round(ratio * 100);
    }

    // 100 이상은 소수점이 상태줄 폭만 늘리고 읽는 데 보탬이 안 된다(1006.9 → 1007)
    private static String number(long bytes, long unit) {
        double value = (double) bytes / unit;
        return value >= 99.95 ? Long.toString(Math.round(value)) : String.format(Locale.ROOT, "%.1f", value);
    }

    // C:\ → C: (상태줄은 짧게, 툴팁은 경로 그대로). WSL 의 / 는 그대로
    private static String driveName(String root) {
        return root.length() > 1 && root.endsWith("\\") ? root.substring(0, root.length() - 1) : root;
    }
}
