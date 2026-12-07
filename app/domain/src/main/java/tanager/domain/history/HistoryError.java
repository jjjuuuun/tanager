package tanager.domain.history;

import java.util.Objects;

/** 작업 경로 이력을 바꿀 수 없는 이유. */
public sealed interface HistoryError {

    /** 이력에 그 경로가 없다. */
    record NotFound(WorkspacePath path) implements HistoryError {
        public NotFound {
            Objects.requireNonNull(path, "path");
        }
    }

    /** 지금 가져온 대화 목록에 그 대화가 없다(#377 — 그사이 기록이 사라졌거나 가져오기를 껐다). */
    record ConversationNotFound(ConversationKey key) implements HistoryError {
        public ConversationNotFound {
            Objects.requireNonNull(key, "key");
        }
    }

    /** 별칭으로 쓸 수 없는 값이다(빈 값 · 너무 김 · 제어 문자). */
    record InvalidAlias(String raw, AliasProblem problem) implements HistoryError {
        public InvalidAlias {
            Objects.requireNonNull(raw, "raw");
            Objects.requireNonNull(problem, "problem");
        }
    }
}
