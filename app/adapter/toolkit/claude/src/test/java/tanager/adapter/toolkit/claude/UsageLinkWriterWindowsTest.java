package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ModeKeepingReplace;
import tanager.application.port.out.ModeKeepingReplace.Outcome;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.UsageLink;
import tanager.application.port.out.UsageLinkState;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/**
 * 실제 대상에서의 쓰기 경로(#390 리뷰 R7) — Windows JDK 로 NTFS 임시 폴더와 {@code \\wsl.localhost\<배포판>\tmp\<임시>} 를 쓴다. 사용자의
 * {@code ~/.claude} 는 건드리지 않는다. 배포판 안에서 바꾸는 실제 구현은 {@code platform/windows} 의 {@code WslModeKeepingReplace} 이고 그 시험은
 * {@code WslModeKeepingReplaceWslTest} 다. 여기서는 같은 명령을 시험용으로 부른다(모듈끼리 의존하지 않는다).
 */
@Tag("wsl")
@Tag("windows")
@EnabledOnOs(OS.WINDOWS)
class UsageLinkWriterWindowsTest {
    // platform/windows 의 WslModeKeepingReplace.SCRIPT 와 같아야 한다 — WslModeKeepingReplaceTest 가 이 소스를 읽어 비교한다
    static final String SAME_COMMAND = "command -v cmp >/dev/null && command -v stat >/dev/null || exit 5;"
            + " cmp -s -- $3 $1 || exit 3;"
            + " m=$(stat -c %a -- $1) && chmod $m -- $2 || exit 5;"
            + " mv -f -- $2 $1 || exit 7";

    @TempDir
    Path ntfs;

    private final String distro = distro();
    private final String dir = "/tmp/tanager-390-" + UUID.randomUUID();
    private final ShellEnvironment wsl = new ShellEnvironment.Wsl(distro);

    private record Run(int exit, String out) {}

