package tanager.application.port.in;

import java.util.List;
import java.util.concurrent.CompletionStage;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.OutdatedTool;

/** 그 환경에 깔린 AI 도구가 최소 버전보다 낮은지(#392). 도구함 위의 안내가 쓴다. */
public interface CheckToolVersionsUseCase {

    /**
     * {@code env} 의 도구 중 최소 버전보다 낮은 것. 부른 스레드에서 읽지 않는다 — I/O 실행기에서 읽고 완료한다. 실행 중인 창이 있는 환경만 읽고(창이
     * 없는 WSL 배포판의 VM 을 깨우지 않는다), 한 환경은 앱 실행 동안 한 번만 읽는다. 읽지 못하면 빈 목록. 예외로 끝나지 않는다.
     */
    CompletionStage<List<OutdatedTool>> outdated(ShellEnvironment env);
}
