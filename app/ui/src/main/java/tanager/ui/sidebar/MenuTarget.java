package tanager.ui.sidebar;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkspacePath;

/** 메뉴를 연 노드가 무엇인지(메뉴 항목을 정하는 데 필요한 값만). */
sealed interface MenuTarget {

    /**
     * 폴더(고정 항목 포함). 방문 기록이 없으면(압축 중간) 경로 복사만 된다. {@code archived} 는 그 폴더의 보관한 대화 수, {@code showingArchived}
     * 는 지금 그것을 보이는 중인지다(#377).
     */
    record Folder(WorkspacePath path, Optional<VisitedDirectory> visit, int archived, boolean showingArchived)
            implements MenuTarget {
        public Folder {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(visit, "visit");
            if (archived < 0) {
                throw new IllegalArgumentException("보관한 대화 수는 0 이상이어야 한다: " + archived);
            }
        }

        /** 보관한 대화가 없는 폴더. */
        Folder(WorkspacePath path, Optional<VisitedDirectory> visit) {
            this(path, visit, 0, false);
        }
    }

    /** 환경 노드. {@code showHidden} 은 지금 숨긴 폴더를 보이는 중인지. */
    record Environment(ShellEnvironment env, boolean showHidden) implements MenuTarget {
        public Environment {
            Objects.requireNonNull(env, "env");
        }
    }

    /**
     * 이전 대화 하나(#219) — 이어서 하기 · 요약 복사 · 이름 바꾸기 · 보관(#377). 폴더는 그 대화의 cwd 다. {@code name} 은 Tanager 에서 바꾼 이름,
     * {@code archived} 는 보관한 대화인지다.
     */
    record Conversation(PastConversation conversation, Optional<String> name, boolean archived) implements MenuTarget {
        public Conversation {
            Objects.requireNonNull(conversation, "conversation");
            Objects.requireNonNull(name, "name");
        }

        /** 이름을 바꾸지 않고 보관하지 않은 대화. */
        Conversation(PastConversation conversation) {
            this(conversation, Optional.empty(), false);
        }
    }
}