    private static Run run(List<String> command) {
        try {
            ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
            builder.environment().put("WSL_UTF8", "1");
            Process process = builder.start();
            process.getOutputStream().close();
            String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
            return new Run(process.exitValue(), out.replace("\u0000", "").strip());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String distro() {
        String fromEnv = System.getenv("TANAGER_TEST_WSL_DISTRO");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv;
        }
        Optional<String> first = run(List.of("wsl.exe", "--list", "--quiet"))
                .out()
                .lines()
                .map(line -> line.replace("\uFEFF", "").trim())
                .filter(line -> !line.isEmpty() && !line.startsWith("docker-desktop"))
                .findFirst();
        Assumptions.assumeTrue(first.isPresent(), "설치된 WSL 배포판이 없다");
        return first.get();
    }

    private String sh(String script) {
        Run result = run(List.of("wsl.exe", "-d", distro, "--exec", "sh", "-c", script));
        assertThat(result.exit()).as(script + " → " + result.out()).isZero();
        return result.out();
    }

    @AfterEach
    void cleanUp() {
        run(List.of("wsl.exe", "-d", distro, "--exec", "rm", "-rf", dir));
    }

    private Path unc(WorkspacePath path) {
        return Path.of("\\\\wsl.localhost\\" + distro + "\\" + String.join("\\", path.segments()));
    }

    private ProviderQuery wslQuery(ModeKeepingReplace replace) {
        WorkspacePath home = WorkspacePath.of(wsl, dir + "/home/me").value().orElseThrow();
        return new ProviderQuery(wsl, home, Map.of(), Map.of(), path -> Optional.of(unc(path)), replace);
    }

    /** 시험용 — platform/windows 의 WslModeKeepingReplace 와 같은 명령. */
    private final ModeKeepingReplace inside = new ModeKeepingReplace() {
        @Override
        public boolean handles(WorkspacePath target) {
            return target.env().equals(wsl);
        }

        @Override
        public Outcome replace(WorkspacePath target, WorkspacePath temp, WorkspacePath original) {
            int exit = run(List.of(
                            "wsl.exe",
                            "-d",
                            distro,
                            "--exec",
                            "sh",
                            "-c",
                            SAME_COMMAND,
                            "tanager",
                            target.path(),
                            temp.path(),
                            original.path()))
                    .exit();
            return switch (exit) {
                case 0 -> Outcome.REPLACED;
                case 3 -> Outcome.CHANGED;
                case 5 -> Outcome.UNSUPPORTED;
                default -> Outcome.FAILED;
            };
        }
    };

    // 파일 내용은 Windows 쪽에서 \\wsl.localhost 로 쓴다 — sh -c 의 스크립트에 큰따옴표를 넣으면 wsl.exe 가 인자를 다르게 가른다(#107)
    private void write(String name, String text) {
        try {
            Files.writeString(unc(path(dir + "/home/me/.claude/" + name)), text);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private WorkspacePath path(String raw) {
        return WorkspacePath.of(wsl, raw).value().orElseThrow();
    }

    private void settings(String command) {
        write("settings.json", "{\n  \"statusLine\": {\"type\": \"command\", \"command\": \"" + command + "\"}\n}\n");
    }

    private void given(String command) {
        sh("mkdir -p " + dir + "/home/me/.claude");
        write("statusline.sh", "#!/bin/bash\ninput=$(cat)\necho mine\n");
        settings(command);
        claude("chmod 750 statusline.sh && chmod 600 settings.json");
    }

    private String claude(String script) {
        return sh("cd " + dir + "/home/me/.claude && " + script);
    }

    @Test
    @DisplayName("WSL: 바로 실행하는 +x 스크립트를 배포판 안에서 바꾸면 권한(750)이 그대로고 임시 파일이 남지 않는다")
    void wslDirectScriptKeepsMode() {
        // given
        given("~/.claude/statusline.sh");

        // when
        UsageLink link = new UsageLinkWriter().connect(wslQuery(inside));

        // then
        assertThat(link).isEqualTo(new UsageLink(wsl, UsageLinkState.CONNECTED, true));
        assertThat(claude("stat -c %a statusline.sh")).isEqualTo("750");
        assertThat(claude("cat statusline.sh")).contains("tanager_limits=").endsWith("echo mine");
        assertThat(claude("ls -A")).isEqualTo("settings.json\nstatusline.sh");
        assertThat(claude("printf '{}' | ./statusline.sh")).isEqualTo("mine");
    }

    @Test
    @DisplayName("WSL: 배포판 안에서 바꿀 수 없으면 바로 실행하는 스크립트는 안내만, bash 로 부르면 바꿔치기한다")
    void wslWithoutInsideReplace() {
        // given
        given("~/.claude/statusline.sh");

        // when
        UsageLink direct = new UsageLinkWriter().connect(wslQuery(ModeKeepingReplace.none()));

        // then
        assertThat(direct).isEqualTo(UsageLink.of(wsl, UsageLinkState.EXECUTABLE_SCRIPT));
        assertThat(claude("stat -c %a statusline.sh")).isEqualTo("750");
        assertThat(claude("cat statusline.sh")).doesNotContain("tanager_limits=");

        // when
        settings("bash ~/.claude/statusline.sh");
        UsageLink viaBash = new UsageLinkWriter().connect(wslQuery(ModeKeepingReplace.none()));

        // then
        assertThat(viaBash).isEqualTo(new UsageLink(wsl, UsageLinkState.CONNECTED, true));
        assertThat(claude("printf '{}' | bash statusline.sh")).isEqualTo("mine");
        assertThat(claude("ls -A")).isEqualTo("settings.json\nstatusline.sh");
    }

    @Test
    @DisplayName("WSL: statusLine 이 없으면 만들고 settings.json(600)은 배포판 안에서 바꿔 600 그대로다")
    void wslFreshKeepsSettingsMode() {
        // given
        sh("mkdir -p " + dir + "/home/me/.claude");
        write("settings.json", "{\"theme\": \"dark\"}");
        claude("chmod 600 settings.json");

        // when
        UsageLink link = new UsageLinkWriter().connect(wslQuery(inside));

        // then
        assertThat(link).isEqualTo(new UsageLink(wsl, UsageLinkState.CONNECTED, true));
        assertThat(claude("stat -c %a settings.json")).isEqualTo("600");
        assertThat(claude("cat settings.json")).contains("dark").contains("tanager-statusline.sh");
        assertThat(claude("printf '{}' | bash tanager-statusline.sh; echo $?")).endsWith("0");
        assertThat(claude("ls -A")).isEqualTo("settings.json\ntanager-statusline.sh");
    }

    @Test
    @DisplayName("WSL: 링크인 settings.json 은 Windows 에서 재분석 지점으로 보여도 LINKED_FILE — 읽거나 쓰지 않는다")
    void wslLinkedSettings() {
        // given
        sh("mkdir -p " + dir + "/home/me/.claude " + dir + "/dotfiles && printf '{}' > " + dir
                + "/dotfiles/settings.json && ln -s " + dir + "/dotfiles/settings.json " + dir
                + "/home/me/.claude/settings.json");

        // when
        UsageLink link = new UsageLinkWriter().connect(wslQuery(inside));

        // then
        assertThat(link).isEqualTo(UsageLink.of(wsl, UsageLinkState.LINKED_FILE));
        assertThat(claude("ls -A")).isEqualTo("settings.json");
        assertThat(sh("cat " + dir + "/dotfiles/settings.json")).isEqualTo("{}");
    }

    @Test
    @DisplayName("NTFS: 새로 만들기 · 있던 settings.json · 있던 PowerShell 스크립트 바꾸기 모두 임시 파일 없이 끝난다")
    void ntfs() throws IOException {
        // given
        ShellEnvironment win = new ShellEnvironment.Windows();
        WorkspacePath home =
                WorkspacePath.of(win, ntfs.resolve("me").toString()).value().orElseThrow();
        Path claude = Files.createDirectories(ntfs.resolve("me").resolve(".claude"));
        ProviderQuery query =
                new ProviderQuery(win, home, Map.of(), Map.of(), path -> Optional.of(Path.of(path.path())));

        // when
        UsageLink created = new UsageLinkWriter().connect(query);

        // then
        assertThat(created).isEqualTo(new UsageLink(win, UsageLinkState.CONNECTED, true));
        assertThat(names(claude)).containsExactlyInAnyOrder("settings.json", "tanager-statusline.ps1");

        // given
        Path mine = claude.resolve("mine.ps1");
        Files.writeString(
                mine,
                "$input_json = $input | Out-String | ConvertFrom-Json\nWrite-Output $input_json.model.display_name\n");
        Files.writeString(
                claude.resolve("settings.json"),
                "{\"statusLine\": {\"type\": \"command\", \"command\": \"powershell -NoProfile -File "
                        + mine.toString().replace('\\', '/') + "\"}}");

        // when
        UsageLink edited = new UsageLinkWriter().connect(query);

        // then
        assertThat(edited).isEqualTo(new UsageLink(win, UsageLinkState.CONNECTED, true));
        assertThat(Files.readString(mine)).contains("tanager-usage.json");
        assertThat(names(claude)).containsExactlyInAnyOrder("settings.json", "tanager-statusline.ps1", "mine.ps1");
    }

    private static List<String> names(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(p -> p.getFileName().toString()).toList();
        }
    }
}
