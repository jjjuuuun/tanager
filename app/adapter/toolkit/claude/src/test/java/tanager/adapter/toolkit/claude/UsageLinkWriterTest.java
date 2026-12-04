package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.UsageLink;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/**
 * 사용률 자동 연결의 파일 쓰기(#390, ADR-0025) — 임시 폴더만 쓴다. 이슈의 인수 조건(statusLine 없음 · settings.json 없음 · 기존 스크립트 · 이미
 * 연결됨 · 깨진 JSON)과 안전장치(링크 · 경쟁 · 실행 권한 · 사용자 폴더 없음)를 본다.
 */
class UsageLinkWriterTest {
    private static final ShellEnvironment UBUNTU = ClaudeUsageSourceTest.UBUNTU;
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final Instant BEFORE = Instant.parse("2026-12-01T00:00:00Z");
    private static final String OUR_SCRIPT = "/home/me/.claude/tanager-statusline.sh";
    private static final String USAGE = "/home/me/.claude/tanager-usage.json";

    @TempDir
    Path root;

    private Path claude;
    private Path settings;

    @BeforeEach
    void home() throws IOException {
        claude = Files.createDirectories(root.resolve("home/me/.claude"));
        settings = claude.resolve("settings.json");
    }

    private ProviderQuery query() {
        return ClaudeUsageSourceTest.query(root, Map.of(), Map.of());
    }

    private ProviderQuery windowsQuery() {
        return new ProviderQuery(
                WIN,
                WorkspacePath.of(WIN, "C:\\Users\\me").value().orElseThrow(),
                Map.of(),
                Map.of(),
                path -> Optional.of(root.resolve(String.join("/", path.segments()))));
    }

    private static void write(Path file, String text) throws IOException {
        Files.writeString(file, text, StandardCharsets.UTF_8);
        Files.setLastModifiedTime(file, FileTime.from(BEFORE));
    }

