package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.UsageError;
import tanager.application.port.out.UsageSetup;
import tanager.application.port.out.UsageSource;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ToolUsage;
import tanager.domain.toolkit.UsageLimit;

/** Claude Code 상태줄이 남긴 사용률 파일 읽기(FR-TK-11, #326). 입력 예시는 공식 문서(code.claude.com/docs/en/statusline)의 것이다. */
class ClaudeUsageSourceTest {
    static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final Instant AT = Instant.parse("2026-12-02T01:02:03Z");

    /** 공식 문서의 전체 입력 중 이 시험에 필요한 만큼. 사용률과 무관한 값은 결과에 남지 않아야 한다. */
    static final String DOCUMENTED = """
            {"cwd":"/current/working/directory","session_id":"abc123","session_name":"my-session",
             "transcript_path":"/path/to/transcript.jsonl",
             "model":{"id":"claude-opus","display_name":"Opus"},
             "workspace":{"current_dir":"/current/working/directory","added_dirs":[]},
             "context_window":{"used_percentage":8,"current_usage":{"input_tokens":8500}},
             "rate_limits":{"five_hour":{"used_percentage":23.5,"resets_at":1738425600},
              "seven_day":{"used_percentage":41.2,"resets_at":1738857600},
              "spend_limit":{"used_percentage":62.8,"resets_at":1740787200,"period":"monthly"}},
             "vim":{"mode":"NORMAL"}}""";

    @TempDir
    Path root;

    private final ClaudeUsageSource source = new ClaudeUsageSource();
    private Path claude;

    @BeforeEach
    void home() throws IOException {
        claude = Files.createDirectories(root.resolve("home/me/.claude"));
    }

    private ProviderQuery query(Map<String, PathSetting> paths) {
        return query(root, paths, Map.of());
    }

    static ProviderQuery query(Path root, Map<String, PathSetting> paths, Map<String, String> variables) {
        return new ProviderQuery(
                UBUNTU,
                WorkspacePath.of(UBUNTU, "/home/me").value().orElseThrow(),
                variables,
                paths,
                path -> Optional.of(root.resolve(String.join("/", path.segments()))));
    }

    private static void write(Path file, String json) throws IOException {
        Files.writeString(file, json, StandardCharsets.UTF_8);
        Files.setLastModifiedTime(file, FileTime.from(AT));
    }

    private Result<ToolUsage, UsageError> readWith(String json) throws IOException {
        write(claude.resolve("tanager-usage.json"), json);
        return source.read(query(Map.of()));
    }

    @Test
    @DisplayName("기본 위치(사용자 폴더의 tanager-usage.json)에서 5시간 · 주간 사용률 · 초기화 시각과 파일 시각을 읽는다")
    void readsDocumentedInput() throws IOException {
        // when
        ToolUsage usage = readWith(DOCUMENTED).value().orElseThrow();

        // then
        assertThat(usage)
                .isEqualTo(new ToolUsage(
                        ClaudeToolkitProvider.ID,
                        UBUNTU,
                        AT,
                        List.of(
                                new UsageLimit(
                                        UsageLimit.Window.FIVE_HOUR,
                                        23.5 / 100,
                                        Optional.of(Instant.ofEpochSecond(1738425600))),
                                new UsageLimit(
                                        UsageLimit.Window.SEVEN_DAY,
                                        41.2 / 100,
                                        Optional.of(Instant.ofEpochSecond(1738857600))))));
        assertThat(usage.toString()).doesNotContain("abc123", "transcript", "my-session");
    }

    @Test
    @DisplayName("한쪽만 있으면 그것만, 100 을 넘으면 100% 로, 초기화 시각이 숫자가 아니면 모르는 것으로 읽는다")
    void partialLimits() throws IOException {
        // when
        ToolUsage usage = readWith("{\"rate_limits\":{\"seven_day\":{\"used_percentage\":104,\"resets_at\":\"soon\"}}}")
                .value()
                .orElseThrow();

        // then
        assertThat(usage.limits()).containsExactly(new UsageLimit(UsageLimit.Window.SEVEN_DAY, 1.0, Optional.empty()));
    }

    @Test
    @DisplayName("파일이 없으면 NOT_CONNECTED, 사용률이 없으면 NO_LIMITS, 깨졌거나 쓰는 중이면 UNREADABLE — 예외 없음")
    void errors() throws IOException {
        assertThat(source.read(query(Map.of())).error()).contains(UsageError.NOT_CONNECTED);
        assertThat(readWith("{\"cwd\":\"/x\"}").error()).contains(UsageError.NO_LIMITS);
        assertThat(readWith("{\"rate_limits\":{\"five_hour\":{\"used_percentage\":\"high\"}}}")
                        .error())
                .contains(UsageError.NO_LIMITS);
        assertThat(readWith("{\"rate_limits\":null}").error()).contains(UsageError.NO_LIMITS);
        assertThat(readWith("{\"rate_limits\":{\"five_h").error()).contains(UsageError.UNREADABLE);
        assertThat(readWith("").error()).contains(UsageError.UNREADABLE);
        assertThat(readWith("[]").error()).contains(UsageError.UNREADABLE);
    }

