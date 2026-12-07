package tanager.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import tanager.application.port.out.AnimationMode;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.HistoryConfig;
import tanager.application.port.out.MonitorConfig;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.OpenPlacement;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.SettingsValues;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.TerminalConfig;
import tanager.application.port.out.Theme;
import tanager.application.port.out.ThemeMode;
import tanager.application.port.out.UiLanguage;

/**
 * 앱이 처음부터 가진 설정 섹션(#274, ADR-0006 개정 설정 창 S1): 일반 · 모양 · 터미널 · 셸 · 도구함 · 이력 · 상태줄. 키 바로 가기(50)는 키 표를 아는
 * 화면이, 도구 위치(61~)는 toolkit 어댑터가 더한다. 범위는 설정 값 타입의 경계 상수, 기본값은 {@code AppConfig.defaults()} 에서 온다 — 읽기
 * 규칙과 따로 적지 않는다.
 *
 * <p>글자 키: 이름 {@code settings.<키>}, 설명 {@code settings.<키>.help}, 고를 값 {@code settings.<키>.<값>}, 섹션 제목 {@code
 * settings.section.<id>}. 글자는 화면의 설정 글자 모음에 있다.
 */
public final class CoreSettings implements SettingsContributor {
    /** 이 섹션들의 출처. */
    public static final String SOURCE = "core";

    private static final String UNIT_POINTS = "settings.unit.points";
    private static final String UNIT_LINES = "settings.unit.lines";
    private static final String UNIT_SECONDS = "settings.unit.seconds";
    private static final String UNIT_ENTRIES = "settings.unit.entries";
    // 0 은 받지 않는다(0 초과 1 이하) — 숫자 칸의 가장 작은 값은 1%
    private static final double MIN_THRESHOLD = 0.01;
    private static final double THRESHOLD_STEP = 0.05;
    private static final double LINE_HEIGHT_STEP = 0.1;

    private final List<SettingsSection> sections;

    /** 실행 파일 위치를 바꿀 수 있는 셸이 없는 OS. */
    public CoreSettings() {
        this(List.of());
    }

    /** {@code tools} 마다 셸 섹션에 실행 파일 칸을 둔다(#328). */
    public CoreSettings(List<ShellTool> tools) {
        this.sections = build(List.copyOf(tools));
    }

    @Override
    public List<SettingsSection> sections() {
        return sections;
    }

    private static SettingField[] shellFields(List<ShellTool> tools) {
        List<SettingField> fields = new ArrayList<>();
        fields.add(field(ConfigPath.DEFAULT_PROFILE, new FieldType.Profile(), "shell", "default shell"));
        fields.add(field(ConfigPath.of("profiles"), new FieldType.ProfileMap("startDir"), "start folder", "startDir"));
        for (ShellTool tool : tools) {
            fields.add(field(
                    tool.configPath(), new FieldType.ShellExecutablePath(tool), "executable", "path", tool.fileName()));
        }
        return fields.toArray(SettingField[]::new);
    }

