package tanager.application.port.in;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import tanager.application.port.out.Subscription;
import tanager.domain.history.WorkspacePath;

/** AI 도구가 홈마다 쌓아 둔 데이터(FR-TK-13, #330). 결과는 상태가 아니라 StateActor 를 거치지 않는다. 어느 메서드도 막지 않는다. */
public interface QueryToolDataUseCase {

    /**
     * 읽어도 되는 환경(Windows, 실행 중 세션이 있는 WSL 배포판 — VM 을 깨우지 않는다)의 데이터를 백그라운드에서 재며 지금까지 찾은 것을 {@code
     * listener}(UI 스레드)로 보낸다. 마지막 보고만 {@code complete} 다. 구독을 끊으면 멈춘다.
     */
    Subscription query(Consumer<ToolDataReport> listener);

    /** 그 경로를 이 앱이 열 경로. 순수 — 파일시스템을 보지 않는다. */
    Optional<Path> hostPath(WorkspacePath path);
}
