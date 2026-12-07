package tanager.adapter.toolkit.claude;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import tanager.application.port.out.PathSetting;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ToolkitWarning.PathIgnored;

/**
 * 한 환경에서 Claude Code 가 쓰는 위치(#251) — {@link ClaudePaths} 의 원문을 그 환경의 경로와 앱이 읽을 경로로 바꾼다. 도구함과 대화 가져오기가 같이
 * 쓴다(원본 경로와 대화 기록 위치가 같은 해석에서 나온다).
 *
 * <p>설정한 위치가 그 환경의 절대 경로가 아니면({@link PathIgnored.Reason#INVALID}) 또는 그 키 자신의 설정이 가리키는 곳이 없으면({@link
 * PathIgnored.Reason#MISSING}) 그 설정을 빼고 다시 풀어 다음 후보({@code CLAUDE_CONFIG_DIR} · 기본 위치)로 계속한다. 설정이 없으면 파일시스템을
 * 보지 않는다 — 기본 위치의 결과와 지문 입력은 #251 이전과 같다.
 *
 * @param managedDir 관리형(조직 배포) 폴더
 * @param userDir 사용자 범위 폴더(기본 {@code ~/.claude})
 * @param userConfigFile 사용자 설정 파일(기본 {@code ~/.claude.json})
 * @param projectsDir 대화 기록 폴더(기본 {@code ~/.claude/projects})
 * @param projectDirName 프로젝트 안의 구성 폴더 이름(기본 {@code .claude})
 * @param extraProjectDirs 프로젝트 범위로 더 읽을 폴더(설정 순)
 * @param usageFile 사용률 파일(기본 {@code ~/.claude/tanager-usage.json}, #326). 아직 없어도 된다 — 사용자의 상태줄 스크립트가 만든다
 * @param tempDir Claude Code 의 임시 폴더({@code claude} · {@code claude-<uid>})가 있는 폴더(#330)
 * @param ignored 쓰지 못한 설정(키 → 이유, 키마다 하나)
 */
