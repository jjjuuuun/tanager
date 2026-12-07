package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ProgramRunner;
import tanager.application.port.out.ProgramRunner.Program;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** 그 환경 안에서 프로그램을 짧게 돌려 출력을 읽는다(#392). 실제 프로세스는 띄우지 않는다. */
class WindowsProgramRunnerTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final List<String> VERSION = List.of("--version");
    // WSL 의 PATH 이름은 Linux 기본 PATH 로 고정해 찾는다 — 배포판 PATH 뒤에 붙는 Windows PATH(/mnt/c/…)를 보지 않게
    private static final List<String> WSL_ON_PATH = List.of(
            "wsl.exe",
            "-d",
            "Ubuntu",
            "--exec",
            "/usr/bin/env",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "claude",
            "--version");

    private final ScriptedCommandRunner commands = new ScriptedCommandRunner();
    private final FakeWindowsFiles files = new FakeWindowsFiles();
    private String path = "";
    private final WindowsProgramRunner runner = new WindowsProgramRunner(
            commands, name -> name.equals("PATH") ? Optional.of(path) : Optional.empty(), files);

    private static WorkspacePath at(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    private static CommandOutcome printed(String stdout) {
        return new CommandOutcome.Exited(0, stdout.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("WSL 의 PATH 이름은 wsl.exe --exec env 로 Linux 기본 PATH 만 보고 돌린다(셸 · Windows PATH 를 거치지 않는다)")
    void wslOnPath_runsThroughWslExec() {
        // given
        List<String> command = WSL_ON_PATH;
        commands.on(command, printed("2.1.336 (Claude Code)\n"));

        // when
        Optional<String> output = runner.output(UBUNTU, new Program.OnPath("claude"), VERSION, TIMEOUT);

        // then
        assertThat(output).contains("2.1.336 (Claude Code)\n");
        assertThat(commands.commands()).containsExactly(command);
        assertThat(String.join(" ", commands.commands().getFirst())).doesNotContain("/mnt/");
        assertThat(commands.timeouts()).containsExactly(TIMEOUT);
        assertThat(commands.envs()).containsExactly(Map.of("WSL_UTF8", "1"));
    }

    @Test
    @DisplayName("WSL 의 폴더 안 프로그램은 그 배포판의 절대 경로로 돌린다")
    void wslInFolder_runsAbsolutePath() {
        // given
        List<String> command = List.of("wsl.exe", "-d", "Ubuntu", "--exec", "/home/me/.local/bin/claude", "--version");
        commands.on(command, printed("2.1.336 (Claude Code)\n"));

        // when
        Optional<String> output = runner.output(
                UBUNTU, new Program.InFolder(at(UBUNTU, "/home/me/.local/bin"), "claude"), VERSION, TIMEOUT);

        // then
        assertThat(output).contains("2.1.336 (Claude Code)\n");
    }

    @Test
    @DisplayName("Windows 의 폴더 안 프로그램은 .exe 를 바로 돌린다")
    void windowsInFolder_runsExe() {
        // given
        List<String> command = List.of("C:\\Users\\me\\.local\\bin\\claude.exe", "--version");
        commands.on(command, printed("2.1.314 (Claude Code)\r\n"));

        // when
        Optional<String> output = runner.output(
                WIN, new Program.InFolder(at(WIN, "C:\\Users\\me\\.local\\bin"), "claude"), VERSION, TIMEOUT);

        // then
        assertThat(output).contains("2.1.314 (Claude Code)\r\n");
        assertThat(commands.envs()).containsExactly(Map.of());
    }

    @Test
    @DisplayName("Windows 의 PATH 이름은 PATH 폴더에서 처음 찾은 .exe 를 돌린다")
    void windowsOnPath_firstExeOnPath() {
        // given
        path = "C:\\Windows\\system32;\"C:\\Tools\\\";;relative\\bin;C:\\Users\\me\\.local\\bin\\;D:\\other";
        files.file("C:\\Users\\me\\.local\\bin\\claude.exe").file("D:\\other\\claude.exe");
        List<String> command = List.of("C:\\Users\\me\\.local\\bin\\claude.exe", "--version");
        commands.on(command, printed("2.1.314 (Claude Code)\r\n"));

        // when
        Optional<String> output = runner.output(WIN, new Program.OnPath("claude"), VERSION, TIMEOUT);

        // then
        assertThat(output).contains("2.1.314 (Claude Code)\r\n");
        assertThat(commands.commands()).containsExactly(command);
    }

    @Test
    @DisplayName("Windows PATH 에 .exe 가 없으면 아무것도 띄우지 않는다(.cmd 는 보지 않는다)")
    void windowsOnPath_notFound_runsNothing() {
        // given
        path = "C:\\Users\\me\\AppData\\Roaming\\npm";
        files.file("C:\\Users\\me\\AppData\\Roaming\\npm\\claude.cmd");

        // when / then
        assertThat(runner.output(WIN, new Program.OnPath("claude"), VERSION, TIMEOUT))
                .isEmpty();
        assertThat(commands.commands()).isEmpty();
    }

    @Test
    @DisplayName("0 이 아닌 종료 · 띄우지 못함 · 시간 초과는 empty")
    void failures_empty() {
        // given
        commands.on(WSL_ON_PATH, new CommandOutcome.Exited(1, "2.1.336".getBytes(StandardCharsets.UTF_8)));
        commands.on(
                List.of("wsl.exe", "-d", "Ubuntu", "--exec", "/opt/claude", "--version"),
                new CommandOutcome.TimedOut(TIMEOUT));

        // when / then
        assertThat(runner.output(UBUNTU, new Program.OnPath("claude"), VERSION, TIMEOUT))
                .isEmpty();
        assertThat(runner.output(UBUNTU, new Program.InFolder(at(UBUNTU, "/opt"), "claude"), VERSION, TIMEOUT))
                .isEmpty();
        assertThat(runner.output(UBUNTU, new Program.OnPath("other"), VERSION, TIMEOUT))
                .isEmpty();
    }

    @Test
    @DisplayName("명령줄에서 갈라질 수 있는 배포판 이름 · 인자는 띄우지 않는다")
    void unsafe_runsNothing() {
        assertThat(runner.output(new ShellEnvironment.Wsl("Bad Name"), new Program.OnPath("claude"), VERSION, TIMEOUT))
                .isEmpty();
        assertThat(runner.output(UBUNTU, new Program.OnPath("claude"), List.of("\"x"), TIMEOUT))
                .isEmpty();
        assertThat(runner.output(UBUNTU, new Program.OnPath("claude"), List.of("a\nb"), TIMEOUT))
                .isEmpty();
        assertThat(runner.output(UBUNTU, new Program.OnPath("claude"), List.of("a b\\"), TIMEOUT))
                .isEmpty();
        assertThat(commands.commands()).isEmpty();
    }

    @Test
    @DisplayName("출력은 앞 MAX_OUTPUT_BYTES 바이트만")
    void hugeOutput_truncated() {
        // given
        List<String> command = WSL_ON_PATH;
        commands.on(command, printed("9".repeat(ProgramRunner.MAX_OUTPUT_BYTES * 2)));

        // when
        Optional<String> output = runner.output(UBUNTU, new Program.OnPath("claude"), VERSION, TIMEOUT);

        // then
        assertThat(output).hasValueSatisfying(text -> assertThat(text).hasSize(ProgramRunner.MAX_OUTPUT_BYTES));
    }

    @Test
    @DisplayName("공백이 든 WSL 경로는 한 인자로 넘긴다(--exec 는 셸이 다시 가르지 않는다)")
    void wslPathWithSpace_oneArgument() {
        // given
        List<String> command = List.of("wsl.exe", "-d", "Ubuntu", "--exec", "/home/a b/bin/claude", "--version");
        commands.on(command, printed("2.1.336 (Claude Code)\n"));

        // when / then
        assertThat(runner.output(UBUNTU, new Program.InFolder(at(UBUNTU, "/home/a b/bin"), "claude"), VERSION, TIMEOUT))
                .contains("2.1.336 (Claude Code)\n");
    }
}
