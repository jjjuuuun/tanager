package tanager.application.port.out;

import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ChangeSummary;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.ProviderId;

/**
 * AI 도구가 한 폴더 또는 대화 하나에서 만든 것을 찾는 공급자(SPI, FR-TK-12, #330). {@code ServiceLoader} 로 여럿 찾는다. 도구가 만들었다고 확신할 수 있는 것만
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
     * {@code scope} 의 산출물을 찾는 대로 {@code sink} 에 넘긴다(최근 대화부터). 대화 하나면 그 대화와 이을 수 있는 것만이다. 블로킹이고 오래 걸릴 수 있다 — EDT · {@code StateActor} 에서 부르지
     * 않는다. 예외를 던지지 않는다: 못 읽은 파일 · 모르는 모양은 건너뛴다.
     */
    void scan(ProviderQuery query, ConversationScope scope, ScanSink<ArtifactPart> sink);

    /**
     * 대화가 파일 하나에 한 변화(#374): 그 대화가 처음 손대기 전 내용과 지금 내용. 읽기 전용 · 블로킹이고 예외를 던지지 않는다. 비교할 이전 내용을 모르면
     * {@link FileChange.NoSnapshot}. 기본은 늘 그렇다.
     */
    default FileChange change(ProviderQuery query, ChangedFile file) {
        return new FileChange.NoSnapshot();
    }

    /** 목록에 보일 {@link #change} 의 요약. 여러 파일을 차례로 묻는다 — 공급자는 바뀌지 않은 파일을 다시 읽지 않게 캐시할 수 있다. */
    default ChangeSummary summary(ProviderQuery query, ChangedFile file) {
        return change(query, file).summary();
    }
}