    /** 폴더 아래 모든 파일의 내용과 시각 — 아무것도 바뀌지 않았는지 본다. */
    private Map<String, String> snapshot() throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(
                        root.relativize(file).toString(),
                        Files.readString(file) + "@" + Files.getLastModifiedTime(file));
            }
        }
        return files;
    }

    private final ClaudeUsageSource source = new ClaudeUsageSource();

    @Test
    @DisplayName("statusLine 이 없으면: 스크립트를 만들고 statusLine 을 더한다. 다른 키 · 순서 · 들여쓰기는 그대로다")
    void addsStatusLine() throws IOException {
        // given
        String before = "{\n  \"model\": \"opus\",\n  \"env\": {\n    \"TOKEN\": \"secret\"\n  }\n}\n";
        write(settings, before);

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link).isEqualTo(new UsageLink(UBUNTU, UsageLinkState.CONNECTED, true));
        assertThat(claude.resolve("tanager-statusline.sh"))
                .hasContent(UsageScripts.bashScript(USAGE).strip());
        assertThat(Files.readString(settings))
                .isEqualTo(UsageLinks.withStatusLine(before, UsageScripts.bashCommand(OUR_SCRIPT))
                        .orElseThrow());
        assertThat(Files.readString(settings)).startsWith("{\n  \"model\": \"opus\",\n  \"env\": {\n");
        assertThat(source.link(query())).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.CONNECTED));
        // 임시 파일이 남지 않는다
        try (Stream<Path> files = Files.list(claude)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("settings.json", "tanager-statusline.sh");
        }
    }

    @Test
    @DisplayName("settings.json 이 없으면: statusLine 만 든 settings.json 을 새로 만든다")
    void createsSettings() throws IOException {
        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link.state()).isEqualTo(UsageLinkState.CONNECTED);
        assertThat(link.changed()).isTrue();
        assertThat(settings)
                .hasContent(UsageScripts.settings(UsageScripts.bashCommand(OUR_SCRIPT))
                        .strip());
    }

    @Test
    @DisplayName("Windows: PowerShell 스크립트(UTF-8 BOM)와 powershell 명령을 쓴다")
    void windowsUsesPowerShell() throws IOException {
        // given
        Path windowsClaude = Files.createDirectories(root.resolve("Users/me/.claude"));

        // when
        UsageLink link = source.connect(windowsQuery());

        // then
        assertThat(link).isEqualTo(new UsageLink(WIN, UsageLinkState.CONNECTED, true));
        Path script = windowsClaude.resolve("tanager-statusline.ps1");
        byte[] bytes = Files.readAllBytes(script);
        assertThat(bytes).startsWith(0xEF, 0xBB, 0xBF);
        assertThat(new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8))
                .isEqualTo(UsageScripts.powerShellScript("C:/Users/me/.claude/tanager-usage.json"));
        assertThat(UsageLinks.statusLine(Files.readString(windowsClaude.resolve("settings.json"))))
                .contains(new UsageLinks.StatusLine.Command(
                        UsageScripts.powerShellCommand("C:/Users/me/.claude/tanager-statusline.ps1")));
    }

    @Test
    @DisplayName("statusLine 이 기존 스크립트를 부르면: 그 스크립트에 한 줄만 더하고 settings.json 은 바꾸지 않는다. 실행 권한은 그대로다")
    void editsExistingScript() throws IOException {
        // given
        String settingsText = "{\"statusLine\": {\"type\": \"command\", \"command\": \"~/.claude/statusline.sh\"}}";
        write(settings, settingsText);
        Path script = claude.resolve("statusline.sh");
        String mine = "#!/bin/bash\ninput=$(cat)\necho \"$input\" | jq -r .model.display_name\n";
        write(script, mine);
        boolean posix = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
        if (posix) {
            Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwxr-x---"));
        }

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link).isEqualTo(new UsageLink(UBUNTU, UsageLinkState.CONNECTED, true));
        assertThat(Files.readString(script))
                .isEqualTo(
                        UsageLinks.withLine(mine, UsageSetup.Shell.BASH, USAGE).orElseThrow());
        assertThat(Files.readString(settings)).isEqualTo(settingsText);
        assertThat(Files.getLastModifiedTime(settings).toInstant()).isEqualTo(BEFORE);
        assertThat(claude.resolve("tanager-statusline.sh")).doesNotExist();
        if (posix) {
            assertThat(Files.getPosixFilePermissions(script))
                    .isEqualTo(Set.of(
                            PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE,
                            PosixFilePermission.OWNER_EXECUTE,
                            PosixFilePermission.GROUP_READ,
                            PosixFilePermission.GROUP_EXECUTE));
        }
    }

    @Test
    @DisplayName("이미 연결됐으면 다시 켜도 아무 파일도 바뀌지 않는다(멱등)")
    void idempotent() throws IOException {
        // given
        write(settings, "{\n  \"theme\": \"dark\"\n}\n");
        source.connect(query());
        for (Path file : List.of(settings, claude.resolve("tanager-statusline.sh"))) {
            Files.setLastModifiedTime(file, FileTime.from(BEFORE));
        }
        Map<String, String> before = snapshot();

        // when
        UsageLink again = source.connect(query());
        UsageLink third = source.connect(query());

        // then
        assertThat(again).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.CONNECTED));
        assertThat(third).isEqualTo(again);
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("settings.json 이 깨진 JSON 이면 아무것도 쓰지 않고 BROKEN_SETTINGS")
    void brokenSettings() throws IOException {
        // given
        write(settings, "{\n  \"theme\": \"dark\",\n}\n");
        Map<String, String> before = snapshot();

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.BROKEN_SETTINGS));
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("안내만 할 경우(인라인 명령 · 없는 스크립트 · 모르는 언어 · 입력 줄 없음)는 아무것도 쓰지 않는다")
    void guideOnly() throws IOException {
        record Case(String command, Optional<String> script, UsageLinkState expected) {}
        List<Case> cases = List.of(
                new Case("jq -r '.model.display_name'", Optional.empty(), UsageLinkState.INLINE_COMMAND),
                new Case("~/.claude/missing.sh", Optional.empty(), UsageLinkState.SCRIPT_MISSING),
                new Case("node ~/.claude/s.js", Optional.of("s.js"), UsageLinkState.UNKNOWN_SCRIPT),
                new Case("~/.claude/s", Optional.of("s"), UsageLinkState.UNKNOWN_SCRIPT),
                new Case("~/.claude/s.sh", Optional.of("s.sh"), UsageLinkState.UNKNOWN_SCRIPT));
        for (Case c : cases) {
            // given
            String text = "{\"statusLine\": {\"type\": \"command\", \"command\": "
                    + tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(c.command()) + "}}";
            write(settings, text);
            if (c.script().isPresent()) {
                write(claude.resolve(c.script().get()), "#!/usr/bin/env node\nconsole.log('x')\n");
            }
            Map<String, String> before = snapshot();

            // when
            UsageLink link = source.connect(query());

            // then
            assertThat(link).as(c.command()).isEqualTo(UsageLink.of(UBUNTU, c.expected()));
            assertThat(source.link(query())).as(c.command()).isEqualTo(link);
            assertThat(snapshot()).as(c.command()).isEqualTo(before);
        }
    }

    @Test
    @DisplayName("상태를 보기(link)만 하면 아무것도 만들지 않는다 — 연결할 수 있으면 NOT_CONNECTED")
    void linkDoesNotWrite() throws IOException {
        // given
        write(settings, "{}");
        Map<String, String> before = snapshot();

        // when · then
        assertThat(source.link(query())).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.NOT_CONNECTED));
        assertThat(snapshot()).isEqualTo(before);
        assertThat(source.setup(query())).extracting(UsageSetup::link).containsOnly(UsageLinkState.NOT_CONNECTED);
    }

    @Test
    @DisplayName("그 환경에 사용자 폴더가 없으면(Claude Code 를 쓰지 않음) 아무것도 만들지 않는다")
    void noUserDir() throws IOException {
        // given
        Files.delete(claude);

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.NO_USER_DIR));
        assertThat(root.resolve("home/me/.claude")).doesNotExist();
    }

    @Test
    @DisplayName("CLAUDE_CONFIG_DIR 로 옮긴 사용자 폴더에 연결한다")
    void followsConfigDir() throws IOException {
        // given
        Path moved = Files.createDirectories(root.resolve("data/claude"));

        // when
        UsageLink link = source.connect(ClaudeUsageSourceTest.query(
                root, Map.<String, PathSetting>of(), Map.of("CLAUDE_CONFIG_DIR", "/data/claude")));

        // then
        assertThat(link.changed()).isTrue();
        assertThat(moved.resolve("settings.json")).exists();
        assertThat(Files.readString(moved.resolve("tanager-statusline.sh")))
                .contains("/data/claude/tanager-usage.json");
        assertThat(settings).doesNotExist();
    }

    @Test
    @DisplayName("settings.json 이나 스크립트가 링크면(dotfile 관리) 쓰지 않고 LINKED_FILE")
    void linkedFiles() throws IOException {
        // given
        Path real = Files.createDirectories(root.resolve("dotfiles")).resolve("settings.json");
        write(real, "{\"theme\": \"dark\"}");
        try {
            Files.createSymbolicLink(settings, real);
        } catch (UnsupportedOperationException | IOException e) {
            Assumptions.abort("심볼릭 링크를 만들 수 없다: " + e.getClass().getSimpleName());
        }
        Map<String, String> before = snapshot();

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.LINKED_FILE));
        assertThat(Files.isSymbolicLink(settings)).isTrue();
        assertThat(snapshot()).isEqualTo(before);
        assertThat(claude.resolve("tanager-statusline.sh")).doesNotExist();
    }

    @Test
    @DisplayName("고치는 사이 Claude Code 가 settings.json 을 바꾸면 덮지 않고 BUSY — 바뀐 내용이 그대로 남는다")
    void settingsRace() throws IOException {
        // given
        write(settings, "{\"theme\": \"dark\"}");
        UsageLinkWriter writer = new UsageLinkWriter(target -> {
            if (target.equals(settings)) {
                Files.writeString(settings, "{\"theme\": \"light\"}");
            }
        });

        // when
        UsageLink link = writer.connect(query());

        // then
        assertThat(link).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.BUSY));
        assertThat(settings).hasContent("{\"theme\": \"light\"}");
        try (Stream<Path> files = Files.list(claude)) {
            assertThat(files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".tmp")))
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("고치는 사이 스크립트가 바뀌면 덮지 않고 BUSY")
    void scriptRace() throws IOException {
        // given
        write(settings, "{\"statusLine\": {\"type\": \"command\", \"command\": \"bash ~/.claude/s.sh\"}}");
        Path script = claude.resolve("s.sh");
        write(script, "input=$(cat)\necho a\n");
        UsageLinkWriter writer = new UsageLinkWriter(target -> {
            if (target.equals(script)) {
                Files.writeString(script, "input=$(cat)\necho b\n");
            }
        });

        // when
        UsageLink link = writer.connect(query());

        // then
        assertThat(link).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.BUSY));
        assertThat(script).hasContent("input=$(cat)\necho b");
    }

    @Test
    @DisplayName("우리 스크립트가 이미 있으면(지난번 settings.json 쓰기 실패 등) 덮지 않고 statusLine 만 더한다")
    void keepsExistingOwnScript() throws IOException {
        // given
        Path ours = claude.resolve("tanager-statusline.sh");
        write(ours, UsageScripts.bashScript(USAGE) + "# 내가 고친 줄\n");

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link.changed()).isTrue();
        assertThat(Files.readString(ours)).endsWith("# 내가 고친 줄\n");
        assertThat(settings).exists();
    }
}
