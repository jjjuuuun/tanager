package tanager.application.port.in;

import java.util.List;
import java.util.Objects;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ConversationScope;

/**
 * 지금까지 찾은 산출물(FR-TK-12, #330).
 *
 * @param scope 물은 대상
 * @param parts 찾은 순서
 * @param complete 목록을 다 읽었는가
 * @param counting 목록은 다 읽었고 바뀐 줄을 아직 세는 중이다(#374) — 더 올 보고가 있다
 */
public record ArtifactReport(ConversationScope scope, List<ArtifactPart> parts, boolean complete, boolean counting) {
    public ArtifactReport {
        Objects.requireNonNull(scope, "scope");
        parts = List.copyOf(parts);
        if (counting && !complete) {
            throw new IllegalArgumentException("목록을 다 읽기 전에는 세지 않는다");
        }
    }

    /** 세는 중이 아닌 보고. */
    public ArtifactReport(ConversationScope scope, List<ArtifactPart> parts, boolean complete) {
        this(scope, parts, complete, false);
    }
}
