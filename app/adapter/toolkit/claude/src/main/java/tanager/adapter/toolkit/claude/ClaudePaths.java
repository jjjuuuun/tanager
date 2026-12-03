package tanager.adapter.toolkit.claude;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.application.port.out.PathSetting;
import tanager.domain.history.OsFamily;

/**
 * Claude Code 구성 파일 위치의 순수 해석기(#251). OS 계열마다의 기본값은 리소스 {@code claude-locations.properties} 의 데이터이고(코드 분기
 * 없음), 변수 값(홈 · 환경 변수)은 플랫폼이, 위치 지정은 사용자 설정이 준다. 우선순위: 설정 &gt; 그 환경의 {@code CLAUDE_CONFIG_DIR}(사용자
 * 폴더 계열만) &gt; OS 기본값. 결과는 그 환경의 경로 <b>원문</b>이다 — 절대 경로인지 · 있는지는 부르는 쪽({@link ClaudeLocations})이 본다.
 *
 * @param values 키 → 해석한 값(정해지지 않은 키는 없다)
 * @param extraProjectDirs 설정 {@code extraProjectDirs} 를 푼 값(설정 순)
 * @param ignored 풀 수 없어 무시한 설정 키
 */
record ClaudePaths(Map<String, Value> values, List<String> extraProjectDirs, Set<String> ignored) {

    static final String MANAGED_DIR = "managedDir";
    static final String USER_DIR = "userDir";
    static final String USER_CONFIG_FILE = "userConfigFile";
    static final String PROJECTS_DIR = "projectsDir";
    static final String PROJECT_DIR_NAME = "projectDirName";
    static final String EXTRA_PROJECT_DIRS = "extraProjectDirs";
    static final String USAGE_FILE = "usageFile";
    static final String TEMP_DIR = "tempDir";

    /** 설정 {@code toolkit.paths.claude-code} 에서 읽는 키와 모양. */
    static final Map<String, PathSetting.Shape> PATH_KEYS = Map.of(
            MANAGED_DIR, PathSetting.Shape.PATH,
            USER_DIR, PathSetting.Shape.PATH,
            USER_CONFIG_FILE, PathSetting.Shape.PATH,
            PROJECTS_DIR, PathSetting.Shape.PATH,
            PROJECT_DIR_NAME, PathSetting.Shape.NAME,
            EXTRA_PROJECT_DIRS, PathSetting.Shape.PATHS,
            USAGE_FILE, PathSetting.Shape.PATH,
            TEMP_DIR, PathSetting.Shape.PATH);

    /** 위치 표에서 풀어 내는 키(값 하나). */
    static final List<String> RESOLVED_KEYS =
            List.of(MANAGED_DIR, USER_DIR, USER_CONFIG_FILE, PROJECTS_DIR, PROJECT_DIR_NAME, USAGE_FILE, TEMP_DIR);

    private static final LocationTable TABLE = LocationTable.load("claude-locations.properties");
    private static final String HOME = "home";
    private static final String ENV_PREFIX = "env:";
    private static final String CONFIG_PREFIX = "config:";

    /**
     * 해석한 값 하나.
     *
     * @param raw 그 환경의 경로 원문(또는 이름)
     * @param overrides 이 값을 만드는 데 쓴 설정 키(기본값이면 비었다)
     */
    record Value(String raw, Set<String> overrides) {
        Value {
            Objects.requireNonNull(raw, "raw");
            overrides = Set.copyOf(overrides);
        }
    }

    ClaudePaths {
        values = Map.copyOf(values);
        extraProjectDirs = List.copyOf(extraProjectDirs);
        ignored = Set.copyOf(ignored);
    }

    /**
     * @param vars {@code home} → 그 환경의 홈, {@code env:<이름>} → 그 환경의 환경 변수(모르면 없다)
     * @param overrides 사용자 설정(키는 {@link #PATH_KEYS}, 모르는 키는 보지 않는다)
     */
    static ClaudePaths resolve(OsFamily family, Map<String, String> vars, Map<String, PathSetting> overrides) {
        return new Resolver(TABLE, family, vars, overrides).run();
    }

    /** 위치 표가 쓰는 환경 변수 이름 — 홈과 같이 묻는다. */
    static Set<String> environmentVariables() {
        return TABLE.environmentVariables();
    }

    /** {@code keys} 를 뺀 설정 — 쓸 수 없던 설정을 빼고 다시 풀 때 쓴다. */
    static Map<String, PathSetting> without(Map<String, PathSetting> overrides, Set<String> keys) {
        Map<String, PathSetting> kept = new HashMap<>(overrides);
        kept.keySet().removeAll(keys);
        return Map.copyOf(kept);
    }