    @Test
    @DisplayName("설정 usageFile 로 다른 파일을 읽는다 — ${home} 을 쓸 수 있고, 아직 없는 파일이면 기본 위치로 넘어가지 않고 NOT_CONNECTED")
    void configuredFile() throws IOException {
        // given
        Map<String, PathSetting> paths =
                Map.of("usageFile", new PathSetting.Single("${home}/.cache/claude-usage/statusline.json"));
        write(claude.resolve("tanager-usage.json"), DOCUMENTED);

        // when · then
        assertThat(source.read(query(paths)).error()).contains(UsageError.NOT_CONNECTED);
        Path custom = Files.createDirectories(root.resolve("home/me/.cache/claude-usage"));
        write(custom.resolve("statusline.json"), "{\"rate_limits\":{\"five_hour\":{\"used_percentage\":5}}}");
        assertThat(source.read(query(paths)).value().orElseThrow().limits())
                .containsExactly(new UsageLimit(UsageLimit.Window.FIVE_HOUR, 0.05, Optional.empty()));
    }

    @Test
    @DisplayName("CLAUDE_CONFIG_DIR 로 옮긴 사용자 폴더를 따라간다")
    void followsConfigDir() throws IOException {
        // given
        Path moved = Files.createDirectories(root.resolve("data/claude"));
        write(moved.resolve("tanager-usage.json"), DOCUMENTED);

        // when
        Result<ToolUsage, UsageError> usage =
                source.read(query(root, Map.of(), Map.of("CLAUDE_CONFIG_DIR", "/data/claude")));

        // then
        assertThat(usage.isOk()).isTrue();
    }

    @Test
    @DisplayName("로그인 정보 · ~/.claude.json · 설정 파일은 열지 않는다 — 사용률 파일 하나만 연다")
    void opensOnlyTheUsageFile() throws IOException {
        // given
        Files.writeString(claude.resolve(".credentials.json"), "{}");
        Files.writeString(claude.resolve("settings.json"), "{}");
        Files.writeString(claude.resolveSibling(".claude.json"), "{}");
        write(claude.resolve("tanager-usage.json"), DOCUMENTED);
        List<Path> opened = new ArrayList<>();
        ClaudeUsageSource recording = new ClaudeUsageSource(file -> {
            opened.add(file);
            return Files.newInputStream(file);
        });

        // when
        recording.read(query(Map.of()));
        recording.setup(query(Map.of()));

        // then
        assertThat(opened).containsExactly(claude.resolve("tanager-usage.json"));
    }

    @Test
    @DisplayName("연결 안내는 읽는 그 파일에 쓰는 조각이다 — 리눅스는 bash 하나, Windows 는 PowerShell 다음 bash. 붙일 줄은 사용률 · 컨텍스트 두 줄")
    void setupWritesTheFileItReads() {
        // when
        List<UsageSetup> linux =
                source.setup(query(Map.of("usageFile", new PathSetting.Single("${home}/usage file.json"))));
        ShellEnvironment windows = new ShellEnvironment.Windows();
        List<UsageSetup> win = source.setup(new ProviderQuery(
                windows,
                WorkspacePath.of(windows, "C:\\Users\\user").value().orElseThrow(),
                Map.of(),
                Map.of(),
                path -> Optional.of(root)));

        // then
        assertThat(linux).extracting(UsageSetup::shell).containsExactly(UsageSetup.Shell.BASH);
        assertThat(linux.getFirst().line())
                .contains("'/home/me/usage file.json'")
                // 대화별 컨텍스트는 사용률 파일 옆 폴더에 남긴다(#376)
                .contains("'/home/me/tanager-context'");
        assertThat(linux.getFirst().line().lines()).hasSize(2);
        assertThat(linux.getFirst().script()).contains(linux.getFirst().line());
        assertThat(linux.getFirst().settingsFile()).isEqualTo("/home/me/.claude/settings.json");
        assertThat(win)
                .extracting(UsageSetup::shell)
                .containsExactly(UsageSetup.Shell.POWERSHELL, UsageSetup.Shell.BASH);
        assertThat(win.getFirst().line())
                .contains("C:/Users/user/.claude/tanager-usage.json")
                .contains("'C:/Users/user/.claude/tanager-context'");
        assertThat(win.getFirst().settings())
                .contains("-File 'C:/Users/user/.claude/tanager-statusline.ps1'")
                .doesNotContain("C:\\\\Users");
    }

    @Test
    @DisplayName("ServiceLoader 로 등록돼 있고 도구함 공급자와 같은 id 다")
    void registered() {
        // when
        List<UsageSource> found = new ArrayList<>();
        ServiceLoader.load(UsageSource.class).forEach(found::add);

        // then
        assertThat(found).hasSize(1);
        assertThat(found.getFirst()).isInstanceOf(ClaudeUsageSource.class);
        assertThat(found.getFirst().id()).isEqualTo(ClaudeToolkitProvider.ID);
        assertThat(found.getFirst().variables()).containsExactly("CLAUDE_CONFIG_DIR");
    }
}
