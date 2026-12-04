package tanager.application.port.out;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/**
 * 한 환경의 AI 도구 파일을 읽는 공급자({@link UsageSource} 등)가 받는 것(#326). {@link ConversationQuery} 와 같은 틀이다 — 공급자는 OS 를 모른
 * 채 {@code host} 로만 파일에 닿는다.
 *
 * @param env 읽을 환경
 * @param home 그 환경의 홈(그 환경의 경로)
 * @param variables 공급자가 원한 그 환경의 환경 변수 중 설정된 것
 * @param paths 설정 {@code toolkit.paths} 중 이 공급자 · 그 환경의 위치 지정. 비면 기본 위치
 * @param host 환경 경로 → 앱이 읽을 경로(열 수 없으면 empty)
 * @param replace 그 환경 안에서 권한을 지키며 파일을 바꾸는 방법(#390 — 사용률 자동 연결만 쓴다)
 */
public record ProviderQuery(
        ShellEnvironment env,
        WorkspacePath home,
        Map<String, String> variables,
        Map<String, PathSetting> paths,
        Function<WorkspacePath, Optional<Path>> host,
        ModeKeepingReplace replace) {
    /** 권한을 지키며 바꾸는 방법이 없는 쿼리. */
    public ProviderQuery(
            ShellEnvironment env,
            WorkspacePath home,
            Map<String, String> variables,
            Map<String, PathSetting> paths,
            Function<WorkspacePath, Optional<Path>> host) {
        this(env, home, variables, paths, host, ModeKeepingReplace.none());
    }

    public ProviderQuery {
        Objects.requireNonNull(env, "env");
        Objects.requireNonNull(home, "home");
        variables = Map.copyOf(variables);
        paths = Map.copyOf(paths);
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(replace, "replace");
        if (!home.env().equals(env)) {
            throw new IllegalArgumentException("홈이 다른 환경의 경로다: " + home);
        }
    }
}
