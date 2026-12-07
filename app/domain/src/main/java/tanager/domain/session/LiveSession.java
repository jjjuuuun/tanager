package tanager.domain.session;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.SessionLeaf;
import tanager.domain.history.SessionStatus;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.PaneId;

/**
 * 창 하나에 떠 있는(또는 끝났지만 창이 남은) 세션. {@code lastReported} 는 이 창의 셸 통합이 마지막으로 알린 경로로, 같은 경로가
 * 프롬프트마다 와도 한 번만 기록하는 기준이다(ADR-0015). 시작 경로와는 다르다 — 시작 폴더도 첫 보고 때 기록된다.
 *
 * <p>{@code awaitingInput} 은 이 창의 Claude Code 가 사용자 입력을 기다리는지다(#375 — 일을 마침 · 권한 확인). 일시 상태라 저장하지 않는다.
 *
 * <p>불변식: number ≥ 1 · 세션은 Running 또는 Exited · lastReported 가 있으면 그 환경이 세션 환경 · 기다림은 Running 일 때만.
 */
public record LiveSession(
        PaneId pane, int number, TerminalSession session, Optional<WorkspacePath> lastReported, boolean awaitingInput) {

    public LiveSession {
        Objects.requireNonNull(pane, "pane");
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(lastReported, "lastReported");
        if (number < 1) {
            throw new IllegalArgumentException("세션 번호는 1 이상이어야 한다: " + number);
        }
        if (!(session.state() instanceof SessionState.Running || session.state() instanceof SessionState.Exited)) {
            throw new IllegalArgumentException("창의 세션은 Running 또는 Exited 여야 한다: " + session.state());
        }
        if (awaitingInput && !(session.state() instanceof SessionState.Running)) {
            throw new IllegalArgumentException("기다림은 실행 중인 세션에만 있다: " + session.state());
        }
        lastReported.ifPresent(path -> {
            if (!path.env().equals(session.profile().env())) {
                throw new IllegalArgumentException("마지막으로 알린 경로의 환경이 세션과 다르다: " + path + " ≠ "
                        + session.profile().env());
            }
        });
    }

    /** 입력을 기다리지 않는 세션. */
    public LiveSession(PaneId pane, int number, TerminalSession session, Optional<WorkspacePath> lastReported) {
        this(pane, number, session, lastReported, false);
    }

    /** 트리에 매달 값. 홈은 아직 모르는 경로라 비어 있고, 끝난 세션은 마지막 경로를 가진다. */
    public SessionLeaf leaf() {
        ShellProfile profile = session.profile();
        return new SessionLeaf(pane, number, profile.name(), profile.env(), session.knownCwd(), status());
    }

    private SessionStatus status() {
        return switch (session.state()) {
            case SessionState.Running _ -> new SessionStatus.Running();
            case SessionState.Exited e -> new SessionStatus.Exited(e.exitCode());
            case SessionState.Starting _, SessionState.Failed _ ->
                throw new IllegalStateException("불변식 위반: " + session.state());
        };
    }
}