    private static List<SettingsSection> build(List<ShellTool> tools) {
        return List.of(
                section(
                        "general",
                        10,
                        // 화면 언어(#302) — config 는 외관 아래지만 찾기 쉽게 일반의 첫 항목. 바꾸면 다시 시작해야 적용된다
                        field(
                                ConfigPath.of("appearance", "language"),
                                choice("appearance.language", UiLanguage.values()),
                                "language",
                                "locale",
                                "english",
                                "korean"),
                        field(ConfigPath.of("openPlacement"), choice("openPlacement", OpenPlacement.values()))),
                section(
                        "appearance",
                        20,
                        field(
                                ConfigPath.of("appearance", "theme"),
                                choice("appearance.theme", ThemeMode.values()),
                                "theme",
                                "dark",
                                "light"),
                        field(
                                ConfigPath.of("appearance", "animations"),
                                choice("appearance.animations", AnimationMode.values()),
                                "animation",
                                "motion"),
                        field(
                                ConfigPath.of("terminal", "colorScheme", "dark"),
                                new FieldType.ColorScheme(Theme.DARK),
                                "color",
                                "scheme",
                                "palette"),
                        field(
                                ConfigPath.of("terminal", "colorScheme", "light"),
                                new FieldType.ColorScheme(Theme.LIGHT),
                                "color",
                                "scheme",
                                "palette")),
                section(
                        "terminal",
                        30,
                        field(ConfigPath.of("terminal", "font"), new FieldType.Font(), "font"),
                        field(
                                ConfigPath.of("terminal", "size"),
                                new FieldType.Int(
                                        TerminalConfig.MIN_SIZE, TerminalConfig.MAX_SIZE, Optional.of(UNIT_POINTS)),
                                "font size"),
                        field(
                                ConfigPath.of("terminal", "lineHeight"),
                                new FieldType.Decimal(
                                        TerminalConfig.MIN_LINE_HEIGHT,
                                        TerminalConfig.MAX_LINE_HEIGHT,
                                        LINE_HEIGHT_STEP,
                                        Optional.empty()),
                                "line height"),
                        field(
                                ConfigPath.of("terminal", "scrollback"),
                                new FieldType.Int(
                                        TerminalConfig.MIN_SCROLLBACK,
                                        TerminalConfig.MAX_SCROLLBACK,
                                        Optional.of(UNIT_LINES)),
                                "scrollback"),
                        field(
                                ConfigPath.of("terminal", "copyOnSelect"),
                                new FieldType.Bool(),
                                "copy",
                                "clipboard",
                                "select",
                                "mouse")),
                section("shell", 40, shellFields(tools)),
                section(
                        "toolkit",
                        60,
                        field(
                                ConfigPath.of("toolkit", "providers"),
                                new FieldType.TextList(FieldType.Item.ID),
                                "toolkit"),
                        field(
                                ConfigPath.of("toolkit", "importClaudeProjects"),
                                new FieldType.Bool(),
                                "claude",
                                "conversation"),
                        // 다시 켤 때 창에서 돌던 대화를 이어 연다(#386)
                        field(
                                ConfigPath.of("toolkit", "resumeOnRestore"),
                                new FieldType.Bool(),
                                "claude",
                                "resume",
                                "restore",
                                "startup"),
                        // 사용률을 자동으로 연결한다(#390)
                        field(
                                ConfigPath.of("toolkit", "autoConnectUsage"),
                                new FieldType.Bool(),
                                "usage",
                                "claude",
                                "statusline")),
                section(
                        "history",
                        70,
                        field(
                                ConfigPath.of("history", "maxEntries"),
                                new FieldType.Int(
                                        HistoryConfig.MIN_ENTRIES,
                                        HistoryConfig.MAX_ENTRIES,
                                        Optional.of(UNIT_ENTRIES)),
                                "history"),
                        field(
                                ConfigPath.of("history", "exclude"),
                                new FieldType.TextList(FieldType.Item.GLOB),
                                "exclude",
                                "glob")),
                section(
                        "status",
                        80,
                        field(ConfigPath.of("monitor", "enabled"), new FieldType.Bool(), "monitor", "resources"),
                        field(
                                ConfigPath.of("monitor", "items"),
                                flags("monitor.items", MonitorItem.values()),
                                "cpu",
                                "memory",
                                "disk",
                                "wsl"),
                        field(
                                ConfigPath.of("monitor", "intervalSec"),
                                new FieldType.Int(
                                        MonitorConfig.MIN_INTERVAL_SEC,
                                        MonitorConfig.MAX_INTERVAL_SEC,
                                        Optional.of(UNIT_SECONDS)),
                                "interval"),
                        field(ConfigPath.of("monitor", "thresholds", "cpu"), threshold(), "cpu", "threshold"),
                        field(
                                ConfigPath.of("monitor", "thresholds", "cpuSustainSec"),
                                new FieldType.Int(
                                        MonitorConfig.MIN_CPU_SUSTAIN_SEC,
                                        Integer.MAX_VALUE,
                                        Optional.of(UNIT_SECONDS)),
                                "cpu",
                                "threshold"),
                        field(ConfigPath.of("monitor", "thresholds", "memory"), threshold(), "memory", "threshold"),
                        field(ConfigPath.of("monitor", "thresholds", "disk"), threshold(), "disk", "threshold")));
    }

    private static FieldType threshold() {
        return new FieldType.Decimal(MIN_THRESHOLD, MonitorConfig.MAX_THRESHOLD, THRESHOLD_STEP, Optional.empty());
    }

    private static SettingsSection section(String id, int order, SettingField... fields) {
        return new SettingsSection(id, "settings.section." + id, id, order, SOURCE, Optional.empty(), List.of(fields));
    }

    private static SettingField field(ConfigPath key, FieldType type, String... aliases) {
        String label = "settings." + key;
        return new SettingField(
                key, type, SettingsValues.valueOf(AppConfig.defaults(), key), label, label + ".help", List.of(aliases));
    }

    private static FieldType choice(String key, Enum<?>[] values) {
        return new FieldType.Choice(options(key, values));
    }

    private static FieldType flags(String key, Enum<?>[] values) {
        return new FieldType.Flags(options(key, values));
    }

    private static List<FieldType.Option> options(String key, Enum<?>[] values) {
        List<FieldType.Option> options = new ArrayList<>();
        for (Enum<?> value : values) {
            options.add(new FieldType.Option(value.name(), "settings." + key + "." + value.name()));
        }
        return options;
    }
}
