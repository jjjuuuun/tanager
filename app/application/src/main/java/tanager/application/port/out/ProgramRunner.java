package tanager.application.port.out;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/**
 * 그 환경 <b>안에서</b> 프로그램 하나를 짧게 돌려 표준 출력을 읽는다(#392 — AI 도구의 {@code --version}). {@link PlatformModule#programs()} 가
 * 준다. 셸을 거치지 않는다(사용자 프로필 · rc 를 읽지 않는다). OS 마다 다른 것(실행 파일 확장자, WSL 은 {@code wsl.exe})은 구현이 맡는다.
 */
public interface ProgramRunner {

    /** 표준 출력은 앞의 이만큼(바이트)만 읽는다 — 나머지는 버린다. */
    int MAX_OUTPUT_BYTES = 16 * 1024;

    /**
     * {@code env} 안에서 {@code program} 을 {@code args} 로 돌려, 0 으로 끝나면 표준 출력(UTF-8, 앞 {@link #MAX_OUTPUT_BYTES} 바이트).
     * 못 찾음 · 띄우지 못함 · 0 이 아닌 종료 · {@code timeout} 초과 · 명령줄에서 갈라질 수 있는 인자는 empty. 블로킹이고 예외를 던지지 않는다 — EDT
     * · {@code StateActor} 에서 부르지 않는다. WSL 은 VM 을 깨우므로 부를지는 부르는 쪽이 정한다.
     */
    Optional<String> output(ShellEnvironment env, Program program, List<String> args, Duration timeout);

    /** 아무것도 돌리지 않는다 — 지원하지 않는 OS 와 테스트. */
    static ProgramRunner none() {
        return (env, program, args, timeout) -> Optional.empty();
    }

    /** 돌릴 프로그램. 이름은 경로 · 옵션 · 따옴표로 읽힐 수 없는 글자만({@code [A-Za-z0-9][A-Za-z0-9._-]{0,63}}). */
    sealed interface Program {
        Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");

        /** 실행 파일 이름(확장자 없이 — Windows 는 구현이 {@code .exe} 를 붙인다). */
        String name();

        /** 그 환경의 PATH 에서 찾는다(WSL 은 Linux 기본 PATH 만 — 배포판 PATH 뒤에 붙는 Windows PATH 는 보지 않는다). */
        record OnPath(String name) implements Program {
            public OnPath {
                requireName(name);
            }
        }

        /** 그 환경의 폴더 {@code folder} 안의 실행 파일. */
        record InFolder(WorkspacePath folder, String name) implements Program {
            public InFolder {
                Objects.requireNonNull(folder, "folder");
                requireName(name);
            }
        }

        private static void requireName(String name) {
            Objects.requireNonNull(name, "name");
            if (!NAME.matcher(name).matches()) {
                throw new IllegalArgumentException("실행 파일 이름 형식이 아니다: " + name);
            }
        }
    }
}
