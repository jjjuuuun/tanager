package tanager.domain.workspace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.LiveSession;
import tanager.domain.session.LiveSessions;
import tanager.domain.shared.PaneId;

/**
 * 복원 단위(SDD §5.4, FR-RES-02 · 03): 작업 공간과 앱 창 상태, 창별로 그 창에서 돌던 대화(#386). 불변식은 {@link Workspace} 와 같고, 대화가 있는
 * 창은 작업 공간의 창이다.
 *
 * @param conversations 창 → 그 창에서 돌던 대화. 다음 시작 때 이어 연다({@link #resumes()})
 */
public record WorkspaceSnapshot(Workspace workspace, WindowState window, Map<PaneId, ConversationRef> conversations) {
    public WorkspaceSnapshot {
        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(window, "window");
        conversations = Map.copyOf(conversations);
        for (PaneId pane : conversations.keySet()) {
            if (workspace.spec(pane).isEmpty()) {
                throw new IllegalArgumentException("작업 공간에 없는 창의 대화다: " + pane);
            }
        }
    }

    /** 창별 대화가 없는 스냅샷. */
    public WorkspaceSnapshot(Workspace workspace, WindowState window) {
        this(workspace, window, Map.of());
    }

    /** 이어 열 대화 하나: 창 {@code pane} 을 {@code folder} 에서 열고 {@code conversation} 을 이어 한다. */
    public record Resume(PaneId pane, WorkspacePath folder, ConversationRef conversation) {
        public Resume {
            Objects.requireNonNull(pane, "pane");
            Objects.requireNonNull(folder, "folder");
            Objects.requireNonNull(conversation, "conversation");
        }
    }

    /**
     * 다음 시작 때 이어 열 대화들(#386). 탭 순서 · 탭 안 창 순서다. 시작 경로가 없는 창은 뺀다 — 셸이 그 폴더에서 떴는지 확인할 수 없다. 같은 대화가
     * 여러 창에 있으면 앞 창 하나만 — 같은 대화를 두 번 이어 열면 두 프로세스가 한 기록에 쓴다. 순수.
     */
    public List<Resume> resumes() {
        List<Resume> resumes = new ArrayList<>();
        Set<ConversationRef> used = new HashSet<>();
        for (Tab tab : workspace.tabs()) {
            for (PaneId pane : tab.root().panes()) {
                ConversationRef conversation = conversations.get(pane);
                Optional<WorkspacePath> folder = workspace.spec(pane).flatMap(PaneSpec::dir);
                if (conversation != null && folder.isPresent() && used.add(conversation)) {
                    resumes.add(new Resume(pane, folder.get(), conversation));
                }
            }
        }
        return List.copyOf(resumes);
    }

    /** 창별 대화 없이 {@link #capture(Workspace, LiveSessions, WindowState, Map)}. */
    public static WorkspaceSnapshot capture(Workspace workspace, LiveSessions sessions, WindowState window) {
        return capture(workspace, sessions, window, Map.of());
    }

    /**
     * 저장할 값. 세션이 있는 창마다 명세의 프로파일 · 시작 경로를 바꾼다: 실제로 뜬 프로파일, 셸이 마지막으로 알린 cwd. 알린 경로가 없으면(홈에서 떠 OSC
     * 전) 시작 경로는 원래 명세 그대로다. 작업 공간에 없는 창의 세션 · 대화는 무시한다. 순수.
     *
     * @param conversations 창 → 그 창에서 도는 대화({@link PaneConversations#byPane()})
     */
    public static WorkspaceSnapshot capture(
            Workspace workspace,
            LiveSessions sessions,
            WindowState window,
            Map<PaneId, ConversationRef> conversations) {
        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(sessions, "sessions");
        Objects.requireNonNull(conversations, "conversations");
        Map<PaneId, PaneSpec> specs = new HashMap<>(workspace.specs());
        for (LiveSession live : sessions.byPane().values()) {
            PaneSpec spec = specs.get(live.pane());
            if (spec == null) {
                continue;
            }
            specs.put(
                    live.pane(),
                    new PaneSpec(
                            live.pane(),
                            Optional.of(live.session().profile().id()),
                            live.lastReported().or(spec::dir)));
        }
        Workspace captured =
                new Workspace(workspace.tabs(), workspace.active(), specs, workspace.nextPane(), workspace.nextTab());
        Map<PaneId, ConversationRef> kept = new HashMap<>(conversations);
        kept.keySet().retainAll(specs.keySet());
        return new WorkspaceSnapshot(captured, window, kept);
    }
}
