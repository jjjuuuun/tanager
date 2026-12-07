package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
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
import tanager.application.port.out.ModeKeepingReplace;
import tanager.application.port.out.ModeKeepingReplace.Outcome;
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
    private static final String CONTEXT = "/home/me/.claude/tanager-context";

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
        return windowsQuery("C:\\Users\\me");
    }

    private ProviderQuery windowsQuery(String home) {
        return new ProviderQuery(
                WIN,
                WorkspacePath.of(WIN, home).value().orElseThrow(),
                Map.of(),
                Map.of(),
                path -> Optional.of(root.resolve(String.join("/", path.segments()))));
    }

    private ProviderQuery query(ModeKeepingReplace replace) {
        ProviderQuery plain = query();
        return new ProviderQuery(plain.env(), plain.home(), plain.variables(), plain.paths(), plain.host(), replace);
    }

    private Path host(WorkspacePath path) {
        return root.resolve(String.join("/", path.segments()));
    }

    /** 그 환경 안에서 바꾸는 척 — 받은 경로를 남기고, 정한 답이 없으면 그 자리에서 원본과 비교한 뒤 임시 파일을 옮긴다. */
    private final class InsideReplace implements ModeKeepingReplace {
        private final Optional<Outcome> answer;
        private final List<List<String>> calls = new java.util.ArrayList<>();

        InsideReplace() {
            this.answer = Optional.empty();
        }

        InsideReplace(Outcome answer) {
            this.answer = Optional.of(answer);
        }

        @Override
        public boolean handles(WorkspacePath target) {
            return true;
        }

        @Override
        public Outcome replace(WorkspacePath target, WorkspacePath temp, WorkspacePath original) {
            calls.add(List.of(target.path(), temp.path(), original.path()));
            if (answer.isPresent()) {
                return answer.get();
            }
            try {
                if (!java.util.Arrays.equals(Files.readAllBytes(host(original)), Files.readAllBytes(host(target)))) {
                    return Outcome.CHANGED;
                }
                Files.move(
                        host(temp), host(target), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return Outcome.REPLACED;
            } catch (IOException e) {
                return Outcome.FAILED;
            }
        }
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
                .hasContent(UsageScripts.bashScript(USAGE, CONTEXT).strip());
        assertThat(Files.readString(settings))
                .isEqualTo("{\n  \"model\": \"opus\",\n  \"env\": {\n    \"TOKEN\": \"secret\"\n  },\n"
                        + "  \"statusLine\": {\n    \"type\": \"command\",\n"
                        + "    \"command\": \"bash '/home/me/.claude/tanager-statusline.sh'\"\n  }\n}\n");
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
        assertThat(Files.readString(settings))
                .isEqualTo("{\n  \"statusLine\": {\n    \"type\": \"command\",\n"
                        + "    \"command\": \"bash '/home/me/.claude/tanager-statusline.sh'\"\n  }\n}\n");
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
                .isEqualTo(UsageScripts.powerShellScript(
                        "C:/Users/me/.claude/tanager-usage.json", "C:/Users/me/.claude/tanager-context"));
        assertThat(UsageLinks.statusLine(Files.readString(windowsClaude.resolve("settings.json"))))
                .contains(new UsageLinks.StatusLine.Command("powershell -NoProfile -ExecutionPolicy RemoteSigned"
                        + " -File 'C:/Users/me/.claude/tanager-statusline.ps1'"));
    }

    @Test
    @DisplayName("statusLine 이 기존 스크립트를 부르면: 그 스크립트에 두 줄만 더하고 settings.json 은 바꾸지 않는다. 임시 파일 → 원자적 바꿔치기이고 실행 권한은 그대로다")
    void editsExistingScript() throws IOException {
        // given
        String settingsText = "{\"statusLine\": {\"type\": \"command\", \"command\": \"~/.claude/statusline.sh\"}}";
        write(settings, settingsText);
        Path script = claude.resolve("statusline.sh");
        String mine = "#!/bin/bash\ninput=$(cat)\necho \"$input\" | jq -r .model.display_name\n";
        write(script, mine);
        // 바로 실행하는 리눅스 스크립트라 권한을 지킬 수 있어야 고친다 — 권한이 없는 곳(Windows)은 directScriptNeedsMode 가 본다
        boolean posix = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
        Assumptions.assumeTrue(posix, "POSIX 권한이 있는 파일시스템이 아니다");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwxr-x---"));
        Object inode = Files.readAttributes(script, BasicFileAttributes.class).fileKey();

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link).isEqualTo(new UsageLink(UBUNTU, UsageLinkState.CONNECTED, true));
        assertThat(Files.readString(script))
                .startsWith("#!/bin/bash\ninput=$(cat)\ntanager_limits=$(printf '%s' \"$input\" | tr -d '\\r\\n'")
                .contains("'/home/me/.claude/tanager-usage.json'")
                .contains("'/home/me/.claude/tanager-context'/\"$tanager_sid.json\"")
                .endsWith("\necho \"$input\" | jq -r .model.display_name\n");
        assertThat(Files.readString(script).lines()).hasSize(5);
        assertThat(Files.readString(settings)).isEqualTo(settingsText);
        assertThat(Files.getLastModifiedTime(settings).toInstant()).isEqualTo(BEFORE);
        assertThat(claude.resolve("tanager-statusline.sh")).doesNotExist();
        if (inode != null) {
            // 같은 파일을 잘라 다시 쓰지 않고 새 파일로 바꿔치기했다 — 도는 셸이 반쯤 쓴 파일을 읽지 않는다
            assertThat(Files.readAttributes(script, BasicFileAttributes.class).fileKey())
                    .isNotEqualTo(inode);
        }
        assertThat(Files.getPosixFilePermissions(script))
                .isEqualTo(Set.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_READ,
                        PosixFilePermission.GROUP_EXECUTE));
        try (Stream<Path> files = Files.list(claude)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("settings.json", "statusline.sh");
        }
    }

    @Test
    @DisplayName("앱이 권한을 다룰 수 없으면(Windows 에서 WSL 파일) 그 환경 안에서 바꾼다 — 같은 폴더의 임시 파일을 넘기고, settings.json 도 같다")
    void replacesInsideEnvironment() throws IOException {
        // given
        write(settings, "{\"theme\": \"dark\"}");
        Path ours = claude.resolve("tanager-statusline.sh");
        write(ours, "#!/usr/bin/env bash\ninput=$(cat)\necho mine\n");
        InsideReplace inside = new InsideReplace();
        UsageLinkWriter writer = new UsageLinkWriter(target -> {}, file -> false);

        // when
        UsageLink link = writer.connect(query(inside));

        // then
        assertThat(link).isEqualTo(new UsageLink(UBUNTU, UsageLinkState.CONNECTED, true));
        assertThat(inside.calls).hasSize(2);
        assertThat(inside.calls.get(0).get(0)).isEqualTo("/home/me/.claude/tanager-statusline.sh");
        assertThat(inside.calls.get(0).get(1))
                .startsWith("/home/me/.claude/.tanager-statusline.sh.")
                .endsWith(".tanager.tmp");
        assertThat(inside.calls.get(0).get(2))
                .startsWith("/home/me/.claude/.tanager-statusline.sh.")
                .isNotEqualTo(inside.calls.get(0).get(1));
        assertThat(inside.calls.get(1).get(0)).isEqualTo("/home/me/.claude/settings.json");
        assertThat(Files.readString(ours)).contains("tanager_limits=");
        assertThat(Files.readString(settings)).contains("\"statusLine\"");
        try (Stream<Path> files = Files.list(claude)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("settings.json", "tanager-statusline.sh");
        }
    }

    @Test
    @DisplayName("그 환경 안에서 바꾸기가 실패하면 FAILED, 도구가 없으면 REPLACE_UNSUPPORTED — 원래 파일은 그대로고 임시 파일(두 개)은 남지 않는다")
    void insideReplaceFailure() throws IOException {
        // given
        String settingsText = "{\"statusLine\": {\"type\": \"command\", \"command\": \"~/.claude/statusline.sh\"}}";
        write(settings, settingsText);
        Path script = claude.resolve("statusline.sh");
        write(script, "#!/bin/bash\ninput=$(cat)\necho a\n");
        Map<String, String> before = snapshot();
        UsageLinkWriter writer = new UsageLinkWriter(target -> {}, file -> false);

        // when · then
        assertThat(writer.connect(query(new InsideReplace(Outcome.FAILED))))
                .isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.FAILED));
        assertThat(snapshot()).isEqualTo(before);
        assertThat(writer.connect(query(new InsideReplace(Outcome.UNSUPPORTED))))
                .isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.REPLACE_UNSUPPORTED));
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("그 환경 안에서 바꿀 때 비교도 그 자리에서 한다 — 바로 앞에 Claude Code 가 settings.json 을 바꿨으면 BUSY, 바뀐 내용이 남는다")
    void insideReplaceRace() throws IOException {
        // given
        write(settings, "{\"theme\": \"dark\"}");
        UsageLinkWriter writer = new UsageLinkWriter(
                target -> {
                    if (target.equals(settings)) {
                        Files.writeString(settings, "{\"theme\": \"light\"}");
                    }
                },
                file -> false);

        // when
        UsageLink link = writer.connect(query(new InsideReplace()));

        // then
        assertThat(link).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.BUSY));
        assertThat(settings).hasContent("{\"theme\": \"light\"}");
        try (Stream<Path> files = Files.list(claude)) {
            assertThat(files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".tmp")))
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("권한을 지킬 방법이 없으면: 바로 실행하는 리눅스 스크립트는 안내만(EXECUTABLE_SCRIPT), 해석기로 부르는 스크립트는 바꿔치기한다")
    void directScriptNeedsMode() throws IOException {
        // given
        Path script = claude.resolve("statusline.sh");
        write(script, "#!/bin/bash\ninput=$(cat)\necho a\n");
        UsageLinkWriter writer = new UsageLinkWriter(target -> {}, file -> false);
        write(settings, "{\"statusLine\": {\"type\": \"command\", \"command\": \"~/.claude/statusline.sh\"}}");
        Map<String, String> before = snapshot();

        // when
        UsageLink direct = writer.connect(query());

        // then
        assertThat(direct).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.EXECUTABLE_SCRIPT));
        assertThat(writer.inspect(query())).isEqualTo(direct);
        assertThat(snapshot()).isEqualTo(before);

        // when
        write(settings, "{\"statusLine\": {\"type\": \"command\", \"command\": \"bash ~/.claude/statusline.sh\"}}");
        UsageLink viaBash = writer.connect(query());

        // then
        assertThat(viaBash).isEqualTo(new UsageLink(UBUNTU, UsageLinkState.CONNECTED, true));
        assertThat(Files.readString(script)).contains("tanager_limits=");
    }

    @Test
    @DisplayName("홈 · 사용자 폴더 밖의 스크립트(/usr/local/bin 등)는 고치지 않고 SCRIPT_OUTSIDE. 사용자 폴더(CLAUDE_CONFIG_DIR) 안은 고친다")
    void scriptOutsideHome() throws IOException {
        // given
        Path shared = Files.createDirectories(root.resolve("usr/local/bin")).resolve("statusline.sh");
        write(shared, "#!/bin/bash\ninput=$(cat)\necho a\n");
        write(settings, "{\"statusLine\": {\"type\": \"command\", \"command\": \"/usr/local/bin/statusline.sh\"}}");
        Map<String, String> before = snapshot();

        // when
        UsageLink outside = source.connect(query());

        // then
        assertThat(outside).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.SCRIPT_OUTSIDE));
        assertThat(snapshot()).isEqualTo(before);

        // given
        Path moved = Files.createDirectories(root.resolve("data/claude"));
        write(
                moved.resolve("settings.json"),
                "{\"statusLine\": {\"type\": \"command\", \"command\": \"bash /data/claude/s.sh\"}}");
        write(moved.resolve("s.sh"), "input=$(cat)\necho a\n");

        // when
        UsageLink inUserDir = source.connect(ClaudeUsageSourceTest.query(
                root, Map.<String, PathSetting>of(), Map.of("CLAUDE_CONFIG_DIR", "/data/claude")));

        // then
        assertThat(inUserDir).isEqualTo(new UsageLink(UBUNTU, UsageLinkState.CONNECTED, true));
    }

    @Test
    @DisplayName("가리키는 곳이 없는 링크도 읽지 않고 LINKED_FILE — 깨진 JSON 이나 쓰기 실패로 오판하지 않는다")
    void danglingLink() throws IOException {
        // given
        try {
            Files.createSymbolicLink(settings, root.resolve("nowhere/settings.json"));
        } catch (UnsupportedOperationException | IOException e) {
            Assumptions.abort("심볼릭 링크를 만들 수 없다: " + e.getClass().getSimpleName());
        }

        // when · then
        assertThat(source.connect(query())).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.LINKED_FILE));
        assertThat(Files.isSymbolicLink(settings)).isTrue();
    }

    @Test
    @DisplayName("BOM 없는 PowerShell 스크립트에 한글 경로 줄을 넣을 때: 원래 ASCII 뿐이면 BOM 을 붙이고, 다른 글자가 있으면 안내만(SCRIPT_ENCODING)")
    void powerShellEncoding() throws IOException {
        // given
        Path dir = Files.createDirectories(root.resolve("Users/준/.claude"));
        Path script = dir.resolve("s.ps1");
        write(
                dir.resolve("settings.json"),
                "{\"statusLine\": {\"type\": \"command\", \"command\": "
                        + "\"powershell -NoProfile -File C:/Users/준/.claude/s.ps1\"}}");
        String ascii =
                "$input_json = $input | Out-String | ConvertFrom-Json\nWrite-Output $input_json.model.display_name\n";
        write(script, ascii);

        // when
        UsageLink plain = source.connect(windowsQuery("C:\\Users\\준"));

        // then
        assertThat(plain).isEqualTo(new UsageLink(WIN, UsageLinkState.CONNECTED, true));
        byte[] bytes = Files.readAllBytes(script);
        assertThat(bytes).startsWith(0xEF, 0xBB, 0xBF);
        assertThat(new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8))
                .contains("'C:/Users/준/.claude/tanager-usage.json'");

        // given
        write(script, "# 내 상태줄\n" + ascii);
        Map<String, String> before = snapshot();

        // when
        UsageLink korean = source.connect(windowsQuery("C:\\Users\\준"));

        // then
        assertThat(korean).isEqualTo(UsageLink.of(WIN, UsageLinkState.SCRIPT_ENCODING));
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("Windows 사용자 폴더 경로에 작은따옴표가 있으면 명령에 안전하게 넣을 수 없다 — 안내만(UNQUOTABLE_PATH)")
    void quoteInPath() throws IOException {
        // given
        Files.createDirectories(root.resolve("Users/o'neil/.claude"));
        Map<String, String> before = snapshot();

        // when
        UsageLink link = source.connect(windowsQuery("C:\\Users\\o'neil"));

        // then
        assertThat(link).isEqualTo(UsageLink.of(WIN, UsageLinkState.UNQUOTABLE_PATH));
        assertThat(snapshot()).isEqualTo(before);
        assertThat(root.resolve("Users/o'neil/.claude/settings.json")).doesNotExist();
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
        write(ours, UsageScripts.bashScript(USAGE, CONTEXT) + "# 내가 고친 줄\n");

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link.changed()).isTrue();
        assertThat(Files.readString(ours)).endsWith("# 내가 고친 줄\n");
        assertThat(settings).exists();
    }

    /** #390 이 만든 스크립트 그대로 — 사용률 한 줄만 있다. */
    private static String scriptOf390() {
        return "#!/usr/bin/env bash\ninput=$(cat)\n" + UsageScripts.bashLine(USAGE) + "\n"
                + "printf '%s' \"$input\" | tr -d '\\r\\n' | sed -n 's/.*\"display_name\" *: *\"\\([^\"]*\\)\".*/\\1/p'\n";
    }

    @Test
    @DisplayName("옛 연결(#390 의 사용률 한 줄만): 보기만 하면 NOT_CONNECTED 이고 아무것도 쓰지 않는다(#376)")
    void oldLinkIsNotConnected() throws IOException {
        // given
        write(settings, "{\"statusLine\": {\"type\": \"command\", \"command\": \"bash '" + OUR_SCRIPT + "'\"}}");
        write(claude.resolve("tanager-statusline.sh"), scriptOf390());
        Map<String, String> before = snapshot();

        // when
        UsageLink link = source.link(query());

        // then
        assertThat(link).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.NOT_CONNECTED));
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("옛 연결(#390): 연결하면 빠진 컨텍스트 줄만 더하고 옛 줄 · settings.json 은 그대로다. 다시 해도 바뀌지 않는다(#376)")
    void upgradesOldLink() throws IOException {
        // given
        String settingsText = "{\"statusLine\": {\"type\": \"command\", \"command\": \"bash '" + OUR_SCRIPT + "'\"}}";
        write(settings, settingsText);
        Path ours = claude.resolve("tanager-statusline.sh");
        write(ours, scriptOf390());

        // when
        UsageLink link = source.connect(query());

        // then
        assertThat(link).isEqualTo(new UsageLink(UBUNTU, UsageLinkState.CONNECTED, true));
        assertThat(Files.readString(ours))
                .isEqualTo(UsageLinks.withLines(scriptOf390(), UsageSetup.Shell.BASH, USAGE, CONTEXT)
                        .orElseThrow());
        assertThat(Files.readString(ours)).contains(UsageScripts.bashLine(USAGE));
        assertThat(Files.readString(ours)).contains(UsageScripts.bashContextLine(CONTEXT));
        assertThat(Files.readString(settings)).isEqualTo(settingsText);
        assertThat(Files.getLastModifiedTime(settings).toInstant()).isEqualTo(BEFORE);

        // given
        Files.setLastModifiedTime(ours, FileTime.from(BEFORE));
        Map<String, String> before = snapshot();

        // when
        UsageLink again = source.connect(query());

        // then
        assertThat(again).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.CONNECTED));
        assertThat(snapshot()).isEqualTo(before);
        try (Stream<Path> files = Files.list(claude)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("settings.json", "tanager-statusline.sh");
        }
    }

    @Test
    @DisplayName("옛 연결을 고칠 때도 안전장치가 같다 — 고치는 사이 스크립트가 바뀌면 BUSY, 홈 밖 스크립트는 SCRIPT_OUTSIDE(#376)")
    void upgradeKeepsSafety() throws IOException {
        // given
        write(settings, "{\"statusLine\": {\"type\": \"command\", \"command\": \"bash '" + OUR_SCRIPT + "'\"}}");
        Path ours = claude.resolve("tanager-statusline.sh");
        write(ours, scriptOf390());
        UsageLinkWriter racing = new UsageLinkWriter(target -> Files.writeString(target, "input=$(cat)\necho b"));

        // when
        UsageLink busy = racing.connect(query());

        // then
        assertThat(busy).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.BUSY));
        assertThat(ours).hasContent("input=$(cat)\necho b");

        // given — 다른 사용자도 쓰는 곳의 옛 스크립트
        Path outside = Files.createDirectories(root.resolve("usr/local/bin")).resolve("status.sh");
        write(outside, scriptOf390());
        write(settings, "{\"statusLine\": {\"type\": \"command\", \"command\": \"bash /usr/local/bin/status.sh\"}}");
        Map<String, String> before = snapshot();

        // when
        UsageLink outsideLink = source.connect(query());

        // then
        assertThat(outsideLink).isEqualTo(UsageLink.of(UBUNTU, UsageLinkState.SCRIPT_OUTSIDE));
        assertThat(snapshot()).isEqualTo(before);
    }
}
