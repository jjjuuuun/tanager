package tanager.application.port.out;

import java.util.List;
import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolUsage;

/**
 * AI 도구의 요금제 사용률을 읽는 공급자(SPI, FR-TK-11, #326). {@code ServiceLoader} 로 여럿 찾는다. 도구가 스스로 남긴 파일만 읽는다 — 로그인 정보
 * (토큰)를 읽거나 네트워크를 쓰지 않는다. 필요한 값만 꺼내고 나머지는 보관 · 로그하지 않는다. 파일을 쓰는 것은 {@link #connect} 하나뿐이다(#390,
 * ADR-0025).
 */
public interface UsageSource {

    /** 공급자 식별자 — 같은 도구의 {@link ToolkitProvider#id()} 와 같다(설정 {@code toolkit.providers} · {@code toolkit.paths} 의 키). */
    ProviderId id();

    /** 이 환경의 사용률을 읽을 수 있는지. 순수 · 빠르다. */
    boolean supports(ShellEnvironment env);

    /** 홈을 물을 때 같이 읽을 그 환경의 환경 변수 이름. 기본은 없음. */
    default Set<String> variables() {
        return Set.of();
    }

    /** 그 환경에 남아 있는 사용률. 블로킹이고 예외를 던지지 않는다 — EDT · {@code StateActor} 에서 부르지 않는다. */
    Result<ToolUsage, UsageError> read(ProviderQuery query);

    /** 그 환경에서 사용률을 남기게 하는 방법들(권하는 것부터)과 지금 연결 상태. 파일을 만들거나 고치지 않는다. 블로킹일 수 있다. */
    List<UsageSetup> setup(ProviderQuery query);

    /** 그 환경의 사용률 연결 상태(#390). 파일을 만들거나 고치지 않는다. 블로킹이고 예외를 던지지 않는다. 기본: 자동 연결을 하지 않는 공급자. */
    default UsageLink link(ProviderQuery query) {
        return UsageLink.of(query.env(), UsageLinkState.MANUAL);
    }

    /**
     * 아직 연결되지 않았고 안전하게 할 수 있으면 사용률을 남기게 연결한다(#390, ADR-0025). 이미 연결됐거나 안내만 할 경우면 아무것도 쓰지 않는다 — 여러 번
     * 불러도 한 번만 바뀐다. 블로킹이고 예외를 던지지 않는다. 기본은 {@link #link} 와 같다(쓰지 않는다).
     */
    default UsageLink connect(ProviderQuery query) {
        return link(query);
    }
}