record ClaudeLocations(
        Optional<Location> managedDir,
        Optional<Location> userDir,
        Optional<Location> userConfigFile,
        Optional<Location> projectsDir,
        String projectDirName,
        List<Location> extraProjectDirs,
        Optional<Location> usageFile,
        Optional<Location> tempDir,
        Map<String, PathIgnored.Reason> ignored) {

    private static final String DEFAULT_PROJECT_DIR_NAME = ".claude";
    /** 대화별 컨텍스트 파일을 두는 폴더 이름 — 사용률 파일 옆(#376). */
    static final String CONTEXT_DIR_NAME = "tanager-context";

    ClaudeLocations {
        Objects.requireNonNull(managedDir, "managedDir");
        Objects.requireNonNull(userDir, "userDir");
        Objects.requireNonNull(userConfigFile, "userConfigFile");
        Objects.requireNonNull(projectsDir, "projectsDir");
        Objects.requireNonNull(projectDirName, "projectDirName");
        extraProjectDirs = List.copyOf(extraProjectDirs);
        Objects.requireNonNull(usageFile, "usageFile");
        Objects.requireNonNull(tempDir, "tempDir");
        ignored = Map.copyOf(ignored);
    }

    /**
     * 대화마다의 컨텍스트 사용률 파일({@code <세션 ID>.json})을 상태줄 스크립트가 남기는 폴더(#376) — 사용률 파일 옆의 {@value #CONTEXT_DIR_NAME}.
     * 사용률 파일을 옮기면 같이 옮겨 간다. 아직 없어도 된다 — 스크립트가 만든다.
     */
    Optional<Location> contextDir() {
        return usageFile.flatMap(file -> file.sibling(CONTEXT_DIR_NAME));
    }

    /**
     * @param home 그 환경의 홈. 모르면 홈 아래의 기본 위치가 없다(설정 · {@code CLAUDE_CONFIG_DIR} 은 쓴다)
     * @param variables 그 환경의 환경 변수(이름 → 원문). 그 환경의 절대 경로인 값만 쓴다
     * @param overrides 사용자 설정(그 환경에 쓸 것으로 합친 것)
     * @param hostOf 환경 경로 → 앱이 읽을 경로
     * @param exists 앱이 읽을 경로가 있는가 — 설정한 위치에만 묻는다(도구함은 지문 입력으로 적는다)
     */
    static ClaudeLocations resolve(
            ShellEnvironment env,
            Optional<WorkspacePath> home,
            Map<String, String> variables,
            Map<String, PathSetting> overrides,
            Function<WorkspacePath, Optional<Path>> hostOf,
            Predicate<Path> exists) {
        Function<WorkspacePath, Optional<Path>> host = path -> underHome(path, home, hostOf);
        Map<String, String> vars = new HashMap<>();
        home.ifPresent(h -> vars.put("home", h.path()));
        for (String name : ClaudePaths.environmentVariables()) {
            Optional.ofNullable(variables.get(name))
                    .filter(raw -> WorkspacePath.of(env, raw).isOk())
                    .ifPresent(raw -> vars.put("env:" + name, raw));
        }
        Map<String, PathIgnored.Reason> ignored = new LinkedHashMap<>();
        Map<String, PathSetting> active = new HashMap<>(overrides);
        active.keySet().retainAll(ClaudePaths.PATH_KEYS.keySet());
        // 설정 하나를 뺄 때마다 다시 푼다 — 설정 수 + 1 번이면 끝난다
        for (int round = 0; ; round++) {
            ClaudePaths paths = ClaudePaths.resolve(env.family(), vars, active);
            for (String key : paths.ignored()) {
                ignored.putIfAbsent(key, PathIgnored.Reason.INVALID);
            }
            Map<String, PathIgnored.Reason> bad = new LinkedHashMap<>();
            Map<String, Location> located = new HashMap<>();
            for (String key : List.of(
                    ClaudePaths.MANAGED_DIR,
                    ClaudePaths.USER_DIR,
                    ClaudePaths.USER_CONFIG_FILE,
                    ClaudePaths.PROJECTS_DIR)) {
                locate(env, paths, key, host, exists, bad).ifPresent(location -> located.put(key, location));
            }
            // 있는지 보지 않는다 — 연결 전이면 없고, 다른 파일로 넘어가면 엉뚱한 값을 보인다. 도구함 지문에도 들어가지 않는다(#326)
            for (String key : List.of(ClaudePaths.USAGE_FILE, ClaudePaths.TEMP_DIR)) {
                locate(env, paths, key, host, _ -> true, bad).ifPresent(location -> located.put(key, location));
            }
            String dirName = paths.value(ClaudePaths.PROJECT_DIR_NAME).orElse(DEFAULT_PROJECT_DIR_NAME);
            if (!isName(dirName)) {
                paths.overridesOf(ClaudePaths.PROJECT_DIR_NAME)
                        .forEach(k -> bad.putIfAbsent(k, PathIgnored.Reason.INVALID));
                dirName = DEFAULT_PROJECT_DIR_NAME;
            }
            if (!bad.isEmpty() && round <= overrides.size()) {
                bad.forEach(ignored::putIfAbsent);
                active = new HashMap<>(ClaudePaths.without(active, bad.keySet()));
                continue;
            }
            List<Location> extra = new ArrayList<>();
            for (String raw : paths.extraProjectDirs()) {
                Optional<WorkspacePath> path = WorkspacePath.of(env, raw).value();
                if (path.isEmpty()) {
                    ignored.putIfAbsent(ClaudePaths.EXTRA_PROJECT_DIRS, PathIgnored.Reason.INVALID);
                    continue;
                }
                Optional<Location> location = locate(path.get(), host).filter(l -> exists.test(l.host()));
                if (location.isEmpty()) {
                    ignored.putIfAbsent(ClaudePaths.EXTRA_PROJECT_DIRS, PathIgnored.Reason.MISSING);
                }
                location.ifPresent(extra::add);
            }
            return new ClaudeLocations(
                    Optional.ofNullable(located.get(ClaudePaths.MANAGED_DIR)),
                    Optional.ofNullable(located.get(ClaudePaths.USER_DIR)),
                    Optional.ofNullable(located.get(ClaudePaths.USER_CONFIG_FILE)),
                    Optional.ofNullable(located.get(ClaudePaths.PROJECTS_DIR)),
                    dirName,
                    extra,
                    Optional.ofNullable(located.get(ClaudePaths.USAGE_FILE)),
                    Optional.ofNullable(located.get(ClaudePaths.TEMP_DIR)),
                    ignored);
        }
    }

    // 원문 → 위치. 그 환경의 경로가 아니면 쓴 설정 모두가 INVALID, 그 키 자신의 설정이 가리키는 곳이 없으면 MISSING
    private static Optional<Location> locate(
            ShellEnvironment env,
            ClaudePaths paths,
            String key,
            Function<WorkspacePath, Optional<Path>> host,
            Predicate<Path> exists,
            Map<String, PathIgnored.Reason> bad) {
        Optional<String> raw = paths.value(key);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        Set<String> used = paths.overridesOf(key);
        Optional<WorkspacePath> path = WorkspacePath.of(env, raw.get()).value();
        if (path.isEmpty()) {
            used.forEach(k -> bad.putIfAbsent(k, PathIgnored.Reason.INVALID));
            return Optional.empty();
        }
        Optional<Location> location = locate(path.get(), host);
        // 파생된 위치(userDir 를 옮겨 따라온 .claude.json 등)는 없어도 된다 — Claude Code 도 처음엔 만들지 않는다
        if (used.contains(key) && location.map(l -> !exists.test(l.host())).orElse(true)) {
            bad.putIfAbsent(key, PathIgnored.Reason.MISSING);
            return Optional.empty();
        }
        return location;
    }

    /**
     * 홈 아래의 위치는 홈의 앱 경로에 이름을 이어 만든다 — #251 이전과 같은 앱 경로({@code <홈의 앱 경로>/.claude} …)다. 홈 밖은 변환 함수에
     * 맡긴다.
     */
    private static Optional<Path> underHome(
            WorkspacePath path, Optional<WorkspacePath> home, Function<WorkspacePath, Optional<Path>> host) {
        if (home.isPresent()) {
            List<String> names = new ArrayList<>();
            Optional<WorkspacePath> current = Optional.of(path);
            while (current.isPresent() && !current.get().equals(home.get())) {
                List<String> segments = current.get().segments();
                if (segments.isEmpty()) {
                    current = Optional.empty();
                } else {
                    names.addFirst(segments.getLast());
                    current = current.get().parent();
                }
            }
            if (current.isPresent()) {
                return host.apply(home.get()).map(base -> {
                    Path out = base;
                    for (String name : names) {
                        out = out.resolve(name);
                    }
                    return out;
                });
            }
        }
        return host.apply(path);
    }

    private static Optional<Location> locate(WorkspacePath path, Function<WorkspacePath, Optional<Path>> host) {
        return host.apply(path).map(hostPath -> new Location(path, hostPath));
    }

    // 폴더 이름 하나 — 구분자 · . · .. · 따옴표 · 제어 문자 없음
    static boolean isName(String name) {
        return !name.isBlank()
                && !name.equals(".")
                && !name.equals("..")
                && name.chars().noneMatch(c -> c == '/' || c == '\\' || c == '"' || c < 0x20 || c == 0x7f);
    }
}
