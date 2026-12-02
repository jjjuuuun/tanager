package tanager.application.port.out;

import tanager.domain.history.ShellEnvironment;

/** 프로세스가 이 앱의 창에서 돌고 있는지(#322). {@link PlatformModule#processes()} 가 준다. */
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
}
