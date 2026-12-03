package tanager.application.port.out;

import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolDataPart;

/**
 * AI 도구가 그 환경의 홈에 쌓아 둔 데이터의 크기를 — 한 폴더 또는 대화 하나의 것과 폴더와 무관한 것만 — 재는 공급자(SPI, FR-TK-13, #330). {@code ServiceLoader} 로 여럿 찾는다. 읽기 전용이다 — 경로 ·
 * 크기 · 시각만 꺼내고 비밀 파일은 열지 않는다.
 */
public interface ToolDataSource {

    /** 공급자 식별자 — 같은 도구의 {@link ToolkitProvider#id()} 와 같다. */
    ProviderId id();

    /** 이 환경을 읽을 수 있는지. 순수 · 빠르다. */
    boolean supports(ShellEnvironment env);

    /** 홈을 물을 때 같이 읽을 그 환경의 환경 변수 이름. 기본은 없음. */
    default Set<String> variables() {
        return Set.of();
    }

    /**
     * {@code scope} 의 데이터와 어느 폴더와도 이을 수 없는 것을 찾는 대로 {@code sink} 에 넘긴다. 다른 폴더의 것은 재지도 않는다. 블로킹이고 예외를 던지지 않는다 — EDT · {@code
     * StateActor} 에서 부르지 않는다.
     */
    void scan(ProviderQuery query, ConversationScope scope, ScanSink<ToolDataPart> sink);
}
