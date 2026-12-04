package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** WSL 안에서 권한을 지키며 바꾸기(#390, ADR-0025) — 명령 모양과 결과 해석. 실제 배포판은 {@link WslModeKeepingReplaceWslTest}. */
class WslModeKeepingReplaceTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath TARGET = path(UBUNTU, "/home/me/.claude/statusline.sh");
    private static final WorkspacePath TEMP = path(UBUNTU, "/home/me/.claude/.statusline.sh.1234.tanager.tmp");
    private static final List<String> COMMAND = List.of(
            "wsl.exe",
            "-d",
            "Ubuntu",
            "--exec",
            "sh",
            "-c",
            "chmod --reference=$1 -- $2 && mv -f -- $2 $1",
            "tanager",
            "/home/me/.claude/statusline.sh",
            "/home/me/.claude/.statusline.sh.1234.tanager.tmp");

    private static WorkspacePath path(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            wsl     | Ubuntu    | /home/me/.claude/statusline.sh       | true
            wsl     | Ubuntu    | /home/준/.claude/settings.json        | true
            wsl     | Ubuntu    | /home/me/my claude/statusline.sh     | false
            wsl     | Ubuntu    | /home/me/.claude/it's.sh             | false
            wsl     | Ubuntu    | /home/me/.claude/$x.sh               | false
            wsl     | Ubuntu    | /home/me/.claude/a*.sh               | false
            wsl     | My Distro | /home/me/.claude/statusline.sh       | false
            windows |           | C:\\Users\\me\\.claude\\settings.json | false
            """)
    @DisplayName("WSL 경로만, 셸이 그대로 받을 글자(공백 · 따옴표 · $ · 글롭 없음)일 때만 다룬다 — 명령을 띄우지 않는다")
    void handles(String kind, String distro, String raw, boolean expected) {
        // given
        ShellEnvironment env = kind.equals("wsl") ? new ShellEnvironment.Wsl(distro) : new ShellEnvironment.Windows();
        ScriptedCommandRunner runner = new ScriptedCommandRunner();

        // when · then
        assertThat(new WslModeKeepingReplace(runner).handles(path(env, raw))).isEqualTo(expected);
        assertThat(runner.commands()).isEmpty();
    }

    @Test
    @DisplayName("그 배포판 안에서 권한을 복사하고 rename 한다 — 셸 없이 넘기는 인자라 큰따옴표가 없다(#107)")
    void replacesInsideDistro() {
        // given
        ScriptedCommandRunner runner =
                new ScriptedCommandRunner().on(COMMAND, new CommandOutcome.Exited(0, new byte[0]));

        // when
        boolean replaced = new WslModeKeepingReplace(runner).replace(TARGET, TEMP);

        // then
        assertThat(replaced).isTrue();
        assertThat(runner.commands()).containsExactly(COMMAND);
        assertThat(runner.timeouts()).containsExactly(WslModeKeepingReplace.TIMEOUT);
    }

    @Test
    @DisplayName("실패 · 시작 못 함 · 시간 초과는 false. 다루지 않는 경로나 다른 폴더의 임시 파일은 명령을 띄우지 않고 false")
    void failures() {
        // given
        WorkspacePath elsewhere = path(UBUNTU, "/tmp/.statusline.sh.1234.tanager.tmp");
        WorkspacePath spaced = path(UBUNTU, "/home/me/.claude/my file.sh");

        // when · then
        for (CommandOutcome outcome : List.of(
                new CommandOutcome.Exited(1, new byte[0]),
                new CommandOutcome.NotStarted("없음"),
                new CommandOutcome.TimedOut(Duration.ofSeconds(10)))) {
            ScriptedCommandRunner runner = new ScriptedCommandRunner().on(COMMAND, outcome);
            assertThat(new WslModeKeepingReplace(runner).replace(TARGET, TEMP))
                    .as("%s", outcome)
                    .isFalse();
        }
        ScriptedCommandRunner idle = new ScriptedCommandRunner();
        WslModeKeepingReplace replace = new WslModeKeepingReplace(idle);
        assertThat(replace.replace(TARGET, elsewhere)).isFalse();
        assertThat(replace.replace(TARGET, spaced)).isFalse();
        assertThat(replace.replace(path(new ShellEnvironment.Windows(), "C:\\a\\b"), TEMP))
                .isFalse();
        assertThat(idle.commands()).isEmpty();
    }

    @Test
    @DisplayName("Windows 의 HostFiles 는 이 방법을 준다")
    void hostFilesGivesIt() {
        // given
        WindowsHostFiles files =
                new WindowsHostFiles(new WslMountRoots(), new ScriptedCommandRunner(), "C:\\Users\\me");

        // when · then
        assertThat(files.modeKeepingReplace()).isInstanceOf(WslModeKeepingReplace.class);
        assertThat(files.modeKeepingReplace().handles(TARGET)).isTrue();
    }
}
