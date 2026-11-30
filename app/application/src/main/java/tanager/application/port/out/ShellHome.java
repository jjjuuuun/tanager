package tanager.application.port.out;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.WorkspacePath;

/**
 * 그 환경의 홈과, 홈을 물을 때 같이 읽은 환경 변수 값(#251, {@link HostFiles#home(tanager.domain.history.ShellEnvironment,
 * java.util.Set)}). 물은 이름 중 그 환경에 설정된 것만 담는다. 값은 원문이다 — 경로인지는 쓰는 쪽이 판단한다.
 */
public record ShellHome(WorkspacePath home, Map<String, String> variables) {
    public ShellHome {
        Objects.requireNonNull(home, "home");
        variables = Map.copyOf(variables);
    }

    /** 그 이름의 값. 설정되지 않았거나 묻지 않았으면 empty. */
    public Optional<String> variable(String name) {
        return Optional.ofNullable(variables.get(Objects.requireNonNull(name, "name")));
    }
}
