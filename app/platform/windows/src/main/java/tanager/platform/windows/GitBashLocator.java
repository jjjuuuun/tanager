package tanager.platform.windows;

import java.nio.charset.Charset;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Git for Windows 의 {@code bin\bash.exe} 를 찾는다(#327). 레지스트리 {@code InstallPath}(HKLM → HKCU) → 흔한 위치 → {@code PATH} 의
 * {@code git.exe} 순서다. MSYS2 · Cygwin 단독 설치는 대상이 아니다.
 */
final class GitBashLocator {
    private static final List<String> REGISTRY_KEYS =
            List.of("HKLM\\SOFTWARE\\GitForWindows", "HKCU\\SOFTWARE\\GitForWindows");
    private static final String INSTALL_PATH = "InstallPath";
    // 경로에 공백이 있으므로 값은 줄 끝까지 읽는다
    private static final Pattern INSTALL_PATH_LINE =
            Pattern.compile("^\\s*" + INSTALL_PATH + "\\s+REG_SZ\\s+(\\S.*?)\\s*$", Pattern.MULTILINE);
    // 설치 폴더의 bin\bash.exe 는 MSYSTEM · PATH 를 정해 주는 실행기다 — usr\bin\bash.exe 를 바로 띄우면 git 이 PATH 에 없다
    private static final String BASH = "\\bin\\bash.exe";
    private static final String GIT = "\\cmd\\git.exe";
    // git.exe 는 <설치>\cmd · <설치>\bin · <설치>\mingw64\bin 에 있다
    private static final int PATH_LEVELS = 2;

    private final CommandRunner runner;
    private final WindowsFiles files;
    private final Function<String, Optional<String>> env;
    private final Duration timeout;

    /** {@code timeout} 은 {@code reg.exe} 한 번의 시간 초과. */
    GitBashLocator(CommandRunner runner, WindowsFiles files, Function<String, Optional<String>> env, Duration timeout) {
        this.runner = Objects.requireNonNull(runner, "runner");
        this.files = Objects.requireNonNull(files, "files");
        this.env = Objects.requireNonNull(env, "env");
        this.timeout = Objects.requireNonNull(timeout, "timeout");
    }

    /** 찾은 {@code bash.exe} 의 절대 경로. 블로킹({@code reg.exe} 를 많아야 두 번 실행한다), 예외를 던지지 않는다. */
    Optional<String> find() {
        return fromRegistry().or(this::fromUsualPlaces).or(this::fromPath);
    }

    private Optional<String> fromRegistry() {
        for (String key : REGISTRY_KEYS) {
            Optional<String> bash = installPath(key).flatMap(this::bashIn);
            if (bash.isPresent()) {
                return bash;
            }
        }
        return Optional.empty();
    }

    private Optional<String> installPath(String key) {
        return switch (runner.run(List.of("reg.exe", "query", key, "/v", INSTALL_PATH), timeout)) {
            case CommandOutcome.Exited(int code, byte[] stdout)
            when code == 0 -> {
                // 틀리게 읽은 글자가 있으면 그 파일이 없으므로 다음 방법으로 넘어간다
                Matcher line = INSTALL_PATH_LINE.matcher(new String(stdout, nativeCharset()));
                yield line.find() ? WindowsPaths.absolute(line.group(1)) : Optional.empty();
            }
            case CommandOutcome.Exited _, CommandOutcome.NotStarted _, CommandOutcome.TimedOut _ -> Optional.empty();
        };
    }

    private Optional<String> fromUsualPlaces() {
        return place("ProgramFiles", "\\Git").or(() -> place("LOCALAPPDATA", "\\Programs\\Git"));
    }

    private Optional<String> place(String variable, String suffix) {
        return env.apply(variable)
                .flatMap(WindowsPaths::absolute)
                .flatMap(base -> bashIn(WindowsPaths.stripTrailingBackslashes(base) + suffix));
    }

    private Optional<String> fromPath() {
        for (String entry : env.apply("PATH").orElse("").split(";")) {
            Optional<String> directory = WindowsPaths.absolute(entry.replace("\"", ""))
                    .map(WindowsPaths::stripTrailingBackslashes)
                    .filter(dir -> files.isFile(dir + "\\git.exe"));
            if (directory.isPresent()) {
                Optional<String> bash = above(directory.get());
                if (bash.isPresent()) {
                    return bash;
                }
            }
        }
        return Optional.empty();
    }

    // MSYS2 도 usr\bin 에 git.exe 와 bash.exe 를 둔다 — cmd\git.exe 가 있는 폴더만 Git for Windows 로 본다
    private Optional<String> above(String directory) {
        String root = directory;
        for (int level = 0; level < PATH_LEVELS; level++) {
            int separator = root.lastIndexOf('\\');
            if (separator < 0) {
                return Optional.empty();
            }
            root = root.substring(0, separator);
            if (files.isFile(root + GIT)) {
                return bashIn(root);
            }
        }
        return Optional.empty();
    }

    private Optional<String> bashIn(String root) {
        return Optional.of(WindowsPaths.stripTrailingBackslashes(root) + BASH).filter(files::isFile);
    }

    private static Charset nativeCharset() {
        return Charset.forName(System.getProperty("native.encoding", "UTF-8"));
    }
}
