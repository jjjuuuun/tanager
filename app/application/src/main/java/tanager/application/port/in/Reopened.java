package tanager.application.port.in;

import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.WorkspacePath;
import tanager.domain.workspace.PaneSpec;

/**
 * 다른 셸로 다시 연 창(#270). UI 는 옛 셸을 닫고 {@code spec} 대로 새 셸을 띄운다.
 *
 * @param spec 그 창의 새 명세(같은 창 ID, 고른 셸, 바꾼 경로 — 바꿀 수 없거나 모르면 비어 그 셸의 시작 경로 → 홈)
 * @param unreachable 새 셸의 환경으로 바꿀 수 없어 버린 경로(예: {@code /home/me} → PowerShell). 있으면 홈에서 열었다고 알린다
 */
public record Reopened(PaneSpec spec, Optional<WorkspacePath> unreachable) {
    public Reopened {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(unreachable, "unreachable");
    }
}
