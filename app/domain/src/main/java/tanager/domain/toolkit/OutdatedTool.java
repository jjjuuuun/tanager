package tanager.domain.toolkit;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ShellEnvironment;

/**
 * 그 환경에 깔린 AI 도구가 Tanager 가 기대는 최소 버전보다 낮다(#392). 화면 문장은 UI 가 만든다(#137).
 *
 * @param provider 그 도구의 공급자
 * @param env 버전을 읽은 환경
 * @param required Tanager 가 기대는 최소 버전
 * @param actual 그 환경에서 읽은 버전({@code required} 보다 낮다)
 */
public record OutdatedTool(ProviderId provider, ShellEnvironment env, ToolVersion required, ToolVersion actual) {
    public OutdatedTool {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(env, "env");
        Objects.requireNonNull(required, "required");
        Objects.requireNonNull(actual, "actual");
        if (!actual.isBefore(required)) {
            throw new IllegalArgumentException("지금 버전이 최소보다 낮지 않다: " + actual + " ≥ " + required);
        }
    }

    /** 읽은 버전이 최소보다 낮으면 그 사실. 같거나 높거나 모르면 empty. 순수 함수다. */
    public static Optional<OutdatedTool> check(
            ProviderId provider, ShellEnvironment env, ToolVersion required, Optional<ToolVersion> actual) {
        return actual.filter(version -> version.isBefore(required))
                .map(version -> new OutdatedTool(provider, env, required, version));
    }
}
