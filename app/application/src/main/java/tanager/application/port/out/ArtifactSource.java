package tanager.application.port.out;

import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ProviderId;

/**
 * AI 도구가 한 폴더에서 만든 것을 찾는 공급자(SPI, FR-TK-12, #330). {@code ServiceLoader} 로 여럿 찾는다. 도구가 만들었다고 확신할 수 있는 것만
 * 돌려준다. 읽기 전용이고 경로 · 크기 · 시각만 꺼낸다 — 대화 기록 · 도구 출력의 내용은 결과에도 로그에도 남기지 않는다.
 */
public interface ArtifactSource {

    /** 공급자 식별자 — 같은 도구의 {@link ToolkitProvider#id()} 와 같다. */
    ProviderId id();

    /** 이 환경을 읽을 수 있는지. 순수 · 빠르다. */
    boolean supports(ShellEnvironment env);

    /** 홈을 물을 때 같이 읽을 그 환경의 환경 변수 이름. 기본은 없음. */
    default Set<String> variables() {
        return Set.of();
    }

    /**
     * {@code folder} 의 산출물을 찾는 대로 {@code sink} 에 넘긴다(최근 대화부터). 블로킹이고 오래 걸릴 수 있다 — EDT · {@code StateActor} 에서 부르지
     * 않는다. 예외를 던지지 않는다: 못 읽은 파일 · 모르는 모양은 건너뛴다.
     */
    void scan(ProviderQuery query, WorkspacePath folder, ScanSink<ArtifactPart> sink);
}
