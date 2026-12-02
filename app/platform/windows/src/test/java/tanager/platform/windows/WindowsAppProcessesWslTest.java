package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import tanager.domain.history.ShellEnvironment;

/** 실제 배포판의 /proc 을 {@code \\wsl.localhost} 로 읽어 TANAGER_RC 를 가린다(#322). WSL 배포판이 없으면 건너뛴다. */
@Tag("wsl")
@EnabledOnOs(OS.WINDOWS)
class WindowsAppProcessesWslTest {

    @Test
    @DisplayName("TANAGER_RC 를 준 프로세스는 이 앱의 것이고 주지 않은 프로세스는 아니다")
    void readsMarkerFromRealDistro() throws IOException {
        // given
        String distro = firstDistro();

        // when / then
        assertThat(runsInPane(distro, List.of("env", "TANAGER_RC=/tmp/x"))).isTrue();
        assertThat(runsInPane(distro, List.of("env", "-u", "TANAGER_RC"))).isFalse();
    }

    // sh 가 자기 pid 와 시작 틱을 알린 뒤 입력을 기다린다 — 닫으면 끝난다
    private static boolean runsInPane(String distro, List<String> env) throws IOException {
        List<String> command = new java.util.ArrayList<>(List.of("wsl.exe", "-d", distro, "--exec"));
        command.addAll(env);
        command.addAll(List.of("sh", "-c", "cat /proc/$$/stat; read line"));
        Process shell = new ProcessBuilder(command).start();
        try (BufferedReader out =
                new BufferedReader(new InputStreamReader(shell.getInputStream(), StandardCharsets.UTF_8))) {
            String[] stat = out.readLine().split(" ");
            return WindowsAppProcesses.system()
                    .runsInPane(new ShellEnvironment.Wsl(distro), Long.parseLong(stat[0]), stat[21]);
        } finally {
            shell.getOutputStream().close();
            shell.destroy();
        }
    }

    private static String firstDistro() {
        CommandOutcome listed = new ProcessCommandRunner()
                .run(List.of("wsl.exe", "--list", "--quiet"), Map.of("WSL_UTF8", "1"), Duration.ofSeconds(10));
        Optional<String> found = listed instanceof CommandOutcome.Exited(int code, byte[] stdout) && code == 0
                ? new String(stdout, StandardCharsets.UTF_8)
                        .lines()
                        .map(line ->
                                line.replace("\u0000", "").replace("\uFEFF", "").strip())
                        .filter(line -> !line.isEmpty() && !line.startsWith("docker-desktop"))
                        .findFirst()
                : Optional.empty();
        Assumptions.assumeTrue(found.isPresent(), "WSL 배포판이 없다");
        return found.orElseThrow();
    }
}
