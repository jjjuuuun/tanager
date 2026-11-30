package tanager.application.port.out;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import tanager.domain.session.ProfileId;
import tanager.domain.toolkit.ProviderId;

/**
 * 설정 창 항목의 지금 값(#274) — 키 경로를 읽은 설정({@link AppConfig})의 값으로 바꾸는 순수 함수. 읽은 설정은 이미 설정 읽기 규칙(기본값 · 범위 ·
 * 형식)을 거친 값이라, 화면은 이 값만 보면 JSON 을 직접 고친 것과 같은 결과를 본다. 기본값도 {@code AppConfig.defaults()} 를 같은 함수로 바꾼 값이다.
 */
public final class SettingsValues {
    private static final String PROFILES = "profiles";

    private SettingsValues() {}

    /** {@code key} 의 지금 값. 정하지 않은 값(기본 셸 없음 · 바꾸지 않은 키 등) · 모르는 키는 비어 있다. */
    public static Optional<JsonValue> valueOf(AppConfig config, ConfigPath key) {
        Objects.requireNonNull(config, "config");
        List<String> keys = Objects.requireNonNull(key, "key").keys();
        return switch (keys.getFirst()) {
            case "defaultProfile" -> only(keys, config.defaultProfile().map(id -> text(id.value())));
            case "openPlacement" ->
                only(keys, Optional.of(text(config.openPlacement().name())));
            case PROFILES -> profiles(config, keys);
            case "appearance" -> appearance(config.appearance(), keys);
            case "terminal" -> terminal(config.terminal(), keys);
            case "history" -> history(config.history(), keys);
            case "monitor" -> monitor(config.monitor(), keys);
            case "keys" -> keys(config.keys(), keys);
            case "toolkit" -> toolkit(config.toolkit(), keys);
            default -> Optional.empty();
        };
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
                if (valueOf(config, ConfigPath.of(PROFILES, id.value(), property))
                        .isPresent()) {
                    keys.add(ConfigPath.of(PROFILES, id.value(), property));
                }
            }
            return keys;
        }
        return List.of(field.key());
    }

    private static Map<String, ProfileId> byValue(Map<ProfileId, ProfileSettings> profiles) {
        Map<String, ProfileId> sorted = new TreeMap<>();
        for (ProfileId id : profiles.keySet()) {
            sorted.put(id.value(), id);
        }
        return sorted;
    }

    // profiles 는 셸 id → 값 객체(셸별 표), profiles.<id>.startDir 은 그 칸
    private static Optional<JsonValue> profiles(AppConfig config, List<String> keys) {
        if (keys.size() == 1) {
            Map<String, JsonValue> rows = new LinkedHashMap<>();
            for (Map.Entry<String, ProfileId> entry : byValue(config.profiles()).entrySet()) {
                config.startDirOf(entry.getValue())
                        .ifPresent(dir -> rows.put(entry.getKey(), new JsonValue.Obj(Map.of("startDir", text(dir)))));
            }
            return rows.isEmpty() ? Optional.empty() : Optional.of(new JsonValue.Obj(rows));
        }
        if (keys.size() == 3 && keys.get(2).equals("startDir") && !keys.get(1).isBlank()) {
            return config.startDirOf(new ProfileId(keys.get(1))).map(SettingsValues::text);
        }
        return Optional.empty();
    }

    private static Optional<JsonValue> appearance(AppearanceConfig appearance, List<String> keys) {
        return leaf(
                keys,
                switch (second(keys)) {
                    case "theme" -> text(appearance.theme().name());
                    case "animations" -> text(appearance.animations().name());
                    default -> null;
                });
    }

    private static Optional<JsonValue> terminal(TerminalConfig terminal, List<String> keys) {
        if (keys.size() == 3 && keys.get(1).equals("colorScheme")) {
            return switch (keys.get(2)) {
                case "dark" -> Optional.of(text(terminal.colorScheme().dark()));
                case "light" -> Optional.of(text(terminal.colorScheme().light()));
                default -> Optional.empty();
            };
        }
        return leaf(
                keys,
                switch (second(keys)) {
                    case "font" -> text(terminal.font());
                    case "size" -> new JsonValue.Int(terminal.size());
                    case "lineHeight" -> new JsonValue.Real(terminal.lineHeight());
                    case "scrollback" -> new JsonValue.Int(terminal.scrollback());
                    default -> null;
                });
    }

    private static Optional<JsonValue> history(HistoryConfig history, List<String> keys) {
        return leaf(
                keys,
                switch (second(keys)) {
                    case "maxEntries" -> new JsonValue.Int(history.maxEntries());
                    case "exclude" -> texts(history.exclude());
                    default -> null;
                });
    }

    private static Optional<JsonValue> monitor(MonitorConfig monitor, List<String> keys) {
        if (keys.size() == 3 && keys.get(1).equals("thresholds")) {
            return switch (keys.get(2)) {
                case "cpu" -> Optional.of(new JsonValue.Real(monitor.cpu()));
                case "cpuSustainSec" -> Optional.of(new JsonValue.Int(monitor.cpuSustainSec()));
                case "memory" -> Optional.of(new JsonValue.Real(monitor.memory()));
                case "disk" -> Optional.of(new JsonValue.Real(monitor.disk()));
                default -> Optional.empty();
            };
        }
        return leaf(
                keys,
                switch (second(keys)) {
                    case "enabled" -> new JsonValue.Bool(monitor.enabled());
                    case "intervalSec" -> new JsonValue.Int(monitor.intervalSec());
                    case "items" -> {
                        List<String> names = new ArrayList<>();
                        for (MonitorItem item : monitor.items()) {
                            names.add(item.name());
                        }
                        yield texts(names);
                    }
                    default -> null;
                });
    }

    private static Optional<JsonValue> keys(KeyConfig keys, List<String> path) {
        if (path.size() == 2 && path.get(1).equals("prefix")) {
            return keys.prefix().map(SettingsValues::text);
        }
        if (path.size() == 3 && path.get(1).equals("bindings")) {
            return Optional.ofNullable(keys.bindings().get(path.get(2))).map(SettingsValues::text);
        }
        return Optional.empty();
    }

    private static Optional<JsonValue> toolkit(ToolkitConfig toolkit, List<String> keys) {
        if (keys.size() == 4 && keys.get(1).equals("paths")) {
            return paths(toolkit, keys.get(2), keys.get(3));
        }
        return leaf(
                keys,
                switch (second(keys)) {
                    case "providers" -> texts(toolkit.providers());
                    case "importClaudeProjects" -> new JsonValue.Bool(toolkit.importClaudeProjects());
                    default -> null;
                });
    }

    // 모든 환경의 값만 — 환경별 값은 JSON 으로 고친다
    private static Optional<JsonValue> paths(ToolkitConfig toolkit, String provider, String name) {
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

    private static String second(List<String> keys) {
        return keys.size() == 2 ? keys.get(1) : "";
    }

    // 두 마디 키의 값. 값이 없는(null) 이름은 모르는 키다
    private static Optional<JsonValue> leaf(List<String> keys, JsonValue value) {
        return keys.size() == 2 ? Optional.ofNullable(value) : Optional.empty();
    }

    private static Optional<JsonValue> only(List<String> keys, Optional<JsonValue> value) {
        return keys.size() == 1 ? value : Optional.empty();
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
