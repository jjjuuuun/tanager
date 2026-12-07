package tanager.ui.sidebar;

import java.util.Objects;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;

/**
 * 사이드바 노드의 정체. 펼침 · 선택은 라벨이 아니라 이 값으로 기억한다 — 라벨은 압축 · 표기가 바뀌면 달라진다(#84). 폴더는 경로({@link
 * WorkspacePath}, 환경별 대소문자 규칙), 더 보기는 그 폴더 경로, 대화는 출처와 ID(#219).
 */
sealed interface NodeKey {

    /** '고정됨' 섹션 머리. */
    record PinnedSection() implements NodeKey {}

    /** '고정됨' 섹션의 항목. */
    record Pinned(WorkspacePath path) implements NodeKey {
        public Pinned {
            Objects.requireNonNull(path, "path");
        }
    }

    /** 환경 노드. */
    record Environment(ShellEnvironment env) implements NodeKey {
        public Environment {
            Objects.requireNonNull(env, "env");
        }
    }

    /** 폴더(압축 노드면 마지막 세그먼트의 경로). */
    record Folder(WorkspacePath path) implements NodeKey {
        public Folder {
            Objects.requireNonNull(path, "path");
        }
    }

    /** 이전 대화 하나. 같은 대화는 한 폴더에만 붙는다(cwd). */
    record Conversation(VisitSource source, ConversationId id) implements NodeKey {
        public Conversation {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(id, "id");
        }
    }

    /** 대화 줄들 끝의 "더 보기". */
    record MoreConversations(WorkspacePath folder) implements NodeKey {
        public MoreConversations {
            Objects.requireNonNull(folder, "folder");
        }
    }

    /** 실행 중인 대화가 돌리는 일 하나(#378) — 대화와 그 안의 일 ID. */
    record Task(VisitSource source, ConversationId conversation, String task) implements NodeKey {
        public Task {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(conversation, "conversation");
            Objects.requireNonNull(task, "task");
        }
    }

    /** 일 줄들 끝의 "그 밖에 N개"(#378). */
    record MoreTasks(VisitSource source, ConversationId conversation) implements NodeKey {
        public MoreTasks {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(conversation, "conversation");
        }
    }
}
