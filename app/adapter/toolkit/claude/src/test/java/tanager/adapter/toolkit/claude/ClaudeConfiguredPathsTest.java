package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.ClaudeFixture.path;
import static tanager.adapter.toolkit.claude.Scans.item;
import static tanager.adapter.toolkit.claude.Scans.names;
import static tanager.adapter.toolkit.claude.Scans.ok;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ConversationQuery;
import tanager.application.port.out.ConversationScan;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.ToolkitQuery;
import tanager.application.port.out.ToolkitScan;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitWarning;
import tanager.domain.toolkit.ToolkitWarning.PathIgnored;

/** 설정 {@code toolkit.paths.claude-code} 와 {@code CLAUDE_CONFIG_DIR} 로 옮긴 위치를 읽는다(#251). 내용은 모두 합성이다. */
class ClaudeConfiguredPathsTest {
    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("Ubuntu-24.04");
    private static final WorkspacePath PROJECT = path(WSL, "/home/dev/app");
    private static final WorkspacePath HOME = path(WSL, "/home/dev");
    private static final WorkspacePath DATA = path(WSL, "/data");
    private static final String MOVED = "/data/.claude";

    @TempDir
    Path tmp;

    private Path homeDir;
    private Path dataDir;
    private Path projectDir;
    private ClaudeFixture fixture;

    @BeforeEach
    void setUp() throws IOException {
        homeDir = tmp.resolve("home");
        dataDir = tmp.resolve("data");
        projectDir = tmp.resolve("app");
        // 기본 위치(~/.claude)에는 다른 스킬 하나만 둔다 — 옮긴 위치를 읽으면 보이지 않아야 한다
        skill(homeDir.resolve(".claude"), "only-default");
        Files.createDirectories(projectDir);
        fixture = new ClaudeFixture()
                .mount(HOME, homeDir)
                .mount(PROJECT, projectDir)
                .copy("home", dataDir, DATA)
                .mount(path(WSL, "/shared"), Files.createDirectories(tmp.resolve("shared")))
                .mount(path(WSL, "/opt"), Files.createDirectories(tmp.resolve("opt")));
    }

