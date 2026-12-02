package tanager.ui.sidebar;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkspacePath;

/** 메뉴를 연 노드가 무엇인지(메뉴 항목을 정하는 데 필요한 값만). */
sealed interface MenuTarget {

    /** 폴더(고정 항목 포함). 방문 기록이 없으면(압축 중간) 경로 복사만 된다. */
    record Folder(WorkspacePath path, Optional<VisitedDirectory> visit) implements MenuTarget {
        public Folder {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(visit, "visit");
        }
    }

    /** 환경 노드. {@code showHidden} 은 지금 숨긴 폴더를 보이는 중인지. */
    record Environment(ShellEnvironment env, boolean showHidden) implements MenuTarget {
        public Environment {
            Objects.requireNonNull(env, "env");
        }
    }

    /** 이전 대화 하나(#219) — 이어서 하기 · 요약 복사. 폴더는 그 대화의 cwd 다. */
    record Conversation(PastConversation conversation) implements MenuTarget {
        public Conversation {
            Objects.requireNonNull(conversation, "conversation");
        }
    }
}
