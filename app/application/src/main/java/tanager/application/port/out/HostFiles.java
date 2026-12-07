package tanager.application.port.out;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;

/**
 * 환경의 파일을 이 앱이 읽을 경로와 그 환경의 홈(FR-TK-04 · NFR-07, #205, SDD §10.3). 도구함 · Claude 대화 읽기가 쓴다. {@link
 * PlatformModule#hostFiles()} 가 준다.
 *
 * <p>{@link PathTranslation} 은 <b>셸 cwd</b> 로 바꾸는 변환이라 리눅스 쪽 WSL 경로에 empty 를 돌려준다. 이 포트는 앱(JVM)이 {@code
 * java.nio} 로 여는 경로를 준다.
 */
public interface HostFiles {

    /**
     * 이 앱이 {@code java.nio} 로 읽을 수 있는 경로. 순수 계산이다 — 파일시스템을 보지 않고 VM 을 깨우지 않는다. 예외를 던지지 않는다.
     *
     * <p>Windows 경로는 그대로. WSL 의 드라이브 마운트 아래({@code /mnt/c/…})는 드라이브 경로({@code C:\…} — 9P 를 거치지 않아 빠르다,
     * NFR-07). 그 밖의 WSL 경로는 {@code \\wsl.localhost\<배포판>\…}. 이 앱이 열 수 없는 이름이면 empty.
     */
    Optional<Path> hostPath(WorkspacePath path);

    /**
     * 이 앱이 받은 호스트 경로(탐색기에서 복사하거나 끌어 놓은 파일, #384)를 그 경로가 속한 환경의 작업 경로로. {@link #hostPath} 의 반대 방향이다.
     * WSL 안의 파일도 OS 가 준 경로 그대로({@code \\wsl.localhost\<배포판>\…})다 — 셸 환경으로 바꾸는 일은 {@link PathTranslation} 이 한다.
     * 순수 계산이다 — 파일시스템을 보지 않는다. 예외를 던지지 않는다. 작업 경로로 읽을 수 없으면(상대 경로 · 이 OS 의 환경이 없음) empty.
     */
    Optional<WorkspacePath> workspacePath(Path host);

    /**
     * 그 환경의 사용자 홈(그 환경의 경로). 예외를 던지지 않는다.
     *
     * <p>블로킹이다 — EDT · {@code StateActor} 에서 부르지 않는다. WSL 은 처음 한 번 배포판에 물어 VM 을 깨운다. 그래서 부를지는 부르는 쪽이
     * 정한다(도구함은 WSL 폴더를 고를 때만, 대화 가져오기는 그 배포판에 세션이 있을 때만). 성공한 값은 앱이 끝날 때까지 기억하고, 실패는 기억하지
     * 않는다(다음 호출이 다시 묻는다).
     */
    default Result<WorkspacePath, HomeError> home(ShellEnvironment env) {
        return home(env, Set.of()).map(ShellHome::home);
    }

    /**
     * 그 환경의 사용자 홈과 환경 변수 {@code variables} 의 값(#251). 변수는 홈과 <b>같은 한 번의 물음</b>으로 읽는다 — WSL 을 더 깨우지 않는다.
     * 그 환경에 설정되지 않은 이름은 결과에 없다. 블로킹 · 기억 규칙은 {@link #home(ShellEnvironment)} 과 같다(기억한 답에 없는 이름을 물으면 다시
     * 묻는다). 예외를 던지지 않는다.
     *
     * @param variables 읽을 환경 변수 이름(공급자가 정한다 — 예 {@code CLAUDE_CONFIG_DIR})
     */
    Result<ShellHome, HomeError> home(ShellEnvironment env, Set<String> variables);

    /** 그 환경 안에서 권한을 지키며 파일을 바꾸는 방법(#390). 기본은 아무 파일도 다루지 않는다. */
    default ModeKeepingReplace modeKeepingReplace() {
        return ModeKeepingReplace.none();
    }
}
