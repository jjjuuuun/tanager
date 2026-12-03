package tanager.application.port.in;

import java.util.List;
import java.util.Objects;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ToolDataPart;

/**
 * 지금까지 잰 AI 도구 데이터(FR-TK-13, #330 · #353).
 *
 * @param scope 물은 대상
 * @param parts 찾은 순서
 * @param progress 다 읽었는가
 */
public record ToolDataReport(ConversationScope scope, List<ToolDataPart> parts, Progress progress) {

    /** 어디까지 읽었는가. */
    public enum Progress {
        READING,
        COMPLETE,
        /** 그 폴더가 실행 중 세션이 없는 WSL 에 있어 읽지 않고 끝냈다 — VM 을 깨우지 않는다. */
        ASLEEP
    }

    public ToolDataReport {
        Objects.requireNonNull(scope, "scope");
        parts = List.copyOf(parts);
        Objects.requireNonNull(progress, "progress");
    }
}
