package tanager.domain.toolkit;

import java.util.Objects;
import tanager.domain.history.WorkspacePath;

/**
 * AI 도구가 대화에서 만들거나 고친 파일 하나(FR-TK-12, #330). 경로만 담는다 — 내용은 담지 않는다.
 *
 * @param change 대화 안에서 새로 만들었으면 그 뒤 고쳤어도 {@link Change#CREATED}
 * @param exists 지금 있는가
 */
public record TouchedFile(WorkspacePath file, Change change, boolean exists) {

    /** 도구가 그 파일에 한 일. */
    public enum Change {
        CREATED,
        EDITED
    }

    public TouchedFile {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(change, "change");
    }
}
