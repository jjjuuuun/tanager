package tanager.domain.toolkit;

import java.util.Objects;
import tanager.domain.history.ConversationId;

/** AI 도구가 홈에 쌓아 둔 데이터 조각(FR-TK-13, #330 · #353). 경로 · 크기 · 시각만 담는다 — 내용은 담지 않는다. */
public sealed interface ToolDataPart {

    /** 크기. */
    StoredItem item();

    /** 고른 폴더 · 대화의 것. */
    record OfConversation(Kind kind, ConversationId id, StoredItem item) implements ToolDataPart {
        public OfConversation {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(item, "item");
        }
    }

    /** 공용: 도구가 안에서 쓰는 폴더 — 어느 폴더와도 이을 수 없다. */
    record Internal(String folder, StoredItem item) implements ToolDataPart {
        public Internal {
            Objects.requireNonNull(folder, "folder");
            Objects.requireNonNull(item, "item");
        }
    }

    /** 공용: 대화 기록이 없어 어느 폴더의 것인지 알 수 없는 것. {@code folder} 는 도구가 정한 폴더 이름 — 보통 대화 ID 다. */
    record Orphan(Kind kind, String folder, StoredItem item) implements ToolDataPart {
        public Orphan {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(folder, "folder");
            Objects.requireNonNull(item, "item");
        }
    }

    /** 대화마다 쌓이는 것의 종류. */
    enum Kind {
        /** 대화 기록(서브에이전트 기록 · 긴 도구 결과 포함). */
        CONVERSATION,
        /** 되감기용 파일 스냅샷. */
        REWIND,
        /** 대화마다의 세션 환경 폴더. */
        SESSION_ENV
    }
}
