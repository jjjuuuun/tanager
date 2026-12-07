package tanager.platform.windows;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import tanager.application.port.out.ProgramRunner;
import tanager.domain.history.ShellEnvironment;

/**
 * Windows 의 {@link ProgramRunner}(#392). 셸을 거치지 않는다.
 *
 * <ul>
 *   <li>Windows 환경: {@code <이름>.exe} 를 바로 띄운다. PATH 이름은 앱의 {@code PATH} 폴더에서 처음 찾은 {@code .exe} — 지금 폴더는 보지 않고,
 *       {@code .cmd} · {@code .bat} 은 {@code cmd.exe} 의 명령줄 해석을 거쳐야 해서 보지 않는다.
 *   <li>WSL 환경: {@code wsl.exe -d <배포판> --exec <경로> <인자…>} + {@code WSL_UTF8=1}. {@code --exec} 는 사용자 로그인 셸을 거치지 않고
 *       argv 를 그대로 넘긴다(platform.md). 이름은 {@code /usr/bin/env} 로 Linux 기본 PATH({@link #WSL_LINUX_PATH})만 보고 찾는다 — Windows
 *       PATH 는 보지 않는다.
 * </ul>
 *
 * <p>명령줄로 옮길 때 갈라질 수 있는 인자(따옴표 · 제어 문자 · 공백 원소의 끝 {@code \}, 공백 · 따옴표가 든 배포판 이름)는 띄우지 않는다(#107 과 같은
 * 이유). 출력 내용은 로그에 남기지 않는다.
 */
final class WindowsProgramRunner implements ProgramRunner {
    private static final Logger LOG = System.getLogger(WindowsProgramRunner.class.getName());
    private static final Map<String, String> WSL_ENV = Map.of("WSL_UTF8", "1");
    private static final String EXE = ".exe";
    // WSL 의 PATH 이름은 이 Linux 기본 PATH 에서만 찾는다. 배포판의 PATH 뒤에는 Windows PATH(appendWindowsPath 기본 켬, /mnt/c/…)가 붙어
    // Windows 쪽 npm 셈(확장자 없는 claude)을 잡거나 drvfs 를 훑느라 시간 초과가 날 수 있다(#392 리뷰, 실측)
    static final String WSL_LINUX_PATH = "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin";
    private static final String ENV = "/usr/bin/env";

    private final CommandRunner runner;
    private final Function<String, Optional<String>> env;
    private final WindowsFiles files;

    /**
     * @param runner 표준 출력 상한을 지키는 실행기(보통 {@code new ProcessCommandRunner(MAX_OUTPUT_BYTES)})
     * @param env 이 프로세스의 환경 변수({@code PATH})
     */
    WindowsProgramRunner(CommandRunner runner, Function<String, Optional<String>> env, WindowsFiles files) {
        this.runner = Objects.requireNonNull(runner, "runner");
        this.env = Objects.requireNonNull(env, "env");
        this.files = Objects.requireNonNull(files, "files");
    }

    @Override
    public Optional<String> output(ShellEnvironment where, Program program, List<String> args, Duration timeout) {
        Objects.requireNonNull(where, "where");
        Objects.requireNonNull(program, "program");
        Objects.requireNonNull(timeout, "timeout");
        List<String> arguments = List.copyOf(args);
        if (!arguments.stream().allMatch(WindowsProgramRunner::safe)) {
            return Optional.empty();
        }
        return switch (where) {
            case ShellEnvironment.Windows _ ->
                windowsTarget(program).flatMap(target -> run(with(target, arguments), Map.of(), timeout));
            case ShellEnvironment.Wsl(String distro) -> wsl(distro, program, arguments, timeout);
        };
    }

    private Optional<String> wsl(String distro, Program program, List<String> args, Duration timeout) {
        if (distro.isEmpty() || distro.chars().anyMatch(c -> c <= ' ' || c == '"' || c == 0x7f)) {
            return Optional.empty();
        }
        List<String> command = new ArrayList<>(List.of("wsl.exe", "-d", distro, "--exec"));
        switch (program) {
            case Program.OnPath(String name) -> command.addAll(List.of(ENV, WSL_LINUX_PATH, name));
            case Program.InFolder(var folder, String name) -> {
                String target = folder.path() + "/" + name;
                if (!safe(target)) {
                    return Optional.empty();
                }
                command.add(target);
            }
        }
        command.addAll(args);
        return run(command, WSL_ENV, timeout);
    }

    private Optional<String> windowsTarget(Program program) {
        return switch (program) {
            case Program.InFolder(var folder, String name) -> {
                String target = WindowsPaths.stripTrailingBackslashes(folder.path()) + "\\" + name + EXE;
                yield safe(target) ? Optional.of(target) : Optional.empty();
            }
            case Program.OnPath(String name) -> onPath(name + EXE);
        };
    }

    // 지금 폴더 · 상대 경로 항목은 보지 않는다 — 앱의 작업 폴더에 놓인 같은 이름의 파일을 돌리지 않게
    private Optional<String> onPath(String file) {
        for (String entry : env.apply("PATH").orElse("").split(";")) {
            Optional<String> found = WindowsPaths.absolute(entry.replace("\"", ""))
                    .map(WindowsPaths::stripTrailingBackslashes)
                    .map(dir -> dir + "\\" + file)
                    .filter(files::isFile)
                    .filter(WindowsProgramRunner::safe);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private static List<String> with(String target, List<String> args) {
        List<String> command = new ArrayList<>();
        command.add(target);
        command.addAll(args);
        return command;
    }

    private Optional<String> run(List<String> command, Map<String, String> extraEnv, Duration timeout) {
        return switch (runner.run(command, extraEnv, timeout)) {
            case CommandOutcome.Exited(int code, byte[] stdout) when code == 0 -> Optional.of(text(stdout));
            case CommandOutcome.Exited(int code, byte[] _) -> {
                LOG.log(Level.DEBUG, "프로그램 종료 코드 {0}: {1}", code, command.getFirst());
                yield Optional.empty();
            }
            case CommandOutcome.NotStarted(String reason) -> {
                LOG.log(Level.DEBUG, "프로그램을 띄우지 못함: {0}", reason);
                yield Optional.empty();
            }
            case CommandOutcome.TimedOut(Duration after) -> {
                LOG.log(Level.INFO, "프로그램이 {0} 안에 끝나지 않음: {1}", after, command.getFirst());
                yield Optional.empty();
            }
        };
    }

    private static String text(byte[] stdout) {
        byte[] kept = stdout.length > MAX_OUTPUT_BYTES ? Arrays.copyOf(stdout, MAX_OUTPUT_BYTES) : stdout;
        return new String(kept, StandardCharsets.UTF_8);
    }

    // 명령줄로 옮길 때 갈라질 수 있는 원소: 따옴표 · 제어 문자, 공백이 있어 감쌀 원소의 끝 \ (WindowsLaunchCommands.requireSafeArgv 와 같은 이유)
    private static boolean safe(String arg) {
        if (arg.chars().anyMatch(c -> c == '"' || c < ' ' || c == 0x7f)) {
            return false;
        }
        boolean wrapped = arg.indexOf(' ') >= 0;
        return !(wrapped && arg.endsWith("\\"));
    }
}
