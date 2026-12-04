package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/**
 * 실제 배포판의 {@code /tmp} 아래 임시 폴더에서 권한을 지키며 바꾼다(#390). 임시 파일은 Windows 쪽에서 {@code \\wsl.localhost} 로 쓴다 — 자동 연결이 하는
 * 그대로다. 사용자의 {@code ~/.claude} 는 건드리지 않는다. WSL 배포판이 없으면 건너뛴다.
 */
@Tag("wsl")
@EnabledOnOs(OS.WINDOWS)
class WslModeKeepingReplaceWslTest {
    private final ProcessCommandRunner runner = new ProcessCommandRunner();
    private final String distro = WindowsHostFilesWslTest.firstDistro();
    private final String dir = "/tmp/tanager-390-" + UUID.randomUUID();

    private CommandOutcome sh(String script) {
        return runner.run(
                List.of("wsl.exe", "-d", distro, "--exec", "sh", "-c", script),
                Map.of("WSL_UTF8", "1"),
                Duration.ofSeconds(20));
    }

    private String out(String script) {
        CommandOutcome outcome = sh(script);
        assertThat(outcome).isInstanceOf(CommandOutcome.Exited.class);
        CommandOutcome.Exited exited = (CommandOutcome.Exited) outcome;
        assertThat(exited.code()).as(script).isZero();
        return new String(exited.stdout(), StandardCharsets.UTF_8).strip();
    }

    @AfterEach
    void cleanUp() {
        sh("rm -rf " + dir);
    }

    @Test
    @DisplayName("+x 스크립트를 \\\\wsl.localhost 로 쓴 임시 파일로 바꿔도 권한(750)이 그대로고 임시 파일이 남지 않는다")
    void keepsModeAndLeavesNoTemp() throws Exception {
        // given
        out("mkdir -p " + dir + " && printf 'old\\n' > " + dir + "/s.sh && chmod 750 " + dir + "/s.sh");
        ShellEnvironment env = new ShellEnvironment.Wsl(distro);
        Path host = Path.of("\\\\wsl.localhost\\" + distro + dir.replace('/', '\\'));
        Path temp = host.resolve(".s.sh.1.tanager.tmp");
        Files.writeString(temp, "new\n");

        // when
        boolean replaced = new WslModeKeepingReplace(runner)
                .replace(
                        WorkspacePath.of(env, dir + "/s.sh").value().orElseThrow(),
                        WorkspacePath.of(env, dir + "/.s.sh.1.tanager.tmp")
                                .value()
                                .orElseThrow());

        // then
        assertThat(replaced).isTrue();
        assertThat(out("stat -c %a " + dir + "/s.sh")).isEqualTo("750");
        assertThat(out("cat " + dir + "/s.sh")).isEqualTo("new");
        assertThat(out("ls -A " + dir)).isEqualTo("s.sh");
    }

    @Test
    @DisplayName("600 인 settings.json 도 600 그대로다")
    void keepsPrivateMode() throws Exception {
        // given
        out("mkdir -p " + dir + " && printf '{}' > " + dir + "/settings.json && chmod 600 " + dir + "/settings.json");
        ShellEnvironment env = new ShellEnvironment.Wsl(distro);
        Path host = Path.of("\\\\wsl.localhost\\" + distro + dir.replace('/', '\\'));
        Files.writeString(host.resolve(".settings.json.2.tanager.tmp"), "{\"a\": 1}");

        // when
        boolean replaced = new WslModeKeepingReplace(runner)
                .replace(
                        WorkspacePath.of(env, dir + "/settings.json").value().orElseThrow(),
                        WorkspacePath.of(env, dir + "/.settings.json.2.tanager.tmp")
                                .value()
                                .orElseThrow());

        // then
        assertThat(replaced).isTrue();
        assertThat(out("stat -c %a " + dir + "/settings.json")).isEqualTo("600");
        assertThat(out("cat " + dir + "/settings.json")).isEqualTo("{\"a\": 1}");
    }
}
