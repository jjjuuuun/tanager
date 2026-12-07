package tanager.application.port.out;

import java.util.Optional;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolVersion;

/**
 * AI 도구가 그 환경에 깔린 버전과 Tanager 가 기대는 최소 버전(SPI, #392). {@code ServiceLoader} 로 여럿 찾는다. 파일을 쓰지 않는다 — 프로그램은
 * {@link ProgramRunner} 로만 돌린다.
 */
public interface ToolVersionSource {

    /** 공급자 식별자 — 같은 도구의 {@link ToolkitProvider#id()} 와 같다. */
    ProviderId id();

    /** 이 환경의 버전을 읽을 수 있는지. 순수 · 빠르다. */
    boolean supports(ShellEnvironment env);

    /** Tanager 의 기능이 모두 동작하는 가장 낮은 버전. */
    ToolVersion minimum();

    /** 그 환경에 깔린 버전. 모르면 empty. 블로킹이고 예외를 던지지 않는다 — EDT · {@code StateActor} 에서 부르지 않는다. */
    Optional<ToolVersion> installed(ProviderQuery query, ProgramRunner programs);
}
