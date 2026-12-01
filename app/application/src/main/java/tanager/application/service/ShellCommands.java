package tanager.application.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.OpenError;
import tanager.application.port.in.Reopened;
import tanager.application.port.out.PathTranslation;
import tanager.application.state.AppState;
import tanager.application.state.Command;
import tanager.application.state.Transition;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.LiveSession;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.workspace.PaneSpec;
import tanager.domain.workspace.TabError;
import tanager.domain.workspace.Workspace;

/** 셸을 골라 여는 상태 명령(#270, ADR-0012). 경로 바꾸기는 순수 계산이라({@link PathTranslation}) 액터 안에서 해도 막히지 않는다. */
final class ShellCommands {
    private ShellCommands() {}

    /** {@code shell} 을 그 셸의 시작 경로에서 띄울 새 탭. */
    static Command<Result<Workspace, TabError>> openTab(ShellProfile shell) {
        Objects.requireNonNull(shell, "shell");
        return WorkspaceChange.of(workspace -> Result.ok(
                workspace.newTab(Optional.of(shell.id()), Optional.empty()).workspace()));
    }

    /**
     * 창 {@code pane} 의 명세를 {@code shell} 로 바꾼다. 따를 경로는 그 창 셸의 지금 경로 — 세션이 없으면 명세의 경로 — 이고, 경로와 셸이 같은
     * 곳에서 와야 환경이 어긋나지 않는다.
     */
    static Command<Result<Reopened, OpenError>> reopen(PaneId pane, ShellProfile shell, PathTranslation paths) {
        Objects.requireNonNull(pane, "pane");
        Objects.requireNonNull(shell, "shell");
        Objects.requireNonNull(paths, "paths");
        return current -> {
            // 빈 화면(#291)의 비운 창은 화면에 없는 창이다
            Optional<PaneSpec> spec = current.vacated().filter(pane::equals).isPresent()
                    ? Optional.empty()
                    : current.workspace().spec(pane);
            if (spec.isEmpty()) {
                return new Transition<>(
                        current, List.of(), Result.<Reopened, OpenError>err(new OpenError.UnknownPane(pane)));
            }
            Optional<WorkspacePath> from = followed(current, spec.get());
            Optional<WorkspacePath> to = from.flatMap(path -> paths.translate(path, shell.env()));
            PaneSpec next = new PaneSpec(pane, Optional.of(shell.id()), to);
            // 명세가 있는 창 = 트리의 창(Workspace 불변식) — 실패하면 버그다
            Workspace changed = current.workspace()
                    .respec(next)
                    .value()
                    .orElseThrow(() -> new IllegalStateException("창 " + pane + " 의 명세를 바꿀 수 없다"));
            Optional<WorkspacePath> unreachable = to.isPresent() ? Optional.empty() : from;
            return new Transition<>(
                    current.withWorkspace(changed),
                    List.of(new AppEvent.LayoutChanged(changed)),
                    Result.ok(new Reopened(next, unreachable)));
        };
    }

    private static Optional<WorkspacePath> followed(AppState current, PaneSpec spec) {
        return Optional.ofNullable(current.sessions().byPane().get(spec.pane()))
                .map(LiveSession::session)
                .map(session -> session.knownCwd())
                .orElse(spec.dir());
    }
}
