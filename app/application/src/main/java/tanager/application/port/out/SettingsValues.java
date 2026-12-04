package tanager.application.port.out;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import tanager.domain.session.ProfileId;
import tanager.domain.toolkit.ProviderId;

/**
 * 설정 창 항목의 지금 값(#274) — 키 경로를 읽은 설정({@link AppConfig})의 값으로 바꾸는 순수 함수. 읽은 설정은 이미 설정 읽기 규칙(기본값 · 범위 ·
 * 형식)을 거친 값이라, 화면은 이 값만 보면 JSON 을 직접 고친 것과 같은 결과를 본다. 기본값도 {@code AppConfig.defaults()} 를 같은 함수로 바꾼 값이다.
 */
public final class SettingsValues {
    private static final String PROFILES = "profiles";
    private static final String START_DIR = "startDir";

    // 늘 값이 있는 키. 마디 목록으로 찾는다 — 마디 안의 점(프로파일 id 등)과 헷갈리지 않게
    private static final Map<ConfigPath, Function<AppConfig, JsonValue>> FIXED = fixed();

    private SettingsValues() {}

    /** {@code key} 의 지금 값. 정하지 않은 값(기본 셸 없음 · 바꾸지 않은 키 등) · 모르는 키는 비어 있다. */
    public static Optional<JsonValue> valueOf(AppConfig config, ConfigPath key) {
        Objects.requireNonNull(config, "config");
        Function<AppConfig, JsonValue> fixed = FIXED.get(Objects.requireNonNull(key, "key"));
        return fixed != null ? Optional.of(fixed.apply(config)) : optional(config, key.keys());
    }

    /** 지금 값이 기본값과 다른가 — 설정 창의 "↺ 변경됨". */
    public static boolean changed(SettingField field, AppConfig config) {
        return !valueOf(config, field.key()).equals(field.defaultValue());
    }

    /**
     * 섹션의 "기본값으로 되돌리기"가 지울 키들(값은 모두 비어 있음 = 키를 지운다). 기본값과 같은 항목은 빼고, 셸별 표는 값이 있는 칸마다 지운다. 키 경로
     * 순서다.
     */
    public static Map<ConfigPath, Optional<JsonValue>> resetChanges(SettingsSection section, AppConfig config) {
        Map<ConfigPath, Optional<JsonValue>> changes = new TreeMap<>();
        for (SettingField field : section.fields()) {
            for (ConfigPath key : resetKeys(field, config)) {
                changes.put(key, Optional.empty());
            }
        }
        return changes;
    }

    /** 항목 하나의 "↺ 변경됨" 이 지울 키들. 셸별 표는 값이 있는 칸마다다. */
    public static List<ConfigPath> resetKeys(SettingField field, AppConfig config) {
        if (!changed(field, config)) {
            return List.of();
        }
        if (field.type() instanceof FieldType.ProfileMap(String property)) {
            List<ConfigPath> keys = new ArrayList<>();
            for (ProfileId id : byValue(config.profiles()).values()) {
                ConfigPath cell = ConfigPath.of(PROFILES, id.value(), property);
                if (valueOf(config, cell).isPresent()) {
                    keys.add(cell);
                }
            }
            return keys;
        }
        return List.of(field.key());
    }

    // 없을 수 있는 키: 기본 셸 · 셸별 표와 그 칸 · 셸 실행 파일 · prefix · 바꾼 키 · 도구 위치
    private static Optional<JsonValue> optional(AppConfig config, List<String> keys) {
        String first = keys.getFirst();
        return switch (keys.size()) {
            case 1 ->
                switch (first) {
                    case "defaultProfile" -> config.defaultProfile().map(id -> text(id.value()));
                    case PROFILES -> profileTable(config);
                    default -> Optional.empty();
                };
            case 2 ->
                first.equals("keys") && keys.get(1).equals("prefix")
                        ? config.keys().prefix().map(SettingsValues::text)
                        : Optional.empty();
            case 3 -> {
                if (first.equals(PROFILES)
                        && keys.get(2).equals(START_DIR)
                        && !keys.get(1).isBlank()) {
                    yield config.startDirOf(new ProfileId(keys.get(1))).map(SettingsValues::text);
                }
                if (first.equals("keys") && keys.get(1).equals("bindings")) {
                    yield Optional.ofNullable(config.keys().bindings().get(keys.get(2)))
                            .map(SettingsValues::text);
                }
                if (first.equals("shells") && keys.get(1).equals("executables")) {
                    yield ShellTool.ofKey(keys.get(2))
                            .flatMap(tool -> Optional.ofNullable(
                                    config.shells().executables().get(tool)))
                            .map(SettingsValues::text);
                }
                yield Optional.empty();
            }
            case 4 ->
                first.equals("toolkit") && keys.get(1).equals("paths")
                        ? toolkitPath(config.toolkit(), keys.get(2), keys.get(3))
                        : Optional.empty();
            default -> Optional.empty();
        };
    }

