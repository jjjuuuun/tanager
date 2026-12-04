package tanager.adapter.persistence;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import tanager.application.port.out.AnimationMode;
import tanager.application.port.out.AppearanceConfig;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.ConfigWarning.IgnoredReason;
import tanager.application.port.out.HistoryConfig;
import tanager.application.port.out.KeyConfig;
import tanager.application.port.out.MonitorConfig;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.ProviderPaths;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.ShellsConfig;
import tanager.application.port.out.TerminalConfig;
import tanager.application.port.out.TerminalScheme;
import tanager.application.port.out.ThemeMode;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.UiLanguage;
import tanager.domain.history.PathPattern;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ProviderId;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * config.json 의 appearance · terminal · history · monitor · keys · toolkit · shells 를 읽는다(SDD §9.3, ADR-0009). 키마다 따로 판단한다 — 형식이 틀린 키는
 * 그 키만 기본값으로 두고, 범위 밖 숫자는 경계로 고정하며, 배열 · 객체 안의 틀린 항목은 그 항목만 뺀다. 경고는 만들 때 받은 목록에 쌓는다.
 * 읽기 한 번에 하나씩 만든다.
 */
final class ConfigSections {
    private static final System.Logger LOG = System.getLogger(ConfigSections.class.getName());
    // 경로 문법만 보려고 쓰는 환경 — 환경을 정하지 않은 값은 Windows 나 POSIX(WSL 과 같은 규칙) 중 하나의 절대 경로면 된다
    private static final List<ShellEnvironment> PATH_SYNTAXES =
            List.of(new ShellEnvironment.Windows(), new ShellEnvironment.Wsl("syntax"));
    private static final String VARIABLE = "${";

    private final List<ConfigWarning> warnings;
    private final Map<ProviderId, Map<String, PathSetting.Shape>> pathKeys;

    ConfigSections(List<ConfigWarning> warnings) {
        this(warnings, Map.of());
    }

    ConfigSections(List<ConfigWarning> warnings, Map<ProviderId, Map<String, PathSetting.Shape>> pathKeys) {
        this.warnings = warnings;
        this.pathKeys = pathKeys;
    }

    AppearanceConfig appearance(JsonNode node) {
        AppearanceConfig defaults = AppearanceConfig.defaults();
        // cornerRadius 는 읽지 않는다 — 모서리는 테마 토큰이 정한다
        return section(node, "appearance")
                .map(s -> new AppearanceConfig(
                        enumValue(s, "appearance.theme", "theme", ThemeMode.class, defaults.theme()),
                        enumValue(s, "appearance.animations", "animations", AnimationMode.class, defaults.animations()),
                        language(s.get("language"), defaults.language())))
                .orElse(defaults);
    }

    // 화면 언어(#302): 시작할 때만 쓰는 값이라 틀려도 알림 없이 로그만 남기고 시스템 언어를 쓴다
    private static UiLanguage language(JsonNode node, UiLanguage fallback) {
        if (node == null) {
            return fallback;
        }
        if (node.isString()) {
            String wanted = node.stringValue().strip().toUpperCase(Locale.ROOT);
            for (UiLanguage language : UiLanguage.values()) {
                if (language.name().equals(wanted)) {
                    return language;
                }
            }
        }
        LOG.log(System.Logger.Level.WARNING, "appearance.language 값을 알 수 없어 시스템 언어를 쓴다: {0}", node);
        return fallback;
    }

    TerminalConfig terminal(JsonNode node) {
        TerminalConfig defaults = TerminalConfig.defaults();
        return section(node, "terminal")
                .map(s -> new TerminalConfig(
                        nonBlankString(s.get("font"), "terminal.font").orElse(defaults.font()),
                        boundedInt(
                                s,
                                "terminal.size",
                                "size",
                                TerminalConfig.MIN_SIZE,
                                TerminalConfig.MAX_SIZE,
                                defaults.size()),
                        boundedDouble(
                                s,
                                "terminal.lineHeight",
                                "lineHeight",
                                TerminalConfig.MIN_LINE_HEIGHT,
                                TerminalConfig.MAX_LINE_HEIGHT,
                                defaults.lineHeight()),
                        boundedInt(
                                s,
                                "terminal.scrollback",
                                "scrollback",
                                TerminalConfig.MIN_SCROLLBACK,
                                TerminalConfig.MAX_SCROLLBACK,
                                defaults.scrollback()),
                        colorSchemes(s.get("colorScheme")),
                        bool(s.get("copyOnSelect"), "terminal.copyOnSelect").orElse(defaults.copyOnSelect())))
                .orElse(defaults);
    }

