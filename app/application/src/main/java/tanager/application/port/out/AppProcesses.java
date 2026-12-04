package tanager.application.port.out;

import java.util.Map;
import java.util.Optional;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.PaneId;

/** 프로세스가 이 앱의 창에서 돌고 있는지(#322) · 어느 창에서 도는지(#386). {@link PlatformModule#processes()} 가 준다. */
public interface AppProcesses {

    /**
     * {@code env} 의 {@code pid} 가 지금 살아 있고, {@code started} 에 시작한 바로 그 프로세스이고, 이 앱의 창에서 띄운 셸에서 시작됐는가. 알 수
     * 없으면 false — 추측하지 않는다. 블로킹이고 예외를 던지지 않는다.
     *
     * <p>외부 명령을 실행하지 않는다. 다만 WSL 은 배포판의 파일을 읽어 VM 을 깨울 수 있으므로 그 배포판에 실행 중 세션이 있을 때만 부른다.
     *
     * @param started 그 환경에서 쓰는 시작 시각 원문. 리눅스: 부팅 뒤 틱({@code /proc/<pid>/stat} 의 22번째 값), Windows: FILETIME
     */
    boolean runsInPane(ShellEnvironment env, long pid, String started);

    /**
     * {@code env} 의 {@code pid}(시작 시각 {@code started})가 이 앱의 어느 창에서 도는가(#386). {@link #runsInPane} 과 같은 확인을 하고, 그
     * 프로세스가 {@code shells} 중 어느 창의 셸에서 시작됐는지까지 본다. 알 수 없으면 empty — 추측하지 않는다. 블로킹이고 예외를 던지지 않는다. 외부
     * 명령을 실행하지 않는다(WSL 은 {@link #runsInPane} 과 같은 조건에서만 부른다). 기본은 모름.
     *
     * @param shells 그 환경에서 지금 셸이 실행 중인 창 → 그 셸의 pid({@code PtyLauncher} 가 띄운 프로세스, 호스트 OS 의 pid)
     */
    default Optional<PaneId> paneOf(ShellEnvironment env, long pid, String started, Map<PaneId, Long> shells) {
        return Optional.empty();
    }

    /**
     * {@code env} 의 {@code pid} 가 지금 살아 있고 {@code started} 에 시작한 바로 그 프로세스인가 — 어느 창 · 어느 앱에서 띄웠든(#386: 다른 곳에서
     * 이미 도는 대화를 또 이어 열지 않게). 알 수 없으면 false. 블로킹이고 예외를 던지지 않으며 외부 명령을 실행하지 않는다. 기본은 모름(false).
     */
    default boolean isAlive(ShellEnvironment env, long pid, String started) {
        return false;
    }
}
