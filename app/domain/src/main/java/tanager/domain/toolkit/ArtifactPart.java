package tanager.domain.toolkit;

import java.util.Map;
import java.util.Objects;
import tanager.domain.history.ConversationId;
import tanager.domain.history.WorkspacePath;

/** 한 폴더의 산출물 조각(FR-TK-12, #330) — 도구가 만들었다고 확신할 수 있는 것만. 읽는 대로 하나씩 나온다. */
public sealed interface ArtifactPart {

    /** 대화 하나가 만들고 고친 파일. */
    record Files(ConversationFiles files) implements ArtifactPart {
        public Files {
            Objects.requireNonNull(files, "files");
        }
    }

    /** 대화 하나가 만들고 고친 파일마다 바뀐 줄 요약(#374) — 그 대화의 {@link Files} 뒤에 온다. */
    record Changes(ConversationId conversation, Map<WorkspacePath, ChangeSummary> files) implements ArtifactPart {
        public Changes {
            Objects.requireNonNull(conversation, "conversation");
            files = Map.copyOf(files);
        }
    }

    /** 대화마다의 임시 폴더. */
    record Temporary(ConversationId conversation, TemporaryKind kind, StoredItem item) implements ArtifactPart {
        public Temporary {
            Objects.requireNonNull(conversation, "conversation");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(item, "item");
        }
    }

    /** 남은 서브에이전트 작업 폴더(git worktree). */
    record Worktree(StoredItem item) implements ArtifactPart {
        public Worktree {
            Objects.requireNonNull(item, "item");
        }
    }

    /** 상한을 넘어 읽지 않은 더 오래된 대화 수(1 이상). */
    record OlderConversations(int count) implements ArtifactPart {
        public OlderConversations {
            if (count < 1) {
                throw new IllegalArgumentException("읽지 않은 대화 수는 1 이상이어야 한다: " + count);
            }
        }
    }

    /** 임시 폴더의 종류. */
    enum TemporaryKind {
        /** 도구가 쓰는 작업장. */
        SCRATCHPAD,
        /** 백그라운드 작업의 출력. */
        TASKS,
        /** 붙여넣은 이미지. */
        IMAGES
    }
}