    // 테마마다 따로 본다 — 틀린 쪽만 기본값(#274). 그 id 의 구성표가 있는지는 화면이 본다(없으면 테마의 기본 구성표)
    private TerminalConfig.ColorSchemes colorSchemes(JsonNode node) {
        TerminalConfig.ColorSchemes defaults = TerminalConfig.ColorSchemes.defaults();
        return section(node, "terminal.colorScheme")
                .map(s -> new TerminalConfig.ColorSchemes(
                        schemeId(s.get("dark"), "terminal.colorScheme.dark").orElse(defaults.dark()),
                        schemeId(s.get("light"), "terminal.colorScheme.light").orElse(defaults.light())))
                .orElse(defaults);
    }

    private Optional<String> schemeId(JsonNode node, String key) {
        return nonBlankString(node, key).filter(raw -> {
            boolean id = TerminalScheme.isId(raw);
            if (!id) {
                ignore(key, IgnoredReason.INVALID_SCHEME_ID);
            }
            return id;
        });
    }

    HistoryConfig history(JsonNode node) {
        HistoryConfig defaults = HistoryConfig.defaults();
        return section(node, "history")
                .map(s -> new HistoryConfig(
                        boundedInt(
                                s,
                                "history.maxEntries",
                                "maxEntries",
                                HistoryConfig.MIN_ENTRIES,
                                HistoryConfig.MAX_ENTRIES,
                                defaults.maxEntries()),
                        globs(s.get("exclude"), "history.exclude").orElse(defaults.exclude())))
                .orElse(defaults);
    }

    MonitorConfig monitor(JsonNode node) {
        MonitorConfig defaults = MonitorConfig.defaults();
        Optional<ObjectNode> monitor = section(node, "monitor");
        if (monitor.isEmpty()) {
            return defaults;
        }
        ObjectNode s = monitor.get();
        Optional<ObjectNode> thresholds = section(s.get("thresholds"), "monitor.thresholds");
        return new MonitorConfig(
                bool(s.get("enabled"), "monitor.enabled").orElse(defaults.enabled()),
                boundedInt(
                        s,
                        "monitor.intervalSec",
                        "intervalSec",
                        MonitorConfig.MIN_INTERVAL_SEC,
                        MonitorConfig.MAX_INTERVAL_SEC,
                        defaults.intervalSec()),
                items(s.get("items")).orElse(defaults.items()),
                thresholds.map(t -> threshold(t, "cpu", defaults.cpu())).orElse(defaults.cpu()),
                thresholds
                        .map(t -> boundedInt(
                                t,
                                "monitor.thresholds.cpuSustainSec",
                                "cpuSustainSec",
                                MonitorConfig.MIN_CPU_SUSTAIN_SEC,
                                Integer.MAX_VALUE,
                                defaults.cpuSustainSec()))
                        .orElse(defaults.cpuSustainSec()),
                thresholds.map(t -> threshold(t, "memory", defaults.memory())).orElse(defaults.memory()),
                thresholds.map(t -> threshold(t, "disk", defaults.disk())).orElse(defaults.disk()));
    }

    KeyConfig keys(JsonNode node) {
        KeyConfig defaults = KeyConfig.defaults();
        return section(node, "keys")
                .map(s -> new KeyConfig(prefix(s.get("prefix")), bindings(s.get("bindings"))))
                .orElse(defaults);
    }

    ToolkitConfig toolkit(JsonNode node) {
        ToolkitConfig defaults = ToolkitConfig.defaults();
        return section(node, "toolkit")
                .map(s -> new ToolkitConfig(
                        providers(s.get("providers")).orElse(defaults.providers()),
                        bool(s.get("importClaudeProjects"), "toolkit.importClaudeProjects")
                                .orElse(defaults.importClaudeProjects()),
                        paths(s.get("paths")),
                        bool(s.get("resumeOnRestore"), "toolkit.resumeOnRestore")
                                .orElse(defaults.resumeOnRestore()),
                        // 사용자 파일을 쓰는 스위치라 잘못 적었으면 끈다(#390). 없으면 기본(켬)
                        autoConnectUsage(s.get("autoConnectUsage"), defaults.autoConnectUsage())))
                .orElse(defaults);
    }