    // 셸 id → {startDir: …}(셸별 표 항목의 값)
    private static Optional<JsonValue> profileTable(AppConfig config) {
        Map<String, JsonValue> rows = new LinkedHashMap<>();
        for (Map.Entry<String, ProfileId> entry : byValue(config.profiles()).entrySet()) {
            config.startDirOf(entry.getValue())
                    .ifPresent(dir -> rows.put(entry.getKey(), new JsonValue.Obj(Map.of(START_DIR, text(dir)))));
        }
        return rows.isEmpty() ? Optional.empty() : Optional.of(new JsonValue.Obj(rows));
    }

    // 모든 환경의 값만 — 환경별 값은 JSON 으로 고친다
    private static Optional<JsonValue> toolkitPath(ToolkitConfig toolkit, String provider, String name) {
        for (Map.Entry<ProviderId, ProviderPaths> entry : toolkit.paths().entrySet()) {
            if (entry.getKey().value().equals(provider)) {
                return Optional.ofNullable(entry.getValue().all().get(name)).map(setting -> switch (setting) {
                    case PathSetting.Single(String raw) -> text(raw);
                    case PathSetting.Multiple(List<String> raw) -> texts(raw);
                });
            }
        }
        return Optional.empty();
    }

    private static Map<String, ProfileId> byValue(Map<ProfileId, ProfileSettings> profiles) {
        Map<String, ProfileId> sorted = new TreeMap<>();
        for (ProfileId id : profiles.keySet()) {
            sorted.put(id.value(), id);
        }
        return sorted;
    }

    private static Map<ConfigPath, Function<AppConfig, JsonValue>> fixed() {
        Map<ConfigPath, Function<AppConfig, JsonValue>> table = new LinkedHashMap<>();
        table.put(ConfigPath.of("openPlacement"), c -> text(c.openPlacement().name()));
        table.put(
                ConfigPath.of("appearance", "theme"),
                c -> text(c.appearance().theme().name()));
        table.put(
                ConfigPath.of("appearance", "animations"),
                c -> text(c.appearance().animations().name()));
        table.put(
                ConfigPath.of("appearance", "language"),
                c -> text(c.appearance().language().name()));
        table.put(ConfigPath.of("terminal", "font"), c -> text(c.terminal().font()));
        table.put(
                ConfigPath.of("terminal", "size"),
                c -> new JsonValue.Int(c.terminal().size()));
        table.put(
                ConfigPath.of("terminal", "lineHeight"),
                c -> new JsonValue.Real(c.terminal().lineHeight()));
        table.put(
                ConfigPath.of("terminal", "scrollback"),
                c -> new JsonValue.Int(c.terminal().scrollback()));
        table.put(
                ConfigPath.of("terminal", "colorScheme", "dark"),
                c -> text(c.terminal().colorScheme().dark()));
        table.put(
                ConfigPath.of("terminal", "colorScheme", "light"),
                c -> text(c.terminal().colorScheme().light()));
        table.put(
                ConfigPath.of("terminal", "copyOnSelect"),
                c -> new JsonValue.Bool(c.terminal().copyOnSelect()));
        table.put(
                ConfigPath.of("history", "maxEntries"),
                c -> new JsonValue.Int(c.history().maxEntries()));
        table.put(ConfigPath.of("history", "exclude"), c -> texts(c.history().exclude()));
        table.put(
                ConfigPath.of("monitor", "enabled"),
                c -> new JsonValue.Bool(c.monitor().enabled()));
        table.put(
                ConfigPath.of("monitor", "intervalSec"),
                c -> new JsonValue.Int(c.monitor().intervalSec()));
        table.put(ConfigPath.of("monitor", "items"), c -> monitorItems(c.monitor()));
        table.put(
                ConfigPath.of("monitor", "thresholds", "cpu"),
                c -> new JsonValue.Real(c.monitor().cpu()));
        table.put(
                ConfigPath.of("monitor", "thresholds", "cpuSustainSec"),
                c -> new JsonValue.Int(c.monitor().cpuSustainSec()));
        table.put(
                ConfigPath.of("monitor", "thresholds", "memory"),
                c -> new JsonValue.Real(c.monitor().memory()));
        table.put(
                ConfigPath.of("monitor", "thresholds", "disk"),
                c -> new JsonValue.Real(c.monitor().disk()));
        table.put(ConfigPath.of("toolkit", "providers"), c -> texts(c.toolkit().providers()));
        table.put(
                ConfigPath.of("toolkit", "importClaudeProjects"),
                c -> new JsonValue.Bool(c.toolkit().importClaudeProjects()));
        table.put(
                ConfigPath.of("toolkit", "resumeOnRestore"),
                c -> new JsonValue.Bool(c.toolkit().resumeOnRestore()));
        table.put(
                ConfigPath.of("toolkit", "autoConnectUsage"),
                c -> new JsonValue.Bool(c.toolkit().autoConnectUsage()));
        return Map.copyOf(table);
    }

    // 열거 순서(EnumSet 순서)
    private static JsonValue monitorItems(MonitorConfig monitor) {
        List<String> names = new ArrayList<>();
        for (MonitorItem item : monitor.items()) {
            names.add(item.name());
        }
        return texts(names);
    }

    private static JsonValue.Text text(String value) {
        return new JsonValue.Text(value);
    }

    private static JsonValue.Array texts(List<String> values) {
        List<JsonValue> items = new ArrayList<>();
        for (String value : values) {
            items.add(text(value));
        }
        return new JsonValue.Array(items);
    }
}
