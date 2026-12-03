package tanager.application.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import tanager.application.state.AppState;
import tanager.domain.history.SessionLeaf;
import tanager.domain.history.SessionStatus;
import tanager.domain.history.ShellEnvironment;

/**
 * 백그라운드 확인 · 읽기({@link MissingPathScanner} · {@link ConversationImporter})가 같이 쓰는 판정. WSL 은 실행 중 세션이 있는
 * 배포판만 건드린다 — {@code \\wsl.localhost} 를 열면 VM 이 깨기 때문이다(FR-MON-02).
 */
final class BackgroundChecks {
    private BackgroundChecks() {}

    /** 실행 중 세션이 있는 WSL 배포판(세션 순서). */
    static Set<ShellEnvironment> awakeDistros(List<SessionLeaf> sessions) {
        Set<ShellEnvironment> awake = new LinkedHashSet<>();
        for (SessionLeaf s : sessions) {
            if (s.env() instanceof ShellEnvironment.Wsl && s.status() instanceof SessionStatus.Running) {
                awake.add(s.env());
            }
        }
        return awake;
    }

    /** 파일을 읽어도 되는 환경: 탐지된 Windows 는 늘, WSL 배포판은 실행 중 세션이 있을 때만. */
    static List<ShellEnvironment> readable(AppState current) {
        List<ShellEnvironment> envs = new ArrayList<>();
        for (ShellEnvironment env : current.environments()) {
            if (env instanceof ShellEnvironment.Windows) {
                envs.add(env);
            }
        }
        envs.addAll(awakeDistros(current.sessions().leaves()));
        return envs;
    }

    /** 사용자가 고른 폴더의 환경 {@code env} 를 읽어도 되는가: Windows 는 늘, WSL 배포판은 실행 중 세션이 있을 때만. */
    static boolean readable(AppState current, ShellEnvironment env) {
        return switch (env) {
            case ShellEnvironment.Windows _ -> true;
            case ShellEnvironment.Wsl _ ->
                awakeDistros(current.sessions().leaves()).contains(env);
        };
    }

    /** 한 적 없으면 늘, {@code staleAfter} 가 있으면 마지막으로 한 뒤 그만큼 지났을 때도. */
    static boolean due(Optional<Instant> last, Optional<Duration> staleAfter, Instant now) {
        return last.isEmpty()
                || staleAfter.map(d -> !last.get().plus(d).isAfter(now)).orElse(false);
    }
}
