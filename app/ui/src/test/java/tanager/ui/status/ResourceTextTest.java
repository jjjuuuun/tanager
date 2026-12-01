package tanager.ui.status;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ResourceReport;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.ProbeError;
import tanager.domain.monitor.DiskUsage;
import tanager.domain.monitor.ResourceLevels;
import tanager.domain.monitor.ResourceSample;
import tanager.domain.monitor.Thresholds;
import tanager.domain.monitor.Usage;
import tanager.domain.monitor.UsageLevel;
import tanager.domain.monitor.WslUsage;

/** 상태줄 리소스 항목의 글자 · 경고 단계 · 툴팁(순수, FR-MON-01~03, #188). */
class ResourceTextTest {
    static final long GIB = 1024L * 1024 * 1024;
    static final long MIB = 1024L * 1024;
    private static final ZoneId UTC = ZoneOffset.UTC;
    // 1970-01-01 14:03:21 UTC
    static final Instant AT = Instant.ofEpochSecond(14 * 3600 + 3 * 60 + 21);

    static Usage gb(double used, double total) {
        return new Usage(Math.round(used * GIB), Math.round(total * GIB));
    }

    static ResourceSample host(double cpu, Usage memory) {
        return new ResourceSample(AT, cpu, 8, memory, Optional.empty(), Optional.empty());
    }

