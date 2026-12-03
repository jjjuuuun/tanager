package tanager.application.port.in;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import tanager.application.port.out.Subscription;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ConversationScope;

/** 한 폴더 또는 대화 하나의 산출물(FR-TK-12, #330). 결과는 상태가 아니라 StateActor 를 거치지 않는다. 어느 메서드도 막지 않는다. */
public interface QueryArtifactsUseCase {

    /**
     * {@code scope} 의 산출물을 백그라운드에서 읽으며 지금까지 찾은 것을 {@code listener}(UI 스레드)로 보낸다. 마지막 보고만 {@code complete} 다.
     * 돌려준 구독을 끊으면 읽기를 멈추고 더 보고하지 않는다 — 대상이 바뀌거나 화면을 닫으면 끊는다.
     */
    Subscription query(ConversationScope scope, Consumer<ArtifactReport> listener);

    /** 그 경로를 이 앱이 열 경로. 순수 — 파일시스템을 보지 않는다. */
    Optional<Path> hostPath(WorkspacePath path);
}
