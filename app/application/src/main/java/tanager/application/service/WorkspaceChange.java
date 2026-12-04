package tanager.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import tanager.application.port.in.AppEvent;
import tanager.application.state.AppState;
import tanager.application.state.Command;
import tanager.application.state.Transition;
import tanager.domain.session.LiveSessions;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.workspace.PaneConversations;
import tanager.domain.workspace.Workspace;
import tanager.domain.workspace.WorkspaceSnapshot;

/**
 * 작업 공간 연산을 명령으로 감싼다(창 · 탭 공통, ADR-0012). 실제로 바뀌었을 때만 상태를 바꾸고 {@code LayoutChanged} 를 한 번 낸다. 실패 ·
 * 바뀐 게 없음이면 상태는 같은 인스턴스, 이벤트는 없다.
 *
 * <p>빈 화면(#291, {@link AppState#vacated()}): 새 창이 생긴 작업 공간은 비운 자리의 창을 빼고 받는다 — 화면에는 새 창만 남는다. 새 창이
 * 없으면(비운 창만 있는 연산 — 줌 · 포커스 · 크기 · 이름 등) 아무것도 바꾸지 않는다.
 */
final class WorkspaceChange {
    private WorkspaceChange() {}

    /** {@code operation} 을 현재 작업 공간에 적용하는 명령. */
    static <E> Command<Result<Workspace, E>> of(Function<Workspace, Result<Workspace, E>> operation) {
        return current -> operation
                .apply(current.workspace())
                .fold(next -> changed(current, next), error -> new Transition<>(current, List.of(), Result.err(error)));
    }

    /** {@code next} 로 바꾼 전이. 같으면 아무것도 바꾸지 않는다. 빈 화면이면 {@link #filled} 를 받는다. */
    static <E> Transition<Result<Workspace, E>> changed(AppState current, Workspace next) {
        Optional<Workspace> accepted = filled(current, next);
        if (accepted.isEmpty() || accepted.get().equals(current.workspace())) {
            return new Transition<>(current, List.of(), Result.ok(current.workspace()));
        }
        Workspace result = accepted.get();
        return new Transition<>(
                current.withVacated(Optional.empty()).withWorkspace(result),
                List.of(new AppEvent.LayoutChanged(result)),
                Result.ok(result));
    }

    /**
     * 상태에 넣을 작업 공간. 빈 화면이 아니면 {@code next} 그대로다. 빈 화면이면 {@code next} 에서 비운 창을 뺀 것이고, 비운 창밖에 없으면(새 창이
     * 없으면) 비어 있다.
     */
    static Optional<Workspace> filled(AppState current, Workspace next) {
        if (current.vacated().isEmpty()) {
            return Optional.of(next);
        }
        PaneId vacated = current.vacated().get();
        if (next.spec(vacated).isEmpty()) {
            return Optional.of(next);
        }
        return next.close(vacated).value();
    }

    /**
     * 마지막 탭(창 {@code pane} 이 포커스)이나 마지막 창 {@code pane} 을 닫았다(#291) — 앱은 켜진 채 빈 화면이 된다. 작업 공간은 {@code pane}
     * 하나로 줄이되(분할된 마지막 탭이면 나머지 창을 닫는다) 명세에 뜬 셸과 셸이 알린 마지막 경로를 덮어(저장 값과 같게) 다음 시작이 그 창으로 하게
     * 하고, 작업 공간 모든 창의 세션 · 창별 대화(#386)는 뺀다 — UI 는 {@code LastPaneClosed} 에 화면의 모든 셸을 닫는다. 이미 빈 화면이면 아무것도 바꾸지 않는다.
     */
    static <R> Transition<R> vacate(AppState current, PaneId pane, R reply) {
        if (current.vacated().isPresent()) {
            return new Transition<>(current, List.of(), reply);
        }
        Workspace kept = WorkspaceSnapshot.capture(
                        soleOf(current.workspace(), pane), current.sessions(), current.window())
                .workspace();
        LiveSessions sessions = current.sessions();
        for (PaneId each : current.workspace().specs().keySet()) {
            sessions = sessions.removed(each);
        }
        // 닫은 창의 claude 도 끝났다 — 그 대화를 다음 시작 때 이어 열지 않는다(#386)
        PaneConversations conversations = current.paneConversations();
        for (PaneId each : current.workspace().specs().keySet()) {
            conversations = conversations.drop(each);
        }
        AppState next = current.withWorkspace(kept)
                .withSessions(sessions)
                .withVacated(Optional.of(pane))
                .withPaneConversations(conversations);
        List<AppEvent> events = new ArrayList<>();
        events.add(new AppEvent.LastPaneClosed());
        if (!sessions.equals(current.sessions())) {
            events.add(new AppEvent.SessionsChanged(sessions));
        }
        if (!conversations.byPane().equals(current.paneConversations().byPane())) {
            events.add(new AppEvent.PaneConversationsChanged(conversations.byPane()));
        }
        return new Transition<>(next, List.copyOf(events), reply);
    }

    // pane 만 남긴 작업 공간. 탭이 하나일 때만 부르므로 다른 창 닫기는 늘 된다(탭의 유일한 창이 아니다)
    private static Workspace soleOf(Workspace workspace, PaneId pane) {
        Workspace sole = workspace;
        for (PaneId other : workspace.specs().keySet()) {
            if (!other.equals(pane)) {
                sole = sole.close(other).value().orElseThrow();
            }
        }
        return sole;
    }
}
