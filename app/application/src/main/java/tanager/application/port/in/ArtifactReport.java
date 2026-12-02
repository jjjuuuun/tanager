package tanager.application.port.in;

import java.util.List;
import java.util.Objects;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;

/**
 * 지금까지 찾은 산출물(FR-TK-12, #330).
 *
 * @param folder 물은 폴더
 * @param parts 찾은 순서
 * @param complete 다 읽었는가
 */
public record ArtifactReport(WorkspacePath folder, List<ArtifactPart> parts, boolean complete) {
    public ArtifactReport {
        Objects.requireNonNull(folder, "folder");
        parts = List.copyOf(parts);
    }
}
