package tanager.platform.windows;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ModeKeepingReplace;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/**
 * WSL 배포판 안에서 파일을 바꾸며 권한을 지킨다(#390, ADR-0025). Windows 의 Java 는 {@code \\wsl.localhost} 파일의 권한을 다룰 수 없고, 그 위로 다른
 * 파일을 옮기면 권한이 기본값(644)이 된다(2026-12-04 실측). 그래서 임시 파일은 앱이 같은 폴더에 쓰고, 권한 복사와 바꿔치기는 그 배포판 안에서
 * {@code chmod --reference} 와 {@code mv}(같은 폴더라 rename(2) — 원자적)로 한 번에 한다.
 *
 * <p>VM 을 깨우지 않는 것은 부르는 쪽 몫이다 — 사용률 자동 연결은 그 배포판의 창이 열려 있을 때만 부른다. {@code sh -c} 의 스크립트에 큰따옴표를 넣지 않고
 * 경로는 인자로 넘긴다(#107). 그래도 셸이 낱말을 나누므로 공백 · 따옴표 · {@code $} · 글롭 글자가 든 경로는 다루지 않는다.
 */
final class WslModeKeepingReplace implements ModeKeepingReplace {
    private static final Logger LOG = System.getLogger(WslModeKeepingReplace.class.getName());
    static final Duration TIMEOUT = Duration.ofSeconds(10);
    // wsl.exe 자체 메시지(배포판 없음 등)를 UTF-16LE 대신 UTF-8 로(CLAUDE.md 함정)
    private static final Map<String, String> WSL_ENV = Map.of("WSL_UTF8", "1");
    private static final String SCRIPT = "chmod --reference=$1 -- $2 && mv -f -- $2 $1";
    private static final String SAFE_PUNCTUATION = "._/+,:@%=~-";

    private final CommandRunner runner;

    WslModeKeepingReplace(CommandRunner runner) {
        this.runner = Objects.requireNonNull(runner, "runner");
    }

    @Override
    public boolean handles(WorkspacePath target) {
        return distro(target).isPresent() && safe(target.path());
    }

    @Override
    public boolean replace(WorkspacePath target, WorkspacePath temp) {
        Optional<String> distro = distro(target);
        if (distro.isEmpty()
                || !safe(target.path())
                || !temp.env().equals(target.env())
                || !safe(temp.path())
                || !temp.parent().equals(target.parent())) {
            return false;
        }
        List<String> command = List.of(
                "wsl.exe", "-d", distro.get(), "--exec", "sh", "-c", SCRIPT, "tanager", target.path(), temp.path());
        return switch (runner.run(command, WSL_ENV, TIMEOUT)) {
            case CommandOutcome.Exited(int code, byte[] _) when code == 0 -> true;
            case CommandOutcome.Exited(int code, byte[] _) -> {
                LOG.log(Level.WARNING, "WSL 안에서 파일을 바꾸지 못함(종료 코드 {0})", code);
                yield false;
            }
            case CommandOutcome.NotStarted(String reason) -> {
                LOG.log(Level.WARNING, "wsl.exe 를 실행하지 못함: {0}", reason);
                yield false;
            }
            case CommandOutcome.TimedOut(Duration after) -> {
                LOG.log(Level.WARNING, "WSL 안에서 파일 바꾸기가 {0} 안에 끝나지 않음", after);
                yield false;
            }
        };
    }

    // 명령줄에 넣는 배포판 이름 — 홈 조회와 같은 검사(#107)
    private static Optional<String> distro(WorkspacePath path) {
        if (!(path.env() instanceof ShellEnvironment.Wsl(String distro))
                || distro.chars().anyMatch(c -> c <= ' ' || c == '"' || c == 0x7f)) {
            return Optional.empty();
        }
        return Optional.of(distro);
    }

    // 셸이 낱말을 나누거나 펼치지 않을 글자만 — 글자 · 숫자(한글 포함)와 몇 가지 기호
    private static boolean safe(String path) {
        return path.startsWith("/")
                && path.codePoints().allMatch(c -> Character.isLetterOrDigit(c) || SAFE_PUNCTUATION.indexOf(c) >= 0);
    }
}
