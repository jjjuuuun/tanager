package tanager.application.port.out;

import java.util.Objects;
import tanager.domain.history.ShellEnvironment;

/**
 * 사용률 연결을 보거나 한 결과 하나(#390).
 *
 * @param env 그 환경
 * @param state 지금 상태
 * @param changed 이번에 파일을 만들거나 고쳤는가 — {@link UsageLinkState#CONNECTED} 일 때만 true 일 수 있다
 */
public record UsageLink(ShellEnvironment env, UsageLinkState state, boolean changed) {
    public UsageLink {
        Objects.requireNonNull(env, "env");
        Objects.requireNonNull(state, "state");
        if (changed && state != UsageLinkState.CONNECTED) {
            throw new IllegalArgumentException("연결하지 못했는데 바꿨다고 한다: " + state);
        }
    }

    /** 파일을 바꾸지 않은 결과. */
    public static UsageLink of(ShellEnvironment env, UsageLinkState state) {
        return new UsageLink(env, state, false);
    }
}