    static ResourceLevels normal() {
        return new ResourceLevels(
                UsageLevel.LOW, UsageLevel.LOW, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    }

    static ResourceReport report(ResourceSample sample, ResourceLevels levels, Set<MonitorItem> items) {
        return new ResourceReport(sample, levels, items, Optional.empty(), Thresholds.DEFAULT);
    }

    static ResourceReport full() {
        ResourceSample sample = new ResourceSample(
                AT,
                0.23,
                8,
                gb(9.1, 31.8),
                Optional.of(new DiskUsage("C:\\", gb(210, 476))),
                Optional.of(new WslUsage("Ubuntu", gb(3.2, 16), gb(41, 1007), Optional.of(0.12))));
        ResourceLevels levels = new ResourceLevels(
                UsageLevel.LOW,
                UsageLevel.LOW,
                Optional.of(UsageLevel.LOW),
                Optional.of(UsageLevel.LOW),
                Optional.of(UsageLevel.LOW),
                Optional.of(UsageLevel.LOW));
        return report(sample, levels, EnumSet.allOf(MonitorItem.class));
    }

    private static List<String> texts(List<ItemText> items) {
        return items.stream().map(ItemText::text).toList();
    }

    private static ItemText only(List<ItemText> items, MonitorItem item) {
        List<ItemText> found = items.stream().filter(i -> i.item() == item).toList();
        assertThat(found).hasSize(1);
        return found.getFirst();
    }

    @Test
    @DisplayName("CPU 는 정수 퍼센트, 메모리는 이름표 뒤에 사용/전체 GB 소수 한 자리와 괄호 속 정수 퍼센트다 — 한국어 · 영어")
    void cpuAndMemoryText() {
        // given
        ResourceReport report =
                report(host(0.23, gb(9.1, 31.8)), normal(), EnumSet.of(MonitorItem.CPU, MonitorItem.MEMORY));

        // when
        List<ItemText> ko = ResourceText.format(report, Locale.KOREA, UTC);
        List<ItemText> en = ResourceText.format(report, Locale.US, UTC);

        // then
        assertThat(texts(ko)).containsExactly("CPU 23%", "메모리 9.1/31.8 GB (29%)");
        assertThat(texts(en)).containsExactly("CPU 23%", "Memory 9.1/31.8 GB (29%)");
    }

    @Test
    @DisplayName("메모리가 위험이면 그 항목만 위험이고 툴팁에 사용 가능 메모리가 있다. CPU · 메모리는 그래프를 단다(#286)")
    void memoryWarn() {
        // given
        ResourceLevels levels = new ResourceLevels(
                UsageLevel.LOW,
                UsageLevel.CRITICAL,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
        ResourceReport report = report(host(0.23, gb(28, 32)), levels, EnumSet.of(MonitorItem.CPU, MonitorItem.MEMORY));

        // when
        List<ItemText> items = ResourceText.format(report, Locale.KOREA, UTC);

        // then
        ItemText memory = only(items, MonitorItem.MEMORY);
        assertThat(memory.level()).isEqualTo(UsageLevel.CRITICAL);
        assertThat(memory.graph()).isTrue();
        assertThat(memory.tooltip()).contains("사용 가능 4.0 GB", "사용량이 많다 — 경고 기준을 넘었다");
        assertThat(only(items, MonitorItem.CPU).level()).isEqualTo(UsageLevel.LOW);
        assertThat(only(items, MonitorItem.CPU).graph()).isTrue();
    }

    @Test
    @DisplayName("값 항목의 툴팁에 단계 이름과 경계가 있다 — CPU 의 위험은 지속 시간까지(#295)")
    void levelTooltip() {
        // given
        ResourceLevels levels = new ResourceLevels(
                UsageLevel.HIGH,
                UsageLevel.MODERATE,
                Optional.of(UsageLevel.CRITICAL),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
        ResourceSample sample = new ResourceSample(
                AT, 0.8, 8, gb(20, 32), Optional.of(new DiskUsage("C:\\", gb(450, 476))), Optional.empty());
        ResourceReport report = report(sample, levels, EnumSet.allOf(MonitorItem.class));

        // when
        List<ItemText> ko = ResourceText.format(report, Locale.KOREA, UTC);
        List<ItemText> en = ResourceText.format(report, Locale.US, UTC);

        // then
        assertThat(only(ko, MonitorItem.CPU).tooltip()).contains("단계 높음 — 보통 50% · 높음 75% · 위험 90% 가 10초 이어지면");
        assertThat(only(ko, MonitorItem.MEMORY).tooltip()).contains("단계 보통 — 보통 50% · 높음 75% · 위험 85% 부터");
        assertThat(only(ko, MonitorItem.DISK).tooltip())
                .contains("단계 위험 — 보통 50% · 높음 75% · 위험 90% 부터", "사용량이 많다 — 경고 기준을 넘었다");
        assertThat(only(en, MonitorItem.MEMORY).tooltip())
                .contains("Level moderate — moderate from 50%, high from 75%, critical from 85%");
        assertThat(only(en, MonitorItem.CPU).tooltip())
                .contains("Level high — moderate from 50%, high from 75%, critical at 90% for 10 s");
    }

    @Test
    @DisplayName("임계값이 75% 아래면 툴팁의 높음 경계도 임계값으로 내려온다")
    void levelTooltipLowThreshold() {
        // given
        ResourceReport report = new ResourceReport(
                host(0.55, gb(20, 32)),
                normal(),
                EnumSet.of(MonitorItem.MEMORY),
                Optional.empty(),
                new Thresholds(0.9, Duration.ofSeconds(10), 0.6, 0.9));

        // when
        ItemText memory = only(ResourceText.format(report, Locale.KOREA, UTC), MonitorItem.MEMORY);

        // then
        assertThat(memory.tooltip()).contains("단계 낮음 — 보통 50% · 높음 60% · 위험 60% 부터");
    }

    @Test
    @DisplayName("메모리 툴팁: WSL 값이 같이 보이면 Windows 전체 메모리라고 밝히고, 아니면 컴퓨터 전체 메모리다(#286)")
    void memoryTooltipNamesWindows() {
        // when
        ItemText withWsl = only(ResourceText.format(full(), Locale.KOREA, UTC), MonitorItem.MEMORY);
        ItemText withWslEn = only(ResourceText.format(full(), Locale.US, UTC), MonitorItem.MEMORY);
        ItemText alone = only(
                ResourceText.format(
                        report(host(0.23, gb(9.1, 31.8)), normal(), EnumSet.allOf(MonitorItem.class)),
                        Locale.KOREA,
                        UTC),
                MonitorItem.MEMORY);

        // then
        assertThat(withWsl.tooltip().getFirst()).isEqualTo("Windows 전체 메모리 — WSL 이 쓰는 메모리는 오른쪽 WSL 묶음에 따로 보인다");
        assertThat(withWslEn.tooltip().getFirst())
                .isEqualTo(
                        "Total Windows memory — memory used by WSL is shown separately in the WSL group on the right");
        assertThat(alone.tooltip().getFirst()).isEqualTo("컴퓨터 전체 메모리");
        assertThat(alone.tooltip()).contains("메모리 9.1/31.8 GB (29%)", "작은 그래프는 최근 사용률 변화다 (0~100%)");
    }

    @Test
    @DisplayName("툴팁: CPU 는 코어 수, 모든 항목은 마지막 갱신 시각(현지 시각)을 보인다")
    void tooltipDetails() {
        // when
        List<ItemText> items = ResourceText.format(full(), Locale.KOREA, UTC);

        // then
        assertThat(only(items, MonitorItem.CPU).tooltip()).contains("CPU 사용률 23% · 코어 8개");
        for (ItemText item : items) {
            assertThat(item.tooltip()).as(item.text()).contains("마지막 갱신 14:03:21");
            assertThat(item.tooltip()).as(item.text()).doesNotContain("사용량이 많다 — 경고 기준을 넘었다");
        }
    }

    @Test
    @DisplayName("디스크는 '디스크' 이름표 · 드라이브 이름 · 사용/전체 (비율), 툴팁에 드라이브 경로와 사용/전체 · 사용 가능 용량을 보인다(#269)")
    void diskText() {
        // when
        ItemText disk = only(ResourceText.format(full(), Locale.KOREA, UTC), MonitorItem.DISK);
        ItemText en = only(ResourceText.format(full(), Locale.US, UTC), MonitorItem.DISK);

        // then: 210 / 476 = 44.1%
        assertThat(disk.text()).isEqualTo("디스크 C: 210/476 GB (44%)");
        assertThat(en.text()).isEqualTo("Disk C: 210/476 GB (44%)");
        assertThat(disk.tooltip()).contains("드라이브 C:\\", "210/476 GB 사용 중", "사용 가능 266 GB");
        assertThat(disk.graph()).isFalse();
    }

    @Test
    @DisplayName("WSL 값이 있으면 'WSL 배포판' 이름표 · CPU · 메모리 · 디스크가 순서대로 나온다 — CPU · 메모리에 그래프(#269, #286, #295)")
    void wslItems() {
        // when
        List<ItemText> items = ResourceText.format(full(), Locale.KOREA, UTC);
        List<ItemText> en = ResourceText.format(full(), Locale.US, UTC);

        // then: 100 이상은 정수로 줄인다
        assertThat(texts(items))
                .containsExactly(
                        "CPU 23%",
                        "메모리 9.1/31.8 GB (29%)",
                        "디스크 C: 210/476 GB (44%)",
                        "WSL Ubuntu",
                        "CPU 12%",
                        "메모리 3.2/16.0 GB (20%)",
                        "디스크 41.0/1007 GB (4%)");
        assertThat(texts(en))
                .containsExactly(
                        "CPU 23%",
                        "Memory 9.1/31.8 GB (29%)",
                        "Disk C: 210/476 GB (44%)",
                        "WSL Ubuntu",
                        "CPU 12%",
                        "Memory 3.2/16.0 GB (20%)",
                        "Disk 41.0/1007 GB (4%)");
        List<ItemText> wsl =
                items.stream().filter(i -> i.item() == MonitorItem.WSL).toList();
        assertThat(wsl).hasSize(4);
        assertThat(wsl.getFirst().tooltip()).contains("WSL Ubuntu — 이 묶음은 WSL 이 쓰는 CPU · 메모리와 리눅스 디스크다");
        assertThat(wsl.get(1).slot()).isEqualTo(Slot.WSL_CPU);
        assertThat(wsl.get(1).tooltip())
                .contains("WSL 안에서 본 CPU 사용률 — Ubuntu 등 모든 배포판이 함께 쓴다", "단계 낮음 — 보통 50% · 높음 75% · 위험 90% 부터");
        assertThat(wsl.get(2).tooltip())
                .contains(
                        "WSL 이 쓰는 메모리 — Ubuntu 등 모든 배포판이 함께 쓴다",
                        "왼쪽 Windows 묶음의 메모리는 Windows 전체 값이다",
                        "3.2/16.0 GB 사용 중",
                        "사용 가능 12.8 GB");
        assertThat(wsl).extracting(ItemText::graph).containsExactly(false, true, true, false);
        assertThat(wsl.getLast().tooltip()).contains("WSL Ubuntu 의 리눅스 디스크(/)", "41.0/1007 GB 사용 중", "사용 가능 966 GB");
    }

    @Test
    @DisplayName("항목은 명칭과 값으로 나뉜다 — 화면은 명칭 → 그래프 → 값 순으로 놓는다. WSL 묶음의 태그는 값이 없다(#290)")
    void nameThenValue() {
        // when
        List<ItemText> items = ResourceText.format(full(), Locale.KOREA, UTC);

        // then
        assertThat(items)
                .extracting(ItemText::name)
                .containsExactly("CPU", "메모리", "디스크", "WSL Ubuntu", "CPU", "메모리", "디스크");
        assertThat(items)
                .extracting(ItemText::value)
                .containsExactly(
                        "23%",
                        "9.1/31.8 GB (29%)",
                        "C: 210/476 GB (44%)",
                        "",
                        "12%",
                        "3.2/16.0 GB (20%)",
                        "41.0/1007 GB (4%)");
        assertThat(items)
                .extracting(ItemText::slot)
                .containsExactly(
                        Slot.CPU, Slot.MEMORY, Slot.DISK, Slot.WSL_TAG, Slot.WSL_CPU, Slot.WSL_MEMORY, Slot.WSL_DISK);
        assertThat(only(ResourceText.format(full(), Locale.US, UTC), MonitorItem.MEMORY)
                        .name())
                .isEqualTo("Memory");
    }

    @Test
    @DisplayName("좁을 때 쓰는 줄인 값은 메모리 · 디스크의 괄호 퍼센트를 뺀 사용/전체다. CPU · 태그는 값 그대로다(#313)")
    void briefValue() {
        // when
        List<ItemText> ko = ResourceText.format(full(), Locale.KOREA, UTC);
        List<ItemText> en = ResourceText.format(full(), Locale.US, UTC);

        // then
        assertThat(ko)
                .extracting(ItemText::brief)
                .containsExactly("23%", "9.1/31.8 GB", "C: 210/476 GB", "", "12%", "3.2/16.0 GB", "41.0/1007 GB");
        assertThat(en)
                .extracting(ItemText::brief)
                .containsExactly("23%", "9.1/31.8 GB", "C: 210/476 GB", "", "12%", "3.2/16.0 GB", "41.0/1007 GB");
    }

    @Test
    @DisplayName("퍼센트는 바이트 비율의 정수 반올림이고, WSL 디스크 전체(1007 GB 상한)와 사용 가능 계산은 그대로다(#313)")
    void percentRounding() {
        // given: 435/456 GB = 95.4% · 91/1007 GB = 9.0%
        ResourceSample sample = new ResourceSample(
                AT,
                0.04,
                8,
                gb(10.3, 15.7),
                Optional.of(new DiskUsage("C:\\", gb(435, 456))),
                Optional.of(new WslUsage("Ubuntu", gb(1.6, 10.7), gb(91, 1007), Optional.of(0.02))));
        ResourceReport report = report(sample, full().levels(), EnumSet.allOf(MonitorItem.class));

        // when
        List<ItemText> items = ResourceText.format(report, Locale.KOREA, UTC);

        // then
        assertThat(texts(items))
                .containsExactly(
                        "CPU 4%",
                        "메모리 10.3/15.7 GB (66%)",
                        "디스크 C: 435/456 GB (95%)",
                        "WSL Ubuntu",
                        "CPU 2%",
                        "메모리 1.6/10.7 GB (15%)",
                        "디스크 91.0/1007 GB (9%)");
        assertThat(items.getLast().tooltip()).contains("91.0/1007 GB 사용 중", "사용 가능 916 GB");
    }

    @Test
    @DisplayName("상태줄 글자는 빈 이름표 없이 모두 이름표(CPU · 메모리 · 디스크 · WSL)로 시작하고 '/' 로 시작하지 않는다(#269)")
    void everyItemIsLabeled() {
        // when
        List<String> ko = texts(ResourceText.format(full(), Locale.KOREA, UTC));
        List<String> en = texts(ResourceText.format(full(), Locale.US, UTC));

        // then
        assertThat(ko).allSatisfy(text -> assertThat(text).matches("(CPU|메모리|디스크|WSL) .*"));
        assertThat(en).allSatisfy(text -> assertThat(text).matches("(CPU|Memory|Disk|WSL) .*"));
    }

    @Test
    @DisplayName("포커스 창이 WSL 이 아니면(WSL 표본 · 이유 모두 없음) WSL 항목이 없다")
    void noWslWhenNotFocused() {
        // given
        ResourceReport report = report(host(0.5, gb(1, 2)), normal(), EnumSet.allOf(MonitorItem.class));

        // when
        List<ItemText> items = ResourceText.format(report, Locale.KOREA, UTC);

        // then: 디스크도 표본에 없으면(경로를 모름) 보이지 않는다
        assertThat(items).extracting(ItemText::item).containsExactly(MonitorItem.CPU, MonitorItem.MEMORY);
    }

    @Test
    @DisplayName("WSL CPU 를 아직 모르면(첫 표본) WSL 묶음에 CPU 가 없다(#295)")
    void wslCpuUnknown() {
        // given
        ResourceSample sample = new ResourceSample(
                AT,
                0.23,
                8,
                gb(9.1, 31.8),
                Optional.empty(),
                Optional.of(new WslUsage("Ubuntu", gb(3.2, 16), gb(41, 1007))));
        ResourceReport report = report(sample, normal(), EnumSet.of(MonitorItem.WSL));

        // when
        List<ItemText> items = ResourceText.format(report, Locale.KOREA, UTC);

        // then
        assertThat(items).extracting(ItemText::slot).containsExactly(Slot.WSL_TAG, Slot.WSL_MEMORY, Slot.WSL_DISK);
    }

    @Test
    @DisplayName("WSL 응답이 없으면 'WSL —' 한 항목이고 툴팁에 이유가 보인다")
    void wslUnavailable() {
        // given
        ResourceReport report = new ResourceReport(
                host(0.5, gb(1, 2)),
                normal(),
                EnumSet.allOf(MonitorItem.class),
                Optional.of(new ProbeError.TimedOut(Duration.ofSeconds(1))),
                Thresholds.DEFAULT);

        // when
        List<ItemText> ko = ResourceText.format(report, Locale.KOREA, UTC);
        List<ItemText> en = ResourceText.format(report, Locale.US, UTC);

        // then
        ItemText wsl = only(ko, MonitorItem.WSL);
        assertThat(wsl.text()).isEqualTo("WSL —");
        assertThat(wsl.slot()).isEqualTo(Slot.WSL_TAG);
        assertThat(wsl.level()).isEqualTo(UsageLevel.LOW);
        assertThat(wsl.tooltip()).contains("WSL 사용량을 읽지 못했다 — 1000ms 안에 응답이 없다");
        assertThat(only(en, MonitorItem.WSL).tooltip())
                .contains("Could not read WSL usage — no response within 1000 ms");
    }

    @Test
    @DisplayName("WSL 을 읽지 못한 이유마다 화면 문장이 있다")
    void wslReasons() {
        // given
        List<ProbeError> errors = List.of(
                new ProbeError.Failed("exit 1"),
                new ProbeError.Unreadable("no MemTotal"),
                new ProbeError.Unsupported());

        // when
        List<String> reasons = errors.stream()
                .map(error -> only(
                                ResourceText.format(
                                        new ResourceReport(
                                                host(0.5, gb(1, 2)),
                                                normal(),
                                                EnumSet.of(MonitorItem.WSL),
                                                Optional.of(error),
                                                Thresholds.DEFAULT),
                                        Locale.KOREA,
                                        UTC),
                                MonitorItem.WSL)
                        .tooltip()
                        .getFirst())
                .toList();

        // then
        assertThat(reasons)
                .containsExactly(
                        "WSL 사용량을 읽지 못했다 — 명령이 실패했다 (exit 1)",
                        "WSL 사용량을 읽지 못했다 — 결과를 알아볼 수 없다 (no MemTotal)",
                        "WSL 사용량을 읽지 못했다 — 이 운영체제에는 WSL 이 없다");
    }

    @Test
    @DisplayName("끈 항목은 값이 있어도 나오지 않는다")
    void hiddenItems() {
        // given
        ResourceReport report = new ResourceReport(
                full().sample(),
                full().levels(),
                EnumSet.of(MonitorItem.MEMORY, MonitorItem.DISK),
                Optional.empty(),
                Thresholds.DEFAULT);

        // when
        List<ItemText> items = ResourceText.format(report, Locale.KOREA, UTC);

        // then
        assertThat(items).extracting(ItemText::item).containsExactly(MonitorItem.MEMORY, MonitorItem.DISK);
    }

    @Test
    @DisplayName("전체가 1 GB 보다 작으면 MB 로, 소수 한 자리다")
    void megabytes() {
        // given
        Usage small = new Usage(100 * MIB, 512 * MIB);
        ResourceReport report = report(host(0.004, small), normal(), EnumSet.of(MonitorItem.CPU, MonitorItem.MEMORY));

        // when
        List<ItemText> items = ResourceText.format(report, Locale.US, UTC);

        // then: 0.4% 는 0% 로 반올림한다
        assertThat(texts(items)).containsExactly("CPU 0%", "Memory 100/512 MB (20%)");
    }

    @Test
    @DisplayName("툴팁 마지막 줄은 누르기 · 우클릭 안내다")
    void clickHint() {
        // when
        List<ItemText> items = ResourceText.format(full(), Locale.KOREA, UTC);

        // then
        for (ItemText item : items) {
            assertThat(item.tooltip().getLast()).isEqualTo("누르면 작업 관리자 같은 시스템 도구를 연다 · 오른쪽 클릭으로 보일 항목을 고른다");
        }
    }
}
