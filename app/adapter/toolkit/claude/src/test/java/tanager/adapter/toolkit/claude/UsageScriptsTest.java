package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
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

    private static List<Path> concat(List<Path> first, List<Path> second) {
        List<Path> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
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
        Files.writeString(script, UsageScripts.bashScript(slashed(usage), slashed(dir.resolve("context"))));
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
        Files.writeString(script, UsageScripts.powerShellScript(slashed(usage), slashed(dir.resolve("context"))));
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

    // ---- 대화별 컨텍스트(#376) ----

    /** 공식 문서의 입력에서 대화 · 컨텍스트만 바꾼 것. */
    static String withContext(String session, String window) {
        return "{\"cwd\":\"/current/working/directory\",\"session_id\":\"" + session + "\","
                + "\"transcript_path\":\"/path/to/transcript.jsonl\",\"model\":{\"display_name\":\"Opus\"},"
                + "\"context_window\":" + window + ","
                + "\"rate_limits\":{\"five_hour\":{\"used_percentage\":23.5,\"resets_at\":1738425600}}}";
    }

    static final String WINDOW_45 = "{\"total_input_tokens\":90000,\"context_window_size\":200000,"
            + "\"used_percentage\":45,\"remaining_percentage\":55,"
            + "\"current_usage\":{\"input_tokens\":8500,\"output_tokens\":1200}}";

    private void assertContext(Path file, String session, double percent) throws IOException {
        JsonNode saved = JSON.readTree(Files.readString(file));
        assertThat(saved.propertyNames()).containsExactlyInAnyOrder("session_id", "context_window");
        assertThat(saved.at("/session_id").stringValue()).isEqualTo(session);
        assertThat(saved.at("/context_window/used_percentage").doubleValue()).isEqualTo(percent);
        // 경로 · 대화 이름 같은 나머지는 남기지 않는다
        assertThat(Files.readString(file)).doesNotContain("transcript").doesNotContain("/current/working");
    }

    private String strictBash(Path usage, Path context, String flags) {
        return "#!/usr/bin/env bash\nset " + flags + "\ninput=$(cat)\n"
                + UsageScripts.bashLine(slashed(usage)) + "\n"
                + UsageScripts.bashContextLine(slashed(context)) + "\necho mine\n";
    }

    @Test
    @DisplayName("bash 스크립트: 대화마다 <폴더>/<세션 ID>.json 에 세션 ID 와 context_window 만 남긴다 — 두 대화가 섞이지 않는다(#376)")
    void bashScriptKeepsContextPerSession() throws Exception {
        // given
        Path usage = dir.resolve("usage.json");
        Path context = dir.resolve("it's context");
        Path script = dir.resolve("statusline.sh");
        Files.writeString(script, UsageScripts.bashScript(slashed(usage), slashed(context)));
        List<String> command = List.of(bash(), slashed(script));

        // when
        Run first = run(command, withContext("s-1", WINDOW_45));
        Run second = run(command, withContext("s_2", "{\"used_percentage\":80.5,\"current_usage\":null}"));
        Run noSession = run(command, NO_LIMITS);

        // then
        assertThat(List.of(first, second, noSession)).containsOnly(new Run(0, "Opus"));
        assertContext(context.resolve("s-1.json"), "s-1", 45);
        assertContext(context.resolve("s_2.json"), "s_2", 80.5);
        try (var files = Files.list(context)) {
            assertThat(files.map(p -> p.getFileName().toString())).containsExactlyInAnyOrder("s-1.json", "s_2.json");
        }
        // 사용률 줄은 그대로 돈다
        assertThat(usage).exists();
    }

    @Test
    @DisplayName("bash 컨텍스트 줄: set -Ceuo pipefail 에서 값이 없거나 쓰지 못해도 끝내지 않고, 있던 파일을 덮어쓴다(#376)")
    void bashContextLineInStrictScript() throws Exception {
        // given
        Path usage = dir.resolve("usage.json");
        Path context = dir.resolve("context");
        Path script = dir.resolve("mine.sh");
        Files.writeString(script, strictBash(usage, context, "-Ceuo pipefail"));
        List<String> command = List.of(bash(), slashed(script));

        // when · then
        assertThat(run(command, NO_LIMITS)).isEqualTo(new Run(0, "mine"));
        assertThat(context).doesNotExist();
        assertThat(run(command, withContext("s1", "{\"used_percentage\":10}"))).isEqualTo(new Run(0, "mine"));
        assertThat(run(command, withContext("s1", WINDOW_45))).isEqualTo(new Run(0, "mine"));
        assertContext(context.resolve("s1.json"), "s1", 45);
        try (var files = Files.list(context)) {
            // 임시 파일(<ID>.json.<pid>.tmp)은 옮겨져 남지 않는다
            assertThat(files.map(p -> p.getFileName().toString())).containsExactly("s1.json");
        }

        // given — 폴더를 만들 수 없는 곳
        Path nowhere = dir.resolve("missing").resolve("context");
        Files.writeString(script, strictBash(usage, nowhere, "-Ceuo pipefail"));

        // when · then — 오류 글도 내지 않는다
        assertThat(run(command, withContext("s1", WINDOW_45))).isEqualTo(new Run(0, "mine"));
        assertThat(nowhere).doesNotExist();
    }

    @Test
    @DisplayName("bash 컨텍스트 줄: 세션 ID 가 파일 이름으로 안전하지 않거나 null 이면(../ · 공백 · - 로 시작) 아무것도 쓰지 않는다(#376)")
    void bashContextLineRejectsUnsafeSession() throws Exception {
        // given
        Path context = dir.resolve("context");
        Path script = dir.resolve("mine.sh");
        Files.writeString(script, strictBash(dir.resolve("usage.json"), context, "-eu"));
        List<String> command = List.of(bash(), slashed(script));

        // when
        for (String session : List.of("../evil", "a b", "-rf", "")) {
            assertThat(run(command, withContext(session, WINDOW_45))).isEqualTo(new Run(0, "mine"));
        }
        // session_id 가 null 이면 다음 키 이름을 ID 로 쓰지 않는다
        String noSession = withContext("x", WINDOW_45).replace("\"session_id\":\"x\"", "\"session_id\":null");
        assertThat(run(command, noSession)).isEqualTo(new Run(0, "mine"));

        // then
        assertThat(context).doesNotExist();
        assertThat(dir.resolve("evil.json")).doesNotExist();
    }

    @Test
    @DisplayName("bash 컨텍스트 줄: 새 대화의 파일을 처음 만들 때 7일 넘게 안 바뀐 파일을 지운다 — 파일 수가 계속 늘지 않는다(#376)")
    void bashContextLineCleansOldFiles() throws Exception {
        // given
        Path context = Files.createDirectories(dir.resolve("context"));
        Path old = context.resolve("old.json");
        // 죽은 프로세스가 남긴 임시 파일
        Path oldTemp = context.resolve("killed.json.4242.tmp");
        Path recent = context.resolve("recent.json");
        // 이 기능이 만드는 모양이 아니거나 하위 폴더에 있는 것은 오래돼도 둔다
        Path others = Files.createDirectories(context.resolve("sub"));
        List<Path> kept =
                List.of(context.resolve("x.jsonl"), context.resolve("notes.json.bak"), others.resolve("old.json"));
        for (Path file : concat(List.of(old, oldTemp, recent), kept)) {
            Files.writeString(file, "{}");
        }
        FileTime longAgo = FileTime.from(Instant.now().minus(Duration.ofDays(10)));
        for (Path file : concat(List.of(old, oldTemp), kept)) {
            Files.setLastModifiedTime(file, longAgo);
        }
        Path script = dir.resolve("mine.sh");
        Files.writeString(script, strictBash(dir.resolve("usage.json"), context, "-eu"));

        // when
        Run run = run(List.of(bash(), slashed(script)), withContext("new", WINDOW_45));

        // then — find 의 출력도 상태줄에 섞이지 않는다
        assertThat(run).isEqualTo(new Run(0, "mine"));
        try (var files = Files.list(context)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("recent.json", "new.json", "x.jsonl", "notes.json.bak", "sub");
        }
        assertThat(kept).allMatch(Files::exists);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("bash 컨텍스트 줄: 폴더가 다른 곳을 가리키는 링크면 정리하지 않는다 — 대상 폴더의 오래된 파일이 남는다(#376)")
    void bashContextLineKeepsLinkedFolder() throws Exception {
        // given
        Path target = Files.createDirectories(dir.resolve("elsewhere"));
        Path old = Files.writeString(target.resolve("old.json"), "{}");
        Files.setLastModifiedTime(old, FileTime.from(Instant.now().minus(Duration.ofDays(10))));
        Path context = Files.createSymbolicLink(dir.resolve("context"), target);
        Path script = dir.resolve("mine.sh");
        Files.writeString(script, strictBash(dir.resolve("usage.json"), context, "-eu"));

        // when
        Run run = run(List.of(bash(), slashed(script)), withContext("new", WINDOW_45));

        // then
        assertThat(run).isEqualTo(new Run(0, "mine"));
        assertThat(old).exists();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("bash 컨텍스트 줄: 옮기기에 실패하면 임시 파일을 바로 지운다 — 돌 때마다 쌓이지 않는다(#376)")
    void bashContextLineRemovesTempOnFailure() throws Exception {
        // given — 대화 파일 자리가 쓸 수 없는 폴더라 옮기기가 실패한다
        Assumptions.assumeFalse("root".equals(System.getProperty("user.name")), "root 는 권한을 무시한다");
        Path context = Files.createDirectories(dir.resolve("context"));
        Path blocked = Files.createDirectories(context.resolve("s1.json"));
        Files.setPosixFilePermissions(blocked, PosixFilePermissions.fromString("r-xr-xr-x"));
        Path script = dir.resolve("mine.sh");
        Files.writeString(script, strictBash(dir.resolve("usage.json"), context, "-Ceuo pipefail"));

        try {
            // when
            List<Run> runs = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                runs.add(run(List.of(bash(), slashed(script)), withContext("s1", WINDOW_45)));
            }

            // then
            assertThat(runs).containsOnly(new Run(0, "mine"));
            try (var files = Files.list(context)) {
                assertThat(files.map(p -> p.getFileName().toString())).containsExactly("s1.json");
            }
        } finally {
            Files.setPosixFilePermissions(blocked, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    @DisplayName("sh(POSIX — dash 등)로 돌려도 두 줄이 깨지지 않는다 — bash 전용 문법을 쓰지 않는다(#376)")
    void linesArePosix() throws Exception {
        // given
        Optional<Path> sh = List.of(Path.of("/bin/dash"), Path.of("/bin/sh")).stream()
                .filter(Files::isExecutable)
                .findFirst();
        Assumptions.assumeTrue(sh.isPresent(), "sh 가 없다");
        Path usage = dir.resolve("usage.json");
        Path context = dir.resolve("context");
        Path script = dir.resolve("mine.sh");
        Files.writeString(script, strictBash(usage, context, "-Ceu"));

        // when
        Run run = run(List.of(sh.get().toString(), slashed(script)), withContext("s1", WINDOW_45));

        // then
        assertThat(run).isEqualTo(new Run(0, "mine"));
        assertContext(context.resolve("s1.json"), "s1", 45);
        assertThat(usage).exists();
    }

    private static List<String> powerShell(Path script) {
        return List.of("powershell.exe", "-NoProfile", "-ExecutionPolicy", "RemoteSigned", "-File", slashed(script));
    }

    private static String strictPowerShell(Path context) {
        return "Set-StrictMode -Version Latest\n$ErrorActionPreference = 'Stop'\n"
                + "$input_json = $input | Out-String | ConvertFrom-Json\n"
                + UsageScripts.powerShellContextLine(slashed(context))
                + "\nWrite-Output mine\n";
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("PowerShell 5.1 컨텍스트 줄: StrictMode · Stop 에서 대화마다 파일을 남기고 덮어쓰며, 값이 없거나 쓰지 못해도 끝내지 않는다(#376)")
    void powerShellContextLine() throws Exception {
        // given
        Path context = dir.resolve("it's context");
        Path script = dir.resolve("mine.ps1");
        Files.writeString(script, strictPowerShell(context));
        List<String> command = powerShell(script);

        // when · then
        assertThat(run(command, NO_LIMITS)).isEqualTo(new Run(0, "mine"));
        assertThat(context).doesNotExist();
        assertThat(run(command, withContext("s1", "{\"used_percentage\":10}"))).isEqualTo(new Run(0, "mine"));
        assertThat(run(command, withContext("s1", WINDOW_45))).isEqualTo(new Run(0, "mine"));
        assertThat(run(command, withContext("../evil", WINDOW_45))).isEqualTo(new Run(0, "mine"));
        assertContext(context.resolve("s1.json"), "s1", 45);
        try (var files = Files.list(context)) {
            assertThat(files.map(p -> p.getFileName().toString())).containsExactly("s1.json");
        }

        // given — 폴더를 만들 수 없는 곳(파일 아래)
        Path blocker = Files.writeString(dir.resolve("blocker"), "x");
        Files.writeString(script, strictPowerShell(blocker.resolve("context")));

        // when · then
        assertThat(run(command, withContext("s1", WINDOW_45))).isEqualTo(new Run(0, "mine"));
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("PowerShell 5.1 컨텍스트 줄: 새 대화의 파일을 처음 만들 때 7일 넘게 안 바뀐 파일을 지운다(#376)")
    void powerShellContextLineCleansOldFiles() throws Exception {
        // given
        Path context = Files.createDirectories(dir.resolve("context"));
        Path old = Files.writeString(context.resolve("old.json"), "{}");
        Path oldTemp = Files.writeString(context.resolve("killed.json.4242.tmp"), "{}");
        Path recent = Files.writeString(context.resolve("recent.json"), "{}");
        Path others = Files.createDirectories(context.resolve("sub"));
        List<Path> kept =
                List.of(context.resolve("x.jsonl"), context.resolve("notes.json.bak"), others.resolve("old.json"));
        for (Path file : kept) {
            Files.writeString(file, "{}");
        }
        FileTime longAgo = FileTime.from(Instant.now().minus(Duration.ofDays(10)));
        for (Path file : concat(List.of(old, oldTemp), kept)) {
            Files.setLastModifiedTime(file, longAgo);
        }
        Path script = dir.resolve("mine.ps1");
        Files.writeString(script, strictPowerShell(context));

        // when
        Run run = run(powerShell(script), withContext("new", WINDOW_45));

        // then
        assertThat(run).isEqualTo(new Run(0, "mine"));
        assertThat(recent).exists();
        try (var files = Files.list(context)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("recent.json", "new.json", "x.jsonl", "notes.json.bak", "sub");
        }
        assertThat(kept).allMatch(Files::exists);
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("PowerShell 5.1 컨텍스트 줄: 폴더가 junction 이면 정리하지 않는다 — 대상 폴더의 오래된 파일이 남는다(#376)")
    void powerShellContextLineKeepsJunction() throws Exception {
        // given
        Path target = Files.createDirectories(dir.resolve("elsewhere"));
        Path old = Files.writeString(target.resolve("old.json"), "{}");
        Files.setLastModifiedTime(old, FileTime.from(Instant.now().minus(Duration.ofDays(10))));
        Path context = dir.resolve("context");
        Run link = run(List.of("cmd.exe", "/c", "mklink", "/J", context.toString(), target.toString()), "");
        Assumptions.assumeTrue(link.exit() == 0, "junction 을 만들 수 없는 환경");
        Path script = dir.resolve("mine.ps1");
        Files.writeString(script, strictPowerShell(context));

        // when
        Run run = run(powerShell(script), withContext("new", WINDOW_45));

        // then
        assertThat(run).isEqualTo(new Run(0, "mine"));
        assertThat(old).exists();
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("PowerShell 5.1 컨텍스트 줄: 바꿔치기에 실패하면 임시 파일을 바로 지운다 — 돌 때마다 쌓이지 않는다(#376)")
    void powerShellContextLineRemovesTempOnFailure() throws Exception {
        // given — 대화 파일이 읽기 전용이라 바꿔치기가 실패한다
        Path context = Files.createDirectories(dir.resolve("context"));
        Path target = Files.writeString(context.resolve("s1.json"), "{}");
        Files.setAttribute(target, "dos:readonly", true);
        Path script = dir.resolve("mine.ps1");
        Files.writeString(script, strictPowerShell(context));

        try {
            // when
            List<Run> runs = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                runs.add(run(powerShell(script), withContext("s1", WINDOW_45)));
            }

            // then
            assertThat(runs).containsOnly(new Run(0, "mine"));
            try (var files = Files.list(context)) {
                assertThat(files.map(p -> p.getFileName().toString())).containsExactly("s1.json");
            }
        } finally {
            Files.setAttribute(target, "dos:readonly", false);
        }
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("PowerShell 5.1 스크립트: 대화마다 컨텍스트 파일을 남긴다(#376)")
    void powerShellScriptKeepsContextPerSession() throws Exception {
        // given
        Path usage = dir.resolve("usage.json");
        Path context = dir.resolve("context");
        Path script = dir.resolve("statusline.ps1");
        Files.writeString(script, UsageScripts.powerShellScript(slashed(usage), slashed(context)));

        // when
        Run first = run(powerShell(script), withContext("s-1", WINDOW_45));
        Run second = run(powerShell(script), withContext("s_2", "{\"used_percentage\":80.5,\"current_usage\":null}"));

        // then
        assertThat(List.of(first, second)).containsOnly(new Run(0, "Opus"));
        assertContext(context.resolve("s-1.json"), "s-1", 45);
        assertContext(context.resolve("s_2.json"), "s_2", 80.5);
        assertThat(usage).exists();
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
