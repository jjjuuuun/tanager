package tanager.ui.toolkit;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ConversationScope;

/** 도구함이 무엇을 보일지 정한다(FR-TK-01 · FR-TK-08, #217). 순수 — Swing 을 모른다. */
public final class ToolkitTarget {
    private ToolkitTarget() {}

    /** 대상을 바꿀 수 있는 일. */
    public sealed interface Signal {

        /** 사이드바에서 폴더 또는 대화(그 폴더와 ID)를 골랐다. 도구함은 폴더만 본다. */
        record Selected(ConversationScope scope) implements Signal {
            public Selected {
                Objects.requireNonNull(scope, "scope");
            }

            /** 폴더를 골랐다. */
            public Selected(WorkspacePath folder) {
                this(ConversationScope.of(folder));
            }
        }

        /** 창 포커스가 바뀌었다. 그 창의 cwd 를 모르면 empty. */
        record Focused(Optional<WorkspacePath> cwd) implements Signal {
            public Focused {
                Objects.requireNonNull(cwd, "cwd");
            }
        }

        /** 창 하나의 셸이 cd 로 옮겼다({@code SessionCwdChanged}). {@code focused} 는 그 창이 포커스 창인지. */
        record Moved(boolean focused, WorkspacePath cwd) implements Signal {
            public Moved {
                Objects.requireNonNull(cwd, "cwd");
            }
        }
    }

    /** {@code signal} 뒤의 새 대상. 대상이 그대로면(같은 경로 · cwd 모름 · 다른 창의 cd) empty — 다시 묻지 않는다. */
    public static Optional<WorkspacePath> next(Optional<WorkspacePath> current, Signal signal) {
        Objects.requireNonNull(current, "current");
        Optional<WorkspacePath> wanted = switch (Objects.requireNonNull(signal, "signal")) {
            case Signal.Selected(ConversationScope scope) -> Optional.of(scope.folder());
            case Signal.Focused(Optional<WorkspacePath> cwd) -> cwd;
            case Signal.Moved(boolean focused, WorkspacePath cwd) -> focused ? Optional.of(cwd) : Optional.empty();
        };
        return wanted.filter(path -> !current.equals(Optional.of(path)));
    }
}