    // 셸 실행 파일 위치(#328): 글자만 읽는다 — 파일이 있는지는 플랫폼이 셸을 탐지할 때 본다
    ShellsConfig shells(JsonNode node) {
        String key = "shells.executables";
        Map<ShellTool, String> executables = new EnumMap<>(ShellTool.class);
        Optional<ObjectNode> object = section(node, "shells").flatMap(s -> section(s.get("executables"), key));
        if (object.isEmpty()) {
            return ShellsConfig.defaults();
        }
        for (Map.Entry<String, JsonNode> entry : object.get().properties()) {
            String entryKey = key + "." + entry.getKey();
            Optional<ShellTool> tool = ShellTool.ofKey(entry.getKey());
            if (tool.isEmpty()) {
                ignore(entryKey, IgnoredReason.UNKNOWN_KEY);
                continue;
            }
            nonBlankString(entry.getValue(), entryKey).ifPresent(path -> executables.put(tool.get(), path));
        }
        return new ShellsConfig(executables);
    }

    // ---- toolkit.paths (#251) ----

    // 공급자 id → 위치 지정. 틀린 공급자 항목 · 키는 그것만 빼고 경고한다. 값이 하나도 남지 않은 공급자는 담지 않는다
    private Map<ProviderId, ProviderPaths> paths(JsonNode node) {
        String key = "toolkit.paths";
        Map<ProviderId, ProviderPaths> paths = new HashMap<>();
        Optional<ObjectNode> section = section(node, key);
        if (section.isEmpty()) {
            return paths;
        }
        for (Map.Entry<String, JsonNode> entry : section.get().properties()) {
            String providerKey = key + "." + entry.getKey();
            if (!isProviderId(entry.getKey(), providerKey)) {
                continue;
            }
            ProviderId provider = new ProviderId(entry.getKey());
            section(entry.getValue(), providerKey)
                    .map(object -> providerPaths(provider, object, providerKey))
                    .filter(found ->
                            !found.all().isEmpty() || !found.byEnvironment().isEmpty())
                    .ifPresent(found -> paths.put(provider, found));
        }
        return paths;
    }

    // 객체 값은 환경별 지정({@code windows} · {@code wsl:<배포판>}), 그 밖은 모든 환경의 값
    private ProviderPaths providerPaths(ProviderId provider, ObjectNode object, String key) {
        Map<String, PathSetting> all = new HashMap<>();
        Map<ShellEnvironment, Map<String, PathSetting>> byEnvironment = new HashMap<>();
        for (Map.Entry<String, JsonNode> entry : object.properties()) {
            String name = entry.getKey();
            String entryKey = key + "." + name;
            if (entry.getValue() instanceof ObjectNode envObject) {
                Optional<ShellEnvironment> env = Environments.ofId(name);
                if (env.isEmpty()) {
                    ignore(entryKey, IgnoredReason.UNKNOWN_ENVIRONMENT);
                    continue;
                }
                Map<String, PathSetting> own = new HashMap<>();
                for (Map.Entry<String, JsonNode> setting : envObject.properties()) {
                    pathSetting(provider, setting.getKey(), setting.getValue(), env, entryKey + "." + setting.getKey())
                            .ifPresent(value -> own.put(setting.getKey(), value));
                }
                if (!own.isEmpty()) {
                    byEnvironment.put(env.get(), own);
                }
            } else {
                pathSetting(provider, name, entry.getValue(), Optional.empty(), entryKey)
                        .ifPresent(value -> all.put(name, value));
            }
        }
        return new ProviderPaths(all, byEnvironment);
    }

    // 키 목록이 있는 공급자는 그 모양으로, 없는 공급자는 문자열 · 문자열 배열을 그대로 읽는다
    private Optional<PathSetting> pathSetting(
            ProviderId provider, String name, JsonNode node, Optional<ShellEnvironment> env, String key) {
        Map<String, PathSetting.Shape> keys = pathKeys.get(provider);
        if (keys == null) {
            if (node instanceof ArrayNode array) {
                List<String> values = elements(array, key, (raw, _) -> Optional.of(raw));
                return values.isEmpty() ? Optional.empty() : Optional.of(new PathSetting.Multiple(values));
            }
            return nonBlankString(node, key).map(PathSetting.Single::new);
        }
        PathSetting.Shape shape = keys.get(name);
        if (shape == null) {
            ignore(key, IgnoredReason.UNKNOWN_KEY);
            return Optional.empty();
        }
        return switch (shape) {
            case PATH ->
                nonBlankString(node, key).filter(raw -> isPath(raw, env, key)).map(PathSetting.Single::new);
            case NAME ->
                nonBlankString(node, key).filter(raw -> isName(raw, key)).map(PathSetting.Single::new);
            case PATHS ->
                array(node, key)
                        .map(array -> elements(
                                array, key, (raw, element) -> Optional.of(raw).filter(p -> isPath(p, env, element))))
                        .filter(values -> !values.isEmpty())
                        .map(PathSetting.Multiple::new);
        };
    }

