package tanager.platform.windows;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;

/** Windows 에서 띄울 수 있는 셸(WSL 배포판 · Windows PowerShell 5.1 · cmd · Git Bash)을 탐지한다. */
final class WindowsShellCatalog {
    private static final Logger LOG = System.getLogger(WindowsShellCatalog.class.getName());
    private static final String DEFAULT_SYSTEM_ROOT = "C:\\Windows";

    private final CommandRunner runner;
    private final Function<String, Optional<String>> env;
    private final Duration wslTimeout;
    private final Supplier<Optional<String>> gitBash;

    /** Git Bash 를 찾지 않는 탐지. */
    WindowsShellCatalog(CommandRunner runner, Function<String, Optional<String>> env, Duration wslTimeout) {
        this(runner, env, wslTimeout, Optional::empty);
    }

    /** {@code gitBash} 는 Git for Windows 의 {@code bash.exe} 절대 경로를 찾는다({@link GitBashLocator#find}). */
    WindowsShellCatalog(
            CommandRunner runner,
            Function<String, Optional<String>> env,
            Duration wslTimeout,
            Supplier<Optional<String>> gitBash) {
        this.runner = Objects.requireNonNull(runner, "runner");
        this.env = Objects.requireNonNull(env, "env");
        this.wslTimeout = Objects.requireNonNull(wslTimeout, "wslTimeout");
        this.gitBash = Objects.requireNonNull(gitBash, "gitBash");
    }

    /**
     * WSL 배포판 → powershell → cmd → Git Bash 의 탐지 순서. WSL 탐지가 실패하면 WSL 항목만, Git 이 없으면 Git Bash 만 빠진다. 불변
     * 목록.
     *
     * <p>배포판은 {@code --list --quiet} 의 순서를 그대로 쓴다. 첫 항목이 기본 배포판이라는 보장은 없다.
     */
    List<ShellProfile> shells() {
        String systemRoot = windowsAbsolute("SystemRoot").orElse(DEFAULT_SYSTEM_ROOT);
        String system32 = WindowsPaths.stripTrailingBackslashes(systemRoot) + "\\System32";
        String wslExe = system32 + "\\wsl.exe";
        List<ShellProfile> profiles = new ArrayList<>();
        for (String distro : distros(wslExe)) {
            profiles.add(wsl(wslExe, distro));
        }
        profiles.add(powershell(system32));
        profiles.add(cmd(windowsAbsolute("ComSpec").orElse(system32 + "\\cmd.exe")));
        gitBash.get().map(WindowsShellCatalog::gitBash).ifPresent(profiles::add);
        return List.copyOf(profiles);
    }

    /** 환경변수 값이 {@code X:\} 로 시작하는 Windows 절대 경로일 때만. 비었거나 상대 경로면 없음으로 본다. */
    private Optional<String> windowsAbsolute(String name) {
        return env.apply(name).flatMap(WindowsPaths::absolute);
    }

    private static ShellProfile wsl(String wslExe, String distro) {
        return new ShellProfile(
                new ProfileId("wsl:" + distro),
                distro,
                ShellKind.BASH,
                new ShellEnvironment.Wsl(distro),
                new LaunchTemplate(wslExe, List.of("-d", distro)),
                IntegrationMode.OSC7);
    }

    private static ShellProfile powershell(String system32) {
        return new ShellProfile(
                new ProfileId("powershell"),
                "Windows PowerShell",
                ShellKind.WINDOWS_POWERSHELL,
                new ShellEnvironment.Windows(),
                new LaunchTemplate(system32 + "\\WindowsPowerShell\\v1.0\\powershell.exe", List.of("-NoLogo")),
                IntegrationMode.OSC9_9);
    }

    private static ShellProfile cmd(String executable) {
        return new ShellProfile(
                new ProfileId("cmd"),
                "cmd",
                ShellKind.CMD,
                new ShellEnvironment.Windows(),
                new LaunchTemplate(executable, List.of()),
                IntegrationMode.OSC9_9);
    }

    private static ShellProfile gitBash(String executable) {
        return new ShellProfile(
                new ProfileId("gitBash"),
                "Git Bash",
                ShellKind.GIT_BASH,
                new ShellEnvironment.Windows(),
                new LaunchTemplate(executable, List.of()),
                IntegrationMode.OSC9_9);
    }

    // Docker Desktop · Rancher Desktop 이 만드는 배포판은 셸 용도가 아니다. 셸 선택 화면(#70)에 섞이면 고를 수 있는
    // 셸처럼 보인다(#57). 배포판 이름은 대소문자를 구분하지 않고 비교한다.
    private static boolean isNonShellDistro(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("docker-desktop")
                || lower.equals("docker-desktop-data")
                || lower.equals("rancher-desktop")
                || lower.equals("rancher-desktop-data");
    }

    private List<String> distros(String wslExe) {
        CommandOutcome outcome = runner.run(List.of(wslExe, "--list", "--quiet"), wslTimeout);
        return switch (outcome) {
            case CommandOutcome.Exited(int code, byte[] stdout)
            when code == 0 ->
                WslListParser.parse(stdout).stream()
                        .filter(name -> !isNonShellDistro(name))
                        .toList();
            case CommandOutcome.Exited(int code, var _) -> {
                // WSL 미설치 · 배포판 없음이 흔한 경우라 경고하지 않는다.
                LOG.log(Level.DEBUG, "wsl.exe --list 종료 코드 {0} — WSL 배포판 없음으로 처리", code);
                yield List.of();
            }
            case CommandOutcome.NotStarted(String reason) -> {
                LOG.log(Level.WARNING, "wsl.exe 를 실행하지 못함: {0}", reason);
                yield List.of();
            }
            case CommandOutcome.TimedOut(Duration after) -> {
                LOG.log(Level.WARNING, "wsl.exe --list 가 {0} 안에 끝나지 않음", after);
                yield List.of();
            }
        };
    }
}
