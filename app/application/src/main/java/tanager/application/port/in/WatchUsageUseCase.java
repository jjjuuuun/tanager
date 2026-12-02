package tanager.application.port.in;

import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.UsageSetup;

/** AI 도구의 요금제 사용률 표시(FR-TK-11, #326). 결과는 저장 상태가 아니라 StateActor 를 거치지 않는다. 어느 메서드도 막지 않는다. */
public interface WatchUsageUseCase {

    /** 읽을 때마다 보고를 받는다. {@code listener} 는 UI 스레드(EDT)에서 불린다. 구독이 없으면 읽지 않는다. 첫 구독 때 바로 한 번 읽는다. */
    Subscription subscribe(Consumer<UsageReport> listener);

    /**
     * 도구가 남긴 파일을 지금 다시 읽는다(↻ · 창 활성화). 더 새 값을 만들어 내지는 않는다. 실패해도 예외로 끝나지 않는다. 읽는 중이면 그 읽기와 함께
     * 끝난다.
     */
    CompletionStage<Void> refresh();

    /** 지금 읽는 환경들에서 사용률을 남기게 하는 방법(연결 방법 창). I/O 스레드에서 만들어 완료한다. 예외로 끝나지 않는다. */
    CompletionStage<List<UsageSetup>> setups();
}
