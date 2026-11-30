package tanager.application.port.out;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import tanager.domain.history.ShellEnvironment;

/**
 * 공급자 하나의 위치 지정(config {@code toolkit.paths.<공급자>}, #251). 모든 환경에 쓰는 값과 환경별 값(환경별이 이긴다)을 담는다. 키는 공급자가
 * 정한다 — 코어는 키의 뜻을 모른다.
 *
 * @param all 모든 환경에 쓰는 값
 * @param byEnvironment 환경별 값({@code windows} · {@code wsl:<배포판>} 으로 적은 것)
 */
public record ProviderPaths(
        Map<String, PathSetting> all, Map<ShellEnvironment, Map<String, PathSetting>> byEnvironment) {
    private static final ProviderPaths NONE = new ProviderPaths(Map.of(), Map.of());

    public ProviderPaths {
        all = Map.copyOf(all);
        Map<ShellEnvironment, Map<String, PathSetting>> copy = new HashMap<>();
        for (Map.Entry<ShellEnvironment, Map<String, PathSetting>> entry : byEnvironment.entrySet()) {
            copy.put(Objects.requireNonNull(entry.getKey(), "env"), Map.copyOf(entry.getValue()));
        }
        byEnvironment = Map.copyOf(copy);
    }

    /** 지정이 없다. */
    public static ProviderPaths none() {
        return NONE;
    }

    /** 그 환경에서 쓸 값 — 모든 환경의 값 위에 그 환경의 값을 덮는다. 수정할 수 없다. */
    public Map<String, PathSetting> forEnvironment(ShellEnvironment env) {
        Objects.requireNonNull(env, "env");
        Map<String, PathSetting> own = byEnvironment.getOrDefault(env, Map.of());
        if (own.isEmpty()) {
            return all;
        }
        Map<String, PathSetting> merged = new HashMap<>(all);
        merged.putAll(own);
        return Map.copyOf(merged);
    }
}