    // 변수(${home} 등)가 든 값은 공급자가 풀어 본다 — 여기서는 변수 없는 값만 절대 경로인지 본다
    private boolean isPath(String raw, Optional<ShellEnvironment> env, String key) {
        if (raw.contains(VARIABLE)) {
            return true;
        }
        boolean absolute = env.isPresent()
                ? WorkspacePath.of(env.get(), raw).isOk()
                : PATH_SYNTAXES.stream()
                        .anyMatch(syntax -> WorkspacePath.of(syntax, raw).isOk());
        if (!absolute) {
            ignore(key, IgnoredReason.NOT_ABSOLUTE_PATH);
        }
        return absolute;
    }

    private boolean isName(String raw, String key) {
        boolean name = !raw.equals(".")
                && !raw.equals("..")
                && raw.chars().noneMatch(c -> c == '/' || c == '\\' || c == '"' || c < 0x20 || c == 0x7f);
        if (!name) {
            ignore(key, IgnoredReason.INVALID_NAME);
        }
        return name;
    }

    // ---- 항목 ----

    // 없으면 비어 있다(경고 없음). 객체가 아니면 경고하고 비어 있다
    private Optional<ObjectNode> section(JsonNode node, String key) {
        if (node == null) {
            return Optional.empty();
        }
        if (node instanceof ObjectNode object) {
            return Optional.of(object);
        }
        ignore(key, IgnoredReason.NOT_OBJECT);
        return Optional.empty();
    }

    // 대소문자를 가리지 않는다 — 사람이 고치는 파일이다
    private <E extends Enum<E>> E enumValue(ObjectNode section, String key, String name, Class<E> type, E fallback) {
        JsonNode node = section.get(name);
        if (node == null) {
            return fallback;
        }
        return nonBlankString(node, key)
                .flatMap(raw -> constant(type, raw, key))
                .orElse(fallback);
    }