    private static void skill(Path claudeDir, String name) throws IOException {
        Path file = claudeDir.resolve("skills").resolve(name).resolve("SKILL.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "---\nname: " + name + "\ndescription: synthetic\n---\n", StandardCharsets.UTF_8);
    }

    private static PathSetting one(String raw) {
        return new PathSetting.Single(raw);
    }

    private ToolkitScan scan(Map<String, String> variables, Map<String, PathSetting> paths) {
        return ok(new ClaudeToolkitProvider()
                .scan(new ToolkitQuery(PROJECT, Optional.of(HOME), variables, paths, fixture.hostFunction())));
    }

    private static List<ToolkitWarning> pathWarnings(ToolkitScan scan) {
        return scan.warnings().stream().filter(w -> w instanceof PathIgnored).toList();
    }

    @Test
    @DisplayName("공급자는 CLAUDE_CONFIG_DIR 을 홈과 함께 묻고, 위치 설정 키 여섯 개를 알린다")
    void declaresVariablesAndKeys() {
        // given
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider();

        // when / then
        assertThat(provider.variables()).containsExactly("CLAUDE_CONFIG_DIR");
        assertThat(provider.pathKeys()).isEqualTo(ClaudePaths.PATH_KEYS);
        assertThat(new ClaudeProjectsImporter().variables()).containsExactly("CLAUDE_CONFIG_DIR");
    }

    @Test
    @DisplayName("설정 userDir 이면 그 폴더의 스킬 · 에이전트 · 메모리를 USER 로 읽고 기본 ~/.claude 는 읽지 않는다")
    void configuredUserDirReplacesDefault() {
        // when
        ToolkitScan scan = scan(Map.of(), Map.of(ClaudePaths.USER_DIR, one(MOVED)));

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("deploy", "notes");
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "notes").source())
                .isEqualTo(new SourceRef(path(WSL, MOVED + "/skills/notes/SKILL.md")));
        assertThat(names(scan, ToolkitKind.SUBAGENT, ToolkitScope.USER)).containsExactly("reviewer");
        assertThat(item(scan, ToolkitKind.MEMORY, ToolkitScope.USER, "CLAUDE.md")
                        .source())
                .isEqualTo(new SourceRef(path(WSL, MOVED + "/CLAUDE.md")));
        assertThat(pathWarnings(scan)).isEmpty();
    }

    @Test
    @DisplayName("그 환경의 CLAUDE_CONFIG_DIR 이 있고 설정이 없으면 그 폴더를 USER 로 읽고 .claude.json 도 그 폴더에서 읽는다")
    void claudeConfigDirFromEnvironment() throws IOException {
        // given
        Files.writeString(
                dataDir.resolve(".claude").resolve(".claude.json"),
                "{\"mcpServers\":{\"relocated\":{\"command\":\"synthetic\"}}}",
                StandardCharsets.UTF_8);

        // when
        ToolkitScan scan = scan(Map.of("CLAUDE_CONFIG_DIR", MOVED), Map.of());

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("deploy", "notes");
        assertThat(item(scan, ToolkitKind.MCP_SERVER, ToolkitScope.USER, "relocated")
                        .source())
                .isEqualTo(new SourceRef(path(WSL, MOVED + "/.claude.json")));
    }

    @Test
    @DisplayName("상대 경로인 CLAUDE_CONFIG_DIR 은 쓰지 않고 기본 위치를 읽는다")
    void relativeClaudeConfigDirIsIgnored() {
        // when
        ToolkitScan scan = scan(Map.of("CLAUDE_CONFIG_DIR", "relative/claude"), Map.of());

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("only-default");
    }

    @Test
    @DisplayName("설정한 userDir 이 없으면 경고 하나를 싣고 기본 위치로 계속한다")
    void missingConfiguredUserDirWarnsAndFallsBack() {
        // when
        ToolkitScan scan = scan(Map.of(), Map.of(ClaudePaths.USER_DIR, one("/data/nowhere")));

        // then
        assertThat(pathWarnings(scan))
                .containsExactly(new PathIgnored(
                        ClaudeToolkitProvider.ID, ClaudePaths.USER_DIR, WSL, PathIgnored.Reason.MISSING));
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("only-default");
    }

    @Test
    @DisplayName("그 환경의 경로가 아닌 설정(WSL 에 Windows 경로)은 경고 하나를 싣고 기본 위치로 계속한다")
    void foreignConfiguredPathWarnsAndFallsBack() {
        // when
        ToolkitScan scan = scan(Map.of(), Map.of(ClaudePaths.USER_DIR, one("D:\\cfg\\claude")));

        // then
        assertThat(pathWarnings(scan))
                .containsExactly(new PathIgnored(
                        ClaudeToolkitProvider.ID, ClaudePaths.USER_DIR, WSL, PathIgnored.Reason.INVALID));
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("only-default");
    }

    @Test
    @DisplayName("projectDirName 을 바꾸면 PROJECT 범위는 그 이름의 폴더를 읽고 .claude 는 읽지 않는다")
    void projectDirName() throws IOException {
        // given
        skill(projectDir.resolve(".claude-team"), "team");
        skill(projectDir.resolve(".claude"), "plain");

        // when
        ToolkitScan scan = scan(Map.of(), Map.of(ClaudePaths.PROJECT_DIR_NAME, one(".claude-team")));

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.PROJECT)).containsExactly("team");
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.PROJECT, "team").source())
                .isEqualTo(new SourceRef(path(WSL, "/home/dev/app/.claude-team/skills/team/SKILL.md")));
    }

    @Test
    @DisplayName("extraProjectDirs 의 폴더도 PROJECT 범위로 읽고, 없는 폴더는 경고 하나다")
    void extraProjectDirs() throws IOException {
        // given
        skill(tmp.resolve("shared").resolve("team-claude"), "shared");
        skill(projectDir.resolve(".claude"), "plain");
        PathSetting extra = new PathSetting.Multiple(List.of("/shared/team-claude", "/shared/missing"));

        // when
        ToolkitScan scan = scan(Map.of(), Map.of(ClaudePaths.EXTRA_PROJECT_DIRS, extra));

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.PROJECT)).containsExactly("plain", "shared");
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.PROJECT, "shared").source())
                .isEqualTo(new SourceRef(path(WSL, "/shared/team-claude/skills/shared/SKILL.md")));
        assertThat(pathWarnings(scan))
                .containsExactly(new PathIgnored(
                        ClaudeToolkitProvider.ID, ClaudePaths.EXTRA_PROJECT_DIRS, WSL, PathIgnored.Reason.MISSING));
    }

    @Test
    @DisplayName("managedDir 을 옮기면 그 폴더의 CLAUDE.md 가 MANAGED 메모리다")
    void managedDir() throws IOException {
        // given
        Path policy = Files.createDirectories(tmp.resolve("opt").resolve("policy"));
        Files.writeString(policy.resolve("CLAUDE.md"), "# Synthetic policy\n", StandardCharsets.UTF_8);

        // when
        ToolkitScan scan = scan(Map.of(), Map.of(ClaudePaths.MANAGED_DIR, one("/opt/policy")));

        // then
        assertThat(item(scan, ToolkitKind.MEMORY, ToolkitScope.MANAGED, "CLAUDE.md")
                        .source())
                .isEqualTo(new SourceRef(path(WSL, "/opt/policy/CLAUDE.md")));
    }

    @Test
    @DisplayName("설정한 폴더가 생기면 지문이 바뀐다 — 다음 조회가 다시 읽는다")
    void stampChangesWhenConfiguredDirAppears() throws IOException {
        // given
        Map<String, PathSetting> paths = Map.of(ClaudePaths.USER_DIR, one("/data/later"));
        ToolkitQuery query = new ToolkitQuery(PROJECT, Optional.of(HOME), Map.of(), paths, fixture.hostFunction());
        var before = new ClaudeToolkitProvider().stamp(query);

        // when
        skill(dataDir.resolve("later"), "late");
        var after = new ClaudeToolkitProvider().stamp(query);

        // then
        assertThat(after).isNotEqualTo(before);
        assertThat(names(scan(Map.of(), paths), ToolkitKind.SKILL, ToolkitScope.USER))
                .containsExactly("late");
    }

    // ---- 대화 기록 ----

    private ConversationScan conversations(Map<String, String> variables, Map<String, PathSetting> paths) {
        return new ClaudeProjectsImporter()
                .scan(new ConversationQuery(WSL, HOME, variables, paths, fixture.hostFunction()))
                .value()
                .orElseThrow();
    }

    private void transcript(Path projects, String cwd) {
        new ClaudeHome(projects.getParent().getParent())
                .conversation(
                        "-proj",
                        "11111111-1111-4111-8111-111111111111.jsonl",
                        Instant.parse("2026-11-01T10:00:00Z"),
                        ClaudeHome.user(cwd, "synthetic"));
    }

    @Test
    @DisplayName("대화 가져오기도 설정 userDir 의 projects 를 읽는다")
    void conversationsFromConfiguredUserDir() {
        // given — ClaudeHome 은 <홈>/.claude/projects 에 쓴다: /data 를 홈처럼 쓴다
        transcript(dataDir.resolve(".claude").resolve("projects"), "/home/dev/app");

        // when
        ConversationScan scan = conversations(Map.of(), Map.of(ClaudePaths.USER_DIR, one(MOVED)));

        // then
        assertThat(scan.conversations()).extracting(PastConversation::cwd).containsExactly(PROJECT);
    }

    @Test
    @DisplayName("대화 가져오기도 CLAUDE_CONFIG_DIR 의 projects 를 읽는다")
    void conversationsFromClaudeConfigDir() {
        // given
        transcript(dataDir.resolve(".claude").resolve("projects"), "/home/dev/app");

        // when
        ConversationScan scan = conversations(Map.of("CLAUDE_CONFIG_DIR", MOVED), Map.of());

        // then
        assertThat(scan.conversations()).extracting(PastConversation::cwd).containsExactly(PROJECT);
    }

    @Test
    @DisplayName("설정이 없으면 대화 가져오기는 지금처럼 <홈>/.claude/projects 를 읽는다")
    void conversationsFromDefaultHome() {
        // given
        transcript(homeDir.resolve(".claude").resolve("projects"), "/home/dev/app");

        // when
        ConversationScan scan = conversations(Map.of(), Map.of());

        // then
        assertThat(scan.conversations()).extracting(PastConversation::cwd).containsExactly(PROJECT);
    }
}
