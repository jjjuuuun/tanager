package tanager.application.port.in;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import tanager.application.port.out.Subscription;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ConversationScope;

/** AI 도구가 홈에 쌓아 둔 데이터 — 한 폴더 또는 대화 하나의 것과 폴더와 무관한 것(FR-TK-13, #330). 결과는 상태가 아니라 StateActor 를 거치지 않는다. 어느 메서드도 막지 않는다. */
public interface QueryToolDataUseCase {

    /**
     * {@code scope} 의 데이터를 백그라운드에서 재며 지금까지 찾은 것을 {@code listener}(UI 스레드)로 보낸다. 마지막 보고만 {@code READING} 이 아니다.
     * 그 폴더의 환경만 읽고, 실행 중 세션이 없는 WSL 배포판이면 읽지 않고 {@code ASLEEP} 으로 끝낸다 — VM 을 깨우지 않는다. 구독을 끊으면 멈춘다.
     */
    Subscription query(ConversationScope scope, Consumer<ToolDataReport> listener);

    /** 그 경로를 이 앱이 열 경로. 순수 — 파일시스템을 보지 않는다. */
    Optional<Path> hostPath(WorkspacePath path);
}
