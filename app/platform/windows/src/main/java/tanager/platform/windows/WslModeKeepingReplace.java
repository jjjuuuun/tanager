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
 * 파일을 옮기면 권한이 기본값(644)이 된다(2026-12-04 실측). 그래서 임시 파일(새 내용 · 처음 읽은 내용)은 앱이 같은 폴더에 쓰고, 비교 · 권한 복사 ·
 * 바꿔치기는 그 배포판 안에서 한 번에 한다: {@code cmp} 로 처음 읽은 것과 같은지 보고, {@code stat -c %a} 의 권한을 {@code chmod} 로 입히고,
 * {@code mv}(같은 폴더라 rename(2) — 원자적)로 옮긴다. GNU · busybox 모두에 있는 명령만 쓴다({@code chmod --reference} 는 busybox 에 없다).
 *
 * <p>VM 을 깨우지 않는 것은 부르는 쪽 몫이다 — 사용률 자동 연결은 그 배포판의 창이 열려 있을 때만 부른다. {@code sh -c} 의 스크립트에 큰따옴표를 넣지 않고
 * 경로는 인자로 넘긴다(#107). 그래도 셸이 낱말을 나누므로 공백 · 따옴표 · {@code $} · 글롭 글자가 든 경로는 다루지 않는다.
 */
final class WslModeKeepingReplace implements ModeKeepingReplace {
    private static final Logger LOG = System.getLogger(WslModeKeepingReplace.class.getName());
    static final Duration TIMEOUT = Duration.ofSeconds(10);
    // wsl.exe 자체 메시지(배포판 없음 등)를 UTF-16LE 대신 UTF-8 로(CLAUDE.md 함정)
    private static final Map<String, String> WSL_ENV = Map.of("WSL_UTF8", "1");
    // $1 대상 · $2 새 내용 · $3 처음 읽은 내용. 3 = 달라짐(cmp 다름 · 대상 없음), 5 = 도구 없음 · 권한 복사 실패, 7 = 옮기기 실패
    static final String SCRIPT = "command -v cmp >/dev/null && command -v stat >/dev/null || exit 5;"
            + " cmp -s -- $3 $1 || exit 3;"
            + " m=$(stat -c %a -- $1) && chmod $m -- $2 || exit 5;"
            + " mv -f -- $2 $1 || exit 7";
    private static final int CHANGED = 3;
    private static final int UNSUPPORTED = 5;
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
    public Outcome replace(WorkspacePath target, WorkspacePath temp, WorkspacePath original) {
        Optional<String> distro = distro(target);
        if (distro.isEmpty() || !safe(target.path()) || !sibling(target, temp) || !sibling(target, original)) {
            return Outcome.FAILED;
        }
        List<String> command = List.of(
                "wsl.exe",
                "-d",
                distro.get(),
                "--exec",
                "sh",
                "-c",
                SCRIPT,
                "tanager",
                target.path(),
                temp.path(),
                original.path());
        return switch (runner.run(command, WSL_ENV, TIMEOUT)) {
            case CommandOutcome.Exited(int code, byte[] _) when code == 0 -> Outcome.REPLACED;
            case CommandOutcome.Exited(int code, byte[] _) when code == CHANGED -> Outcome.CHANGED;
            case CommandOutcome.Exited(int code, byte[] _)
            when code == UNSUPPORTED -> {
                LOG.log(Level.WARNING, "WSL 배포판에 cmp · stat 이 없거나 권한을 복사하지 못함: {0}", distro.get());
                yield Outcome.UNSUPPORTED;
            }
            case CommandOutcome.Exited(int code, byte[] _) -> {
                LOG.log(Level.WARNING, "WSL 안에서 파일을 바꾸지 못함(종료 코드 {0})", code);
                yield Outcome.FAILED;
            }
            case CommandOutcome.NotStarted(String reason) -> {
                LOG.log(Level.WARNING, "wsl.exe 를 실행하지 못함: {0}", reason);
                yield Outcome.FAILED;
            }
            case CommandOutcome.TimedOut(Duration after) -> {
                LOG.log(Level.WARNING, "WSL 안에서 파일 바꾸기가 {0} 안에 끝나지 않음", after);
                yield Outcome.FAILED;
            }
        };
    }

    // 같은 환경 · 같은 폴더의 다룰 수 있는 이름
    private static boolean sibling(WorkspacePath target, WorkspacePath other) {
        return other.env().equals(target.env())
                && safe(other.path())
                && other.parent().equals(target.parent());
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
