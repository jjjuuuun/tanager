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
 * @param complete 다 읽었는가
 */
public record ArtifactReport(ConversationScope scope, List<ArtifactPart> parts, boolean complete) {
    public ArtifactReport {
        Objects.requireNonNull(scope, "scope");
        parts = List.copyOf(parts);
    }
}
