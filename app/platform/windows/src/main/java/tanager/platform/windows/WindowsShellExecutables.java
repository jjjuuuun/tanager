package tanager.platform.windows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellExecutables;
import tanager.application.port.out.ShellTool;

/**
 * Windows 셸의 실행 파일 위치(#328). 지정한 파일을 쓸 수 있으면 그 파일, 아니면 자동으로 찾은 파일이다: wsl · powershell 은 {@code
 * %SystemRoot%\System32}, cmd 는 {@code %ComSpec%}, Git Bash 는 {@link GitBashLocator}.
 */
final class WindowsShellExecutables implements ShellExecutables {
    private static final String DEFAULT_SYSTEM_ROOT = "C:\\Windows";
    // PowerShell 5.1 실행 파일의 버전은 Windows 버전(10.0.빌드)이다 — $PSVersionTable 은 같은 빌드의 5.1.빌드
    private static final int WINDOWS_MAJOR = 10;
    private static final String POWERSHELL_VERSION = "5.1.";

    private final WindowsFiles files;
    private final Function<String, Optional<String>> env;
    private final Supplier<Optional<String>> gitBash;
    private final Function<String, Optional<PeFileVersion>> versions;

    /**
     * {@code gitBash} 는 Git for Windows 의 {@code bash.exe} 를 찾고({@link GitBashLocator#find}), {@code versions} 는 파일 버전을 읽는다({@link
     * PeFileVersion#read}).
     */
    WindowsShellExecutables(
            WindowsFiles files,
            Function<String, Optional<String>> env,
            Supplier<Optional<String>> gitBash,
            Function<String, Optional<PeFileVersion>> versions) {
        this.files = Objects.requireNonNull(files, "files");
        this.env = Objects.requireNonNull(env, "env");
        this.gitBash = Objects.requireNonNull(gitBash, "gitBash");
        this.versions = Objects.requireNonNull(versions, "versions");
    }

    @Override
    public List<ShellTool> tools() {
        return List.of(ShellTool.values());
    }

    @Override
    public List<ShellExecutable> resolve(Map<ShellTool, String> chosen) {
        List<ShellExecutable> found = new ArrayList<>();
        for (ShellTool tool : ShellTool.values()) {
            Optional<String> wanted = Optional.ofNullable(chosen.get(tool));
            Optional<String> usable =
                    wanted.filter(path -> check(tool, path).isEmpty()).map(String::strip);
            Optional<String> automatic = automatic(tool).filter(files::isFile);
            Optional<String> used = usable.or(() -> automatic);
            found.add(new ShellExecutable(
                    tool,
                    used,
                    automatic,
                    usable.isPresent() ? Optional.empty() : wanted,
                    used.flatMap(path -> version(tool, path))));
        }
        return List.copyOf(found);
    }

    @Override
    public Optional<ExecutableProblem> check(ShellTool tool, String path) {
        Optional<String> file = WindowsPaths.absolute(path);
        if (file.isEmpty() || !files.isFile(file.get())) {
            return Optional.of(ExecutableProblem.NOT_FOUND);
        }
        String name = file.get().substring(file.get().lastIndexOf('\\') + 1);
        return name.equalsIgnoreCase(tool.fileName()) ? Optional.empty() : Optional.of(ExecutableProblem.WRONG_FILE);
    }

    /**
     * {@code tool} 로 띄울 실행 파일. 지정한 파일을 쓸 수 없으면 자동으로 찾은 것 — 셸이 아예 안 뜨는 일이 없게. Git Bash 만 없을 수 있다(wsl ·
     * powershell · cmd 는 파일이 있는지 보지 않는다).
     */
    Optional<String> used(ShellTool tool, Map<ShellTool, String> chosen) {
        return Optional.ofNullable(chosen.get(tool))
                .filter(path -> check(tool, path).isEmpty())
                .map(String::strip)
                .or(() -> automatic(tool));
    }

    private Optional<String> automatic(ShellTool tool) {
        return switch (tool) {
            case WSL -> Optional.of(system32() + "\\wsl.exe");
            case POWERSHELL -> Optional.of(system32() + "\\WindowsPowerShell\\v1.0\\powershell.exe");
            case CMD -> variable("ComSpec").or(() -> Optional.of(system32() + "\\cmd.exe"));
            case GIT_BASH -> gitBash.get();
        };
    }

    private String system32() {
        return WindowsPaths.stripTrailingBackslashes(variable("SystemRoot").orElse(DEFAULT_SYSTEM_ROOT)) + "\\System32";
    }

    /** 환경변수 값이 {@code X:\} 로 시작하는 Windows 절대 경로일 때만. 비었거나 상대 경로면 없음으로 본다. */
    private Optional<String> variable(String name) {
        return env.apply(name).flatMap(WindowsPaths::absolute);
    }

    private Optional<String> version(ShellTool tool, String path) {
        return switch (tool) {
            case POWERSHELL ->
                versions.apply(path)
                        .map(v -> v.major() == WINDOWS_MAJOR ? POWERSHELL_VERSION + v.build() : threeParts(v));
            // System32\wsl.exe 는 Windows 빌드 번호를 가진 실행기다. WSL 자신의 버전은 설치 폴더의 wsl.exe 에 있다
            case WSL ->
                Optional.of(path)
                        .filter(p -> p.equalsIgnoreCase(system32() + "\\wsl.exe"))
                        .flatMap(p -> variable("ProgramFiles"))
                        .flatMap(dir -> versions.apply(WindowsPaths.stripTrailingBackslashes(dir) + "\\WSL\\wsl.exe"))
                        .or(() -> versions.apply(path))
                        .map(WindowsShellExecutables::threeParts);
            case CMD, GIT_BASH -> versions.apply(path).map(WindowsShellExecutables::threeParts);
        };
    }

    private static String threeParts(PeFileVersion version) {
        return version.major() + "." + version.minor() + "." + version.build();
    }
}
