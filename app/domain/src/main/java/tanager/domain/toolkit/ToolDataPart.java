package tanager.domain.toolkit;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ConversationId;
import tanager.domain.history.WorkspacePath;

/**
 * AI 도구가 홈에 쌓아 둔 데이터 조각(FR-TK-13, #330). 경로 · 크기 · 시각만 담는다 — 내용은 담지 않는다.
 *
 * @param kind 종류
 * @param folder 도구가 정한 폴더 이름 — 대화 기록이면 프로젝트 폴더, 내부 파일이면 그 폴더
 * @param project 대화를 시작한 폴더. 모르면 empty
 * @param conversation 대화. 내부 파일이면 empty
 * @param item 크기
 */
public record ToolDataPart(
        Kind kind,
        String folder,
        Optional<WorkspacePath> project,
        Optional<ConversationId> conversation,
        StoredItem item) {

    /** 데이터 종류. */
    public enum Kind {
        /** 대화 기록(서브에이전트 기록 · 긴 도구 결과 포함). */
        CONVERSATION,
        /** 되감기용 파일 스냅샷. */
        REWIND,
        /** 도구가 안에서 쓰는 파일. */
        INTERNAL
    }

    public ToolDataPart {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(folder, "folder");
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(conversation, "conversation");
        Objects.requireNonNull(item, "item");
    }
}
