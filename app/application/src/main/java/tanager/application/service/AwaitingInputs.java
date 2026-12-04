package tanager.application.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.AwaitingInputUseCase;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.ConversationRef;
import tanager.domain.session.LiveSession;
import tanager.domain.session.LiveSessions;
import tanager.domain.session.SessionState;
import tanager.domain.shared.PaneId;

/**
 * Claude Code 가 입력을 기다리는 창(#375). 창 출력을 읽는 {@link AwaitingInputTracker} 가 신호를 보내고, 화면이 사용자가 본 창을 {@link #seen} 으로
 * 알린다. 상태는 창의 세션({@code LiveSession.awaitingInput})에 두고 저장하지 않는다 — 바뀌면 {@link AppEvent.AwaitingInputChanged} 만 나간다
 * ({@code SessionsChanged} 를 내지 않는다 — 작업 공간 저장 · 대화 다시 읽기를 부르지 않게).
 */
public final class AwaitingInputs implements AwaitingInputUseCase {
    private final StateActor state;

    public AwaitingInputs(StateActor state) {
        this.state = Objects.requireNonNull(state, "state");
    }

    @Override
    public CompletionStage<Boolean> seen(PaneId pane) {
        Objects.requireNonNull(pane, "pane");
        return state.submit(current -> changed(current, current.sessions().awaitingInput(pane, false)));
    }

    /**
     * 창 {@code pane} 의 셸(pid {@code pid})에서 Claude 가 기다리기 시작했다. 벨({@code bell})이면 그 창에서 Claude 대화가 실행 중일 때만 받는다 — 셸
     * 자동 완성 같은 다른 프로그램의 벨은 표시하지 않는다(인수 조건 4). 재시작으로 셸이 바뀌었으면 늦게 온 옛 셸의 신호는 버린다.
     */
    static Transition<Boolean> started(AppState current, PaneId pane, long pid, boolean bell) {
        if (!sameShell(current.sessions(), pane, pid) || (bell && !claudeRunsIn(current, pane))) {
            return unchanged(current);
        }
        return changed(current, current.sessions().awaitingInput(pane, true));
    }

    /** 창 {@code pane} 의 셸(pid {@code pid})에서 Claude 가 더는 기다리지 않는다(다시 일함 · 끝남). */
    static Transition<Boolean> ended(AppState current, PaneId pane, long pid) {
        if (!sameShell(current.sessions(), pane, pid)) {
            return unchanged(current);
        }
        return changed(current, current.sessions().awaitingInput(pane, false));
    }

    private static boolean sameShell(LiveSessions sessions, PaneId pane, long pid) {
        return Optional.ofNullable(sessions.byPane().get(pane))
                .map(LiveSession::session)
                .filter(session -> session.state() instanceof SessionState.Running r && r.pid() == pid)
                .isPresent();
    }

    // 실행 중 대화 판정(#322 · #386)을 그대로 쓴다: 그 창에서 보인 대화이고 지금 실행 중이다. 복원 때 이어 열려고 심어 둔 대화는 아직 뜨지 않았다
    private static boolean claudeRunsIn(AppState current, PaneId pane) {
        Optional<ConversationRef> conversation = current.paneConversations().of(pane);
        return conversation.isPresent()
                && !current.paneConversations().waiting(pane)
                && current.running().contains(conversation.get());
    }

    private static Transition<Boolean> changed(AppState current, Optional<LiveSessions> next) {
        return next.map(sessions -> new Transition<>(
                        current.withSessions(sessions),
                        List.<AppEvent>of(new AppEvent.AwaitingInputChanged(sessions.awaitingInput())),
                        true))
                .orElseGet(() -> unchanged(current));
    }

    private static Transition<Boolean> unchanged(AppState current) {
        return new Transition<>(current, List.of(), false);
    }
}
