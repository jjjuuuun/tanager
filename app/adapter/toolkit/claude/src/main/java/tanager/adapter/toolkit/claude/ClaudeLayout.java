package tanager.adapter.toolkit.claude;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import tanager.application.port.out.ToolkitQuery;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitWarning;

/**
 * Claude Code 구성 파일이 있는 곳(SDD §7.1). 사용자 · 관리형 위치는 {@link ClaudeLocations}(위치 표 + 설정 + {@code CLAUDE_CONFIG_DIR},
 * #251)가 정하고, 프로젝트 쪽(고른 폴더와 상위 폴더)은 여기서 고른 폴더를 따라 찾는다.
 *
 * @param project 고른 폴더(그 환경의 경로)
 * @param host 환경 경로 → 앱이 읽을 경로
 * @param locations 이 환경의 Claude Code 위치
 */
record ClaudeLayout(WorkspacePath project, Function<WorkspacePath, Optional<Path>> host, ClaudeLocations locations) {

    /**
     * 위로 올라가며 메모리를 찾을 최대 단계. {@code \\wsl.localhost} 에서는 단계마다 파일 시각을 묻는 왕복이 생긴다(#211).
     */
    static final int MAX_ANCESTORS = 32;

    /**
     * 한 범위의 구성 폴더({@code .claude/} 자리).
     *
     * @param extra 설정 {@code extraProjectDirs} 로 더한 폴더인가
     */
    record Root(ToolkitScope scope, Location dir, boolean extra) {}

    ClaudeLayout {
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(locations, "locations");
    }

    /** 쿼리의 위치. 설정한 위치가 있는지는 {@code out} 으로 묻고(지문 입력), 쓰지 못한 설정은 {@code out} 에 경고로 싣는다. */
    static ClaudeLayout of(ToolkitQuery query, Collector out) {
        ClaudeLocations locations = ClaudeLocations.resolve(
                query.path().env(), query.home(), query.variables(), query.paths(), query.host(), out::exists);
        for (Map.Entry<String, ToolkitWarning.PathIgnored.Reason> ignored :
                locations.ignored().entrySet()) {
            out.warning(new ToolkitWarning.PathIgnored(
                    ClaudeToolkitProvider.ID, ignored.getKey(), query.path().env(), ignored.getValue()));
        }
        return new ClaudeLayout(query.path(), query.host(), locations);
    }

    /** 앱이 프로젝트 폴더를 열 수 있는가. */
    boolean reachable() {
        return host.apply(project).isPresent();
    }

    /** 범위마다의 구성 폴더 — 프로젝트, 더한 프로젝트 폴더(설정 순), 사용자 순. 앱이 열 수 없는 쪽은 뺀다. */
    List<Root> roots() {
        List<Root> roots = new ArrayList<>();
        base().flatMap(dir -> dir.child(locations.projectDirName()))
                .ifPresent(dir -> roots.add(new Root(ToolkitScope.PROJECT, dir, false)));
        for (Location dir : locations.extraProjectDirs()) {
            roots.add(new Root(ToolkitScope.PROJECT, dir, true));
        }
        locations.userDir().ifPresent(dir -> roots.add(new Root(ToolkitScope.USER, dir, false)));
        return List.copyOf(roots);
    }

    /** 프로젝트 안의 구성 폴더 이름(기본 {@code .claude}). */
    String projectDirName() {
        return locations.projectDirName();
    }

    /** 사용자 설정 파일({@code ~/.claude.json} 자리). 모르거나 앱이 열 수 없으면 empty. */
    Optional<Location> userConfigFile() {
        return locations.userConfigFile();
    }

    /** 고른 폴더 자신. */
    Optional<Location> base() {
        return locate(project);
    }

    /** 고른 폴더의 부모부터 루트 쪽으로(가까운 순) 최대 {@link #MAX_ANCESTORS} 개. 앱이 열 수 없는 쪽은 뺀다. */
    List<Location> ancestors() {
        List<Location> ancestors = new ArrayList<>();
        Optional<WorkspacePath> current = project.parent();
        for (int step = 0; step < MAX_ANCESTORS && current.isPresent(); step++) {
            locate(current.get()).ifPresent(ancestors::add);
            current = current.get().parent();
        }
        return List.copyOf(ancestors);
    }

    /** 그 환경의 관리형 폴더. 앱이 열 수 없으면 empty. */
    Optional<Location> managed() {
        return locations.managedDir();
    }

    /** 대화 기록 · 자동 메모리 폴더({@code ~/.claude/projects} 자리). 모르거나 앱이 열 수 없으면 empty. */
    Optional<Location> projectsDir() {
        return locations.projectsDir();
    }

    /** 그 환경의 경로를 앱이 읽을 위치로. 열 수 없으면 empty. */
    Optional<Location> locate(WorkspacePath path) {
        return host.apply(path).map(hostPath -> new Location(path, hostPath));
    }
}
