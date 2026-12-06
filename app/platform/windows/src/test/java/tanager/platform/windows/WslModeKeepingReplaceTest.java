package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tanager.application.port.out.ModeKeepingReplace.Outcome;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** WSL 안에서 권한을 지키며 바꾸기(#390, ADR-0025) — 명령 모양과 결과 해석. 실제 배포판은 {@link WslModeKeepingReplaceWslTest}. */
class WslModeKeepingReplaceTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath TARGET = path(UBUNTU, "/home/me/.claude/statusline.sh");
    private static final WorkspacePath TEMP = path(UBUNTU, "/home/me/.claude/.statusline.sh.1234.tanager.tmp");
    private static final WorkspacePath ORIGINAL = path(UBUNTU, "/home/me/.claude/.statusline.sh.5678.tanager.tmp");
    private static final List<String> COMMAND = List.of(
            "wsl.exe",
            "-d",
            "Ubuntu",
            "--exec",
            "sh",
            "-c",
            "command -v cmp >/dev/null && command -v stat >/dev/null || exit 5;"
                    + " cmp -s -- $3 $1 || exit 3;"
                    + " m=$(stat -c %a -- $1) && chmod $m -- $2 || exit 5;"
                    + " mv -f -- $2 $1 || exit 7",
            "tanager",
            "/home/me/.claude/statusline.sh",
            "/home/me/.claude/.statusline.sh.1234.tanager.tmp",
            "/home/me/.claude/.statusline.sh.5678.tanager.tmp");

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
    @DisplayName("그 배포판 안에서 원본과 비교한 뒤 권한을 복사하고 rename 한다 — GNU · busybox 공통 명령, 큰따옴표 없이 경로는 인자로(#107)")
    void replacesInsideDistro() {
        // given
        ScriptedCommandRunner runner =
                new ScriptedCommandRunner().on(COMMAND, new CommandOutcome.Exited(0, new byte[0]));

        // when
        Outcome replaced = new WslModeKeepingReplace(runner).replace(TARGET, TEMP, ORIGINAL);

        // then
        assertThat(replaced).isEqualTo(Outcome.REPLACED);
        assertThat(runner.commands()).containsExactly(COMMAND);
        assertThat(runner.timeouts()).containsExactly(WslModeKeepingReplace.TIMEOUT);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            3   | CHANGED
            5   | UNSUPPORTED
            7   | FAILED
            127 | FAILED
            """)
    @DisplayName("종료 코드로 달라짐(3) · 도구 없음이나 권한 복사 실패(5) · 그 밖의 실패를 가른다")
    void exitCodes(int code, Outcome expected) {
        // given
        ScriptedCommandRunner runner =
                new ScriptedCommandRunner().on(COMMAND, new CommandOutcome.Exited(code, new byte[0]));

        // when · then
        assertThat(new WslModeKeepingReplace(runner).replace(TARGET, TEMP, ORIGINAL))
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("시작 못 함 · 시간 초과는 FAILED. 다루지 않는 경로나 다른 폴더의 임시 파일은 명령을 띄우지 않고 FAILED")
    void failures() {
        // given
        WorkspacePath elsewhere = path(UBUNTU, "/tmp/.statusline.sh.1234.tanager.tmp");
        WorkspacePath spaced = path(UBUNTU, "/home/me/.claude/my file.sh");

        // when · then
        for (CommandOutcome outcome :
                List.of(new CommandOutcome.NotStarted("없음"), new CommandOutcome.TimedOut(Duration.ofSeconds(10)))) {
            ScriptedCommandRunner runner = new ScriptedCommandRunner().on(COMMAND, outcome);
            assertThat(new WslModeKeepingReplace(runner).replace(TARGET, TEMP, ORIGINAL))
                    .as("%s", outcome)
                    .isEqualTo(Outcome.FAILED);
        }
        ScriptedCommandRunner idle = new ScriptedCommandRunner();
        WslModeKeepingReplace replace = new WslModeKeepingReplace(idle);
        assertThat(replace.replace(TARGET, elsewhere, ORIGINAL)).isEqualTo(Outcome.FAILED);
        assertThat(replace.replace(TARGET, TEMP, elsewhere)).isEqualTo(Outcome.FAILED);
        assertThat(replace.replace(TARGET, spaced, ORIGINAL)).isEqualTo(Outcome.FAILED);
        assertThat(replace.replace(path(new ShellEnvironment.Windows(), "C:\\a\\b"), TEMP, ORIGINAL))
                .isEqualTo(Outcome.FAILED);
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

    @Test
    @DisplayName("toolkit 의 Windows 시험이 부르는 명령이 이 SCRIPT 와 같다 — 모듈끼리 의존하지 않아 소스를 읽어 비교한다(#399 재리뷰)")
    void toolkitWindowsTestRunsSameScript() throws IOException {
        // given
        Path source = Path.of(
                "../../adapter/toolkit/claude/src/test/java/tanager/adapter/toolkit/claude/UsageLinkWriterWindowsTest.java");
        String text = Files.readString(source, StandardCharsets.UTF_8);
        int start = text.indexOf("SAME_COMMAND =");
        int end = text.indexOf("\";\n", start);

        // when
        StringBuilder joined = new StringBuilder();
        Matcher literal = Pattern.compile("\"([^\"\\\\]*)\"").matcher(text.substring(start, end + 1));
        while (literal.find()) {
            joined.append(literal.group(1));
        }

        // then
        assertThat(start).isNotNegative();
        assertThat(joined.toString()).isEqualTo(WslModeKeepingReplace.SCRIPT);
    }
}