    private <E extends Enum<E>> Optional<E> constant(Class<E> type, String raw, String key) {
        String wanted = raw.strip().toUpperCase(Locale.ROOT);
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equals(wanted)) {
                return Optional.of(constant);
            }
        }
        ignore(key, IgnoredReason.UNKNOWN_VALUE);
        return Optional.empty();
    }

    private int boundedInt(ObjectNode section, String key, String name, int min, int max, int fallback) {
        JsonNode node = section.get(name);
        if (node == null) {
            return fallback;
        }
        if (!node.isIntegralNumber()) {
            ignore(key, IgnoredReason.NOT_INTEGER);
            return fallback;
        }
        BigInteger value = node.bigIntegerValue();
        int used;
        if (value.compareTo(BigInteger.valueOf(min)) < 0) {
            used = min;
        } else if (value.compareTo(BigInteger.valueOf(max)) > 0) {
            used = max;
        } else {
            return value.intValueExact();
        }
        warnings.add(new ConfigWarning.OutOfRange(key, node.toString(), Integer.toString(used)));
        return used;
    }

    private double boundedDouble(ObjectNode section, String key, String name, double min, double max, double fallback) {
        JsonNode node = section.get(name);
        if (node == null) {
            return fallback;
        }
        if (!node.isNumber()) {
            ignore(key, IgnoredReason.NOT_NUMBER);
            return fallback;
        }
        double value = node.doubleValue();
        double used = Math.clamp(value, min, max);
        if (used != value) {
            warnings.add(new ConfigWarning.OutOfRange(key, node.toString(), Double.toString(used)));
        }
        return used;
    }

    // 위 경계(1)는 고정하고, 열린 아래 경계(0 이하)는 고정할 값이 없어 기본값을 쓴다
    private double threshold(ObjectNode thresholds, String name, double fallback) {
        String key = "monitor.thresholds." + name;
        JsonNode node = thresholds.get(name);
        if (node == null) {
            return fallback;
        }
        if (!node.isNumber()) {
            ignore(key, IgnoredReason.NOT_NUMBER);
            return fallback;
        }
        double value = node.doubleValue();
        if (MonitorConfig.isThreshold(value)) {
            return value;
        }
        double used = value > MonitorConfig.MAX_THRESHOLD ? MonitorConfig.MAX_THRESHOLD : fallback;
        warnings.add(new ConfigWarning.OutOfRange(key, node.toString(), Double.toString(used)));
        return used;
    }

    private Optional<Boolean> bool(JsonNode node, String key) {
        if (node == null) {
            return Optional.empty();
        }
        if (node.isBoolean()) {
            return Optional.of(node.booleanValue());
        }
        ignore(key, IgnoredReason.NOT_BOOLEAN);
        return Optional.empty();
    }

    private Optional<List<String>> globs(JsonNode node, String key) {
        return array(node, key)
                .map(array ->
                        elements(array, key, (raw, element) -> Optional.of(raw).filter(glob -> isGlob(glob, element))));
    }

    // 해석은 domain 이 한다 — 여기서는 읽을 수 있는지만 보고 못 읽는 항목을 알린다(#186)
    private boolean isGlob(String raw, String key) {
        if (PathPattern.of(raw).isOk()) {
            return true;
        }
        ignore(key, IgnoredReason.INVALID_GLOB);
        return false;
    }

    private Optional<Set<MonitorItem>> items(JsonNode node) {
        String key = "monitor.items";
        return array(node, key).map(array -> {
            Set<MonitorItem> items = EnumSet.noneOf(MonitorItem.class);
            items.addAll(elements(array, key, (raw, element) -> constant(MonitorItem.class, raw, element)));
            return items;
        });
    }

    // 형식만 본다 — 아직 설치되지 않은 공급자 id 는 틀린 값이 아니다. 같은 id 는 처음 것만 남긴다
    private Optional<List<String>> providers(JsonNode node) {
        String key = "toolkit.providers";
        return array(node, key)
                .map(array -> elements(
                        array, key, (raw, element) -> Optional.of(raw).filter(id -> isProviderId(id, element))))
                .map(ids -> List.copyOf(new LinkedHashSet<>(ids)));
    }

    // 원소마다 비어 있지 않은 문자열인지 보고 read 로 바꾼다. 못 쓰는 원소는 key[i] 로 경고하고 뺀다(파일 순서 유지)
    private <T> List<T> elements(ArrayNode array, String key, BiFunction<String, String, Optional<T>> read) {
        List<T> values = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String element = key + "[" + i + "]";
            nonBlankString(array.get(i), element)
                    .flatMap(raw -> read.apply(raw, element))
                    .ifPresent(values::add);
        }
        return values;
    }

    private boolean isProviderId(String raw, String key) {
        try {
            new ProviderId(raw);
            return true;
        } catch (IllegalArgumentException e) {
            ignore(key, IgnoredReason.INVALID_PROVIDER_ID);
            return false;
        }
    }

    private Optional<ArrayNode> array(JsonNode node, String key) {
        if (node == null) {
            return Optional.empty();
        }
        if (node instanceof ArrayNode array) {
            return Optional.of(array);
        }
        ignore(key, IgnoredReason.NOT_ARRAY);
        return Optional.empty();
    }

    // null · 빈 문자열은 "prefix 모드 끔"이라 경고하지 않는다
    private Optional<String> prefix(JsonNode node) {
        if (node == null || node.isNull()) {
            return Optional.empty();
        }
        if (node.isString()) {
            return Optional.of(node.stringValue()).filter(raw -> !raw.isBlank());
        }
        ignore("keys.prefix", IgnoredReason.NOT_STRING);
        return Optional.empty();
    }

    private Map<String, String> bindings(JsonNode node) {
        Map<String, String> bindings = new HashMap<>();
        Optional<ObjectNode> object = section(node, "keys.bindings");
        if (object.isEmpty()) {
            return bindings;
        }
        for (Map.Entry<String, JsonNode> entry : object.get().properties()) {
            if (entry.getKey().isBlank()) {
                ignore("keys.bindings", IgnoredReason.EMPTY_NAME);
            } else {
                nonBlankString(entry.getValue(), "keys.bindings." + entry.getKey())
                        .ifPresent(keystroke -> bindings.put(entry.getKey(), keystroke));
            }
        }
        return bindings;
    }

    /** 비어 있지 않은 문자열이면 그 값. 없으면 비어 있고, 다른 형식이면 경고하고 비어 있다. */
    Optional<String> nonBlankString(JsonNode node, String key) {
        if (node == null) {
            return Optional.empty();
        }
        if (node.isString() && !node.stringValue().isBlank()) {
            return Optional.of(node.stringValue());
        }
        ignore(key, IgnoredReason.NOT_NON_EMPTY_STRING);
        return Optional.empty();
    }

    private void ignore(String key, IgnoredReason reason) {
        warnings.add(new ConfigWarning.IgnoredValue(key, reason));
    }

    private boolean autoConnectUsage(JsonNode node, boolean absent) {
        return node == null ? absent : bool(node, "toolkit.autoConnectUsage").orElse(false);
    }
}