    /** 그 키의 값 원문. 정해지지 않았으면 empty. */
    Optional<String> value(String key) {
        return Optional.ofNullable(values.get(key)).map(Value::raw);
    }

    /** 그 키의 값을 만드는 데 쓴 설정 키. */
    Set<String> overridesOf(String key) {
        return Optional.ofNullable(values.get(key)).map(Value::overrides).orElse(Set.of());
    }

    /** 한 번의 해석. 키마다 한 번만 풀고(메모), 풀고 있는 키를 다시 만나면(순환) 풀 수 없음이다. */
    private static final class Resolver {
        private final LocationTable table;
        private final OsFamily family;
        private final Map<String, String> vars;
        private final Map<String, PathSetting> overrides;
        private final Map<String, Optional<Value>> memo = new HashMap<>();
        private final Set<String> resolving = new HashSet<>();
        private final Set<String> ignored = new HashSet<>();

        Resolver(LocationTable table, OsFamily family, Map<String, String> vars, Map<String, PathSetting> overrides) {
            this.table = table;
            this.family = Objects.requireNonNull(family, "family");
            this.vars = Map.copyOf(vars);
            this.overrides = Map.copyOf(overrides);
        }

        ClaudePaths run() {
            Map<String, Value> values = new HashMap<>();
            for (String key : RESOLVED_KEYS) {
                key(key).ifPresent(value -> values.put(key, value));
            }
            List<String> extra = new ArrayList<>();
            PathSetting setting = overrides.get(EXTRA_PROJECT_DIRS);
            if (setting != null) {
                for (String raw : setting.values()) {
                    Optional<Value> value = expand(raw, Set.of(EXTRA_PROJECT_DIRS));
                    if (value.isPresent()) {
                        extra.add(value.get().raw());
                    } else {
                        ignored.add(EXTRA_PROJECT_DIRS);
                    }
                }
            }
            return new ClaudePaths(values, extra, ignored);
        }

        private Optional<Value> key(String key) {
            Optional<Value> known = memo.get(key);
            if (known != null) {
                return known;
            }
            if (!resolving.add(key)) {
                return Optional.empty();
            }
            Optional<Value> value = override(key);
            if (value.isEmpty()) {
                for (String candidate : table.candidates(key, family).orElse(List.of())) {
                    value = expand(candidate, Set.of());
                    if (value.isPresent()) {
                        break;
                    }
                }
            }
            resolving.remove(key);
            memo.put(key, value);
            return value;
        }

        // 그 키의 설정(값 하나). 풀 수 없거나 모양이 틀리면 무시하고 알린다
        private Optional<Value> override(String key) {
            PathSetting setting = overrides.get(key);
            if (setting == null || !PATH_KEYS.containsKey(key) || key.equals(EXTRA_PROJECT_DIRS)) {
                return Optional.empty();
            }
            Optional<Value> value = switch (setting) {
                case PathSetting.Single(String raw) -> expand(raw, Set.of(key));
                case PathSetting.Multiple _ -> Optional.empty();
            };
            if (value.isEmpty()) {
                ignored.add(key);
            }
            return value;
        }

        private Optional<Value> expand(String template, Set<String> used) {
            Optional<List<LocationTable.Template.Part>> parts = LocationTable.Template.parse(template);
            if (parts.isEmpty()) {
                return Optional.empty();
            }
            StringBuilder out = new StringBuilder();
            Set<String> overridesUsed = new HashSet<>(used);
            for (LocationTable.Template.Part part : parts.get()) {
                switch (part) {
                    case LocationTable.Template.Part.Text(String text) -> out.append(text);
                    case LocationTable.Template.Part.Variable(String name) -> {
                        Optional<Value> value = variable(name);
                        if (value.isEmpty()) {
                            return Optional.empty();
                        }
                        out.append(value.get().raw());
                        overridesUsed.addAll(value.get().overrides());
                    }
                }
            }
            return Optional.of(new Value(out.toString(), overridesUsed));
        }

        private Optional<Value> variable(String name) {
            if (name.equals(HOME) || name.startsWith(ENV_PREFIX)) {
                return Optional.ofNullable(vars.get(name))
                        .filter(raw -> !raw.isBlank())
                        .map(raw -> new Value(raw, Set.of()));
            }
            if (name.startsWith(CONFIG_PREFIX)) {
                String key = name.substring(CONFIG_PREFIX.length());
                return override(key);
            }
            return key(name);
        }
    }
}
