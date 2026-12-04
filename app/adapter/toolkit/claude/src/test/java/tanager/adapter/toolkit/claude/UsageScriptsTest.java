package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 연결 안내의 조각을 실제 bash · PowerShell 5.1 로 돌린다(#326) — 공식 문서의 입력을 표준 입력으로 준다. */
class UsageScriptsTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String NO_LIMITS = "{\"model\":{\"display_name\":\"Opus\"},\"cwd\":\"/x\"}";

    @TempDir
    Path dir;

    private record Run(int exit, String output) {}

    private static Run run(List<String> command, String input) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        try (var stdin = process.getOutputStream()) {
            stdin.write(input.getBytes(StandardCharsets.UTF_8));
        }
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        return new Run(process.exitValue(), output.strip());
    }

    // Windows 의 PATH 에 있는 bash 는 WSL 것일 수 있다 — Git Bash 를 바로 부른다. 없으면 건너뛴다
    private static String bash() {
        List<Path> candidates = List.of(Path.of("/bin/bash"), Path.of("C:\\Program Files\\Git\\bin\\bash.exe"));
        Optional<Path> found = candidates.stream().filter(Files::isExecutable).findFirst();
        Assumptions.assumeTrue(found.isPresent(), "bash 가 없다");
        return found.get().toString();
    }

    private static String slashed(Path path) {
        return path.toString().replace('\\', '/');
    }

    private void assertSaved(Path file) throws IOException {
        JsonNode saved = JSON.readTree(Files.readString(file));
        assertThat(saved.propertyNames()).containsExactly("rate_limits");
        assertThat(saved.at("/rate_limits/five_hour/used_percentage").doubleValue())
                .isEqualTo(23.5);
        assertThat(saved.at("/rate_limits/seven_day/resets_at").longValue()).isEqualTo(1738857600L);
        assertThat(UsageJson.read(Files.newInputStream(file)).value().orElseThrow())
                .hasSize(2);
    }

    @Test
    @DisplayName("bash 스크립트: 사용률만 파일로 남기고 모델 이름을 보인다. 사용률이 없는 입력은 앞 값을 지우지 않는다")
    void bashScript() throws Exception {
        // given
        Path usage = dir.resolve("it's usage.json");
        Path script = dir.resolve("statusline.sh");
        Files.writeString(script, UsageScripts.bashScript(slashed(usage)));
        List<String> command = List.of(bash(), slashed(script));

        // when
        Run first = run(command, ClaudeUsageSourceTest.DOCUMENTED);
        Run second = run(command, NO_LIMITS);

        // then
        assertThat(first).isEqualTo(new Run(0, "Opus"));
        assertThat(second).isEqualTo(new Run(0, "Opus"));
        assertSaved(usage);
    }

    @Test
    @DisplayName("bash 한 줄: set -euo pipefail 인 기존 스크립트에 더해도 사용률이 없을 때 스크립트를 끝내지 않는다")
    void bashLineInStrictScript() throws Exception {
        // given
        Path usage = dir.resolve("usage.json");
        Path script = dir.resolve("mine.sh");
        Files.writeString(
                script,
                "#!/usr/bin/env bash\nset -euo pipefail\ninput=$(cat)\n"
                        + UsageScripts.bashLine(slashed(usage))
                        + "\necho mine\n");
        List<String> command = List.of(bash(), slashed(script));

        // when · then
        assertThat(run(command, NO_LIMITS)).isEqualTo(new Run(0, "mine"));
        assertThat(usage).doesNotExist();
        assertThat(run(command, ClaudeUsageSourceTest.DOCUMENTED)).isEqualTo(new Run(0, "mine"));
        assertSaved(usage);
    }

    @Test
    @DisplayName("bash 한 줄: 쓰지 못해도(없는 폴더) set -euo pipefail 스크립트를 끝내지 않고 오류 글도 내지 않는다(#390)")
    void bashLineWriteFailureIsQuiet() throws Exception {
        // given
        Path usage = dir.resolve("missing").resolve("usage.json");
        Path script = dir.resolve("mine.sh");
        Files.writeString(
                script,
                "#!/usr/bin/env bash\nset -euo pipefail\ninput=$(cat)\n"
                        + UsageScripts.bashLine(slashed(usage))
                        + "\necho mine\n");

        // when
        Run run = run(List.of(bash(), slashed(script)), ClaudeUsageSourceTest.DOCUMENTED);

        // then
        assertThat(run).isEqualTo(new Run(0, "mine"));
        assertThat(usage).doesNotExist();
    }

    @Test
    @DisplayName("bash 한 줄: set -C(noclobber)인 스크립트에서도 있던 사용률 파일을 덮어쓴다(#390)")
    void bashLineOverwritesUnderNoclobber() throws Exception {
        // given
        Path usage = dir.resolve("usage.json");
        Files.writeString(usage, "{}");
        Path script = dir.resolve("mine.sh");
        Files.writeString(
                script,
                "#!/usr/bin/env bash\nset -Ceuo pipefail\ninput=$(cat)\n"
                        + UsageScripts.bashLine(slashed(usage))
                        + "\necho mine\n");

        // when
        Run run = run(List.of(bash(), slashed(script)), ClaudeUsageSourceTest.DOCUMENTED);

        // then
        assertThat(run).isEqualTo(new Run(0, "mine"));
        assertSaved(usage);
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("PowerShell 한 줄: StrictMode · ErrorActionPreference Stop 인 스크립트에서 사용률이 없거나 쓰지 못해도 스크립트를 끝내지 않는다(#390)")
    void powerShellLineInStrictScript() throws Exception {
        // given
        Path usage = dir.resolve("missing").resolve("usage.json");
        Path script = dir.resolve("mine.ps1");
        Files.writeString(
                script,
                "Set-StrictMode -Version Latest\n$ErrorActionPreference = 'Stop'\n"
                        + "$input_json = $input | Out-String | ConvertFrom-Json\n"
                        + UsageScripts.powerShellLine(slashed(usage))
                        + "\nWrite-Output mine\n");
        List<String> command =
                List.of("powershell.exe", "-NoProfile", "-ExecutionPolicy", "RemoteSigned", "-File", slashed(script));

        // when · then
        assertThat(run(command, NO_LIMITS)).isEqualTo(new Run(0, "mine"));
        assertThat(run(command, ClaudeUsageSourceTest.DOCUMENTED)).isEqualTo(new Run(0, "mine"));
        assertThat(usage).doesNotExist();
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("PowerShell 5.1 스크립트: 사용률만 파일로 남기고 모델 이름을 보인다. 사용률이 없는 입력은 앞 값을 지우지 않는다")
    void powerShellScript() throws Exception {
        // given
        Path usage = dir.resolve("it's usage.json");
        Path script = dir.resolve("statusline.ps1");
        Files.writeString(script, UsageScripts.powerShellScript(slashed(usage)));
        // 자동 연결이 쓰는 실행 정책 — 이 컴퓨터에서 만든 파일이라 RemoteSigned 로 돈다(#390)
        List<String> command =
                new ArrayList<>(List.of("powershell.exe", "-NoProfile", "-ExecutionPolicy", "RemoteSigned"));
        command.addAll(List.of("-File", slashed(script)));

        // when
        Run first = run(command, ClaudeUsageSourceTest.DOCUMENTED);
        Run second = run(command, NO_LIMITS);

        // then
        assertThat(first).isEqualTo(new Run(0, "Opus"));
        assertThat(second).isEqualTo(new Run(0, "Opus"));
        assertSaved(usage);
    }

    @Test
    @DisplayName("설정 조각은 statusLine 만 든 JSON 이다 — 경로의 따옴표 · 공백을 지킨다")
    void settingsAreJson() throws Exception {
        // when
        JsonNode bash = JSON.readTree(UsageScripts.settings(UsageScripts.bashCommand("/home/o'me/a b.sh")));
        JsonNode powerShell = JSON.readTree(UsageScripts.settings(UsageScripts.powerShellCommand("C:/A B/s.ps1")));

        // then
        assertThat(bash.propertyNames()).containsExactly("statusLine");
        assertThat(bash.at("/statusLine/type").stringValue()).isEqualTo("command");
        assertThat(bash.at("/statusLine/command").stringValue()).isEqualTo("bash '/home/o'\\''me/a b.sh'");
        assertThat(powerShell.at("/statusLine/command").stringValue())
                .isEqualTo("powershell -NoProfile -ExecutionPolicy RemoteSigned -File 'C:/A B/s.ps1'");
        assertThat(UsageScripts.powerShellCommandFor("C:/A B/s.ps1"))
                .contains("powershell -NoProfile -ExecutionPolicy RemoteSigned -File 'C:/A B/s.ps1'");
        assertThat(UsageScripts.powerShellCommandFor("C:/o'me/s.ps1")).isEmpty();
    }
}
