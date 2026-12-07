package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.ClaudeFixture.path;
import static tanager.adapter.toolkit.claude.Scans.item;
import static tanager.adapter.toolkit.claude.Scans.names;
import static tanager.adapter.toolkit.claude.Scans.ok;
import static tanager.adapter.toolkit.claude.Scans.plain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ScanStamp;
import tanager.application.port.out.ToolkitQuery;
import tanager.application.port.out.ToolkitScan;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.AttributeValue;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitOrigin;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitWarning;

/**
 * 플러그인(#389) — 마켓플레이스에서 설치한 것({@code plugins/installed_plugins.json} + {@code plugins/cache/<마켓>/<플러그인>/<버전>/}),
 * 스킬 폴더 플러그인({@code skills/<폴더>/.claude-plugin/plugin.json}, {@code @skills-dir}), 계정에서 받은 것({@code
 * plugins/synced/<버킷>/<폴더>/}, {@code @synced}). Claude Code 문서 plugins/loading · plugins-reference · settings-reference
 * {@code enabledPlugins}(2026-12-05 확인)를 따른다. 이름 · 내용은 모두 합성이다.
 */
class ClaudePluginsTest {

    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("Ubuntu");
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final WorkspacePath HOME = path(WSL, "/home/dev");
    private static final WorkspacePath PROJECT = path(WSL, "/srv/work/app");
    private static final String BUCKET = "00000000-0000-4000-8000-00000000000a_00000000-0000-4000-8000-00000000000b";

    @TempDir
    Path tmp;

    private Path homeDir;
    private Path projectDir;
    private ClaudeFixture fixture;

    @BeforeEach
    void setUp() throws IOException {
        homeDir = Files.createDirectories(tmp.resolve("home"));
        Path srvDir = Files.createDirectories(tmp.resolve("srv"));
        projectDir = Files.createDirectories(srvDir.resolve("work").resolve("app"));
        fixture = new ClaudeFixture().mount(HOME, homeDir).mount(path(WSL, "/srv"), srvDir);
    }

    // ---- 픽스처 ----

    private Path claude() {
        return homeDir.resolve(".claude");
    }

    private Path plugins() {
        return claude().resolve("plugins");
    }

    private Path cache(String marketplace, String plugin, String version) {
        return plugins().resolve("cache").resolve(marketplace).resolve(plugin).resolve(version);
    }

    private ToolkitQuery query() {
        return new ToolkitQuery(PROJECT, Optional.of(HOME), fixture.hostFunction());
    }

    private ToolkitScan scan() {
        return ok(new ClaudeToolkitProvider().scan(query()));
    }

    private static Path write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    /** 사용자 범위로 설치한 마켓플레이스 플러그인 기록(installed_plugins.json 버전 2 모양). */
    private void installedUser(String id, String installPath, String version) throws IOException {
        write(plugins().resolve("installed_plugins.json"), """
                {"version": 2, "plugins": {"%s": [
                  {"scope": "user", "installPath": "%s", "version": "%s",
                   "installedAt": "2026-12-01T00:00:00.000Z", "lastUpdated": "2026-12-01T00:00:00.000Z"}
                ]}}
                """.formatted(id, installPath, version));
    }

    private void userSettings(String json) throws IOException {
        write(claude().resolve("settings.json"), json);
    }

    /** 표준 모양의 플러그인 하나 — 스킬 s · 커맨드 c · 서브에이전트 a · 훅 · MCP 서버 srv(env 비밀값 포함). */
    private static void fullPlugin(Path root, String manifestName) throws IOException {
        write(
                root.resolve(".claude-plugin/plugin.json"),
                "{\"name\": \"" + manifestName + "\", \"version\": \"1.0.0\"}");
        write(root.resolve("skills/s/SKILL.md"), "---\nname: s\ndescription: plugin skill\n---\n");
        write(root.resolve("commands/c.md"), "---\ndescription: plugin command\n---\n");
        write(root.resolve("agents/a.md"), "---\nname: a\ndescription: plugin agent\nmodel: sonnet\n---\n");
        write(
                root.resolve("hooks/hooks.json"),
                "{\"hooks\": {\"PostToolUse\": [{\"matcher\": \"Edit\", \"hooks\": [{\"type\": \"command\","
                        + " \"command\": \"${CLAUDE_PLUGIN_ROOT}/fmt.sh\"}]}]}}");
        write(
                root.resolve(".mcp.json"),
                "{\"mcpServers\": {\"srv\": {\"command\": \"node\", \"args\": [\"server.js\"],"
                        + " \"env\": {\"API_TOKEN\": \"synthetic-secret-value\"}}}}");
    }

    private static List<ToolkitItem> withOrigin(ToolkitScan scan, ToolkitOrigin origin) {
        return scan.items().stream().filter(i -> i.origin().equals(origin)).toList();
    }

    // ---- 마켓플레이스 플러그인 ----

    @Test
    @DisplayName("켜진 플러그인 P 의 스킬 · 커맨드 · 서브에이전트 · 훅 · MCP 가 각 종류 아래 P: 이름 공간과 플러그인 출처로 보인다")
    void enabledMarketplacePlugin() throws IOException {
        // given
        Path root = cache("acme", "formatter", "1.0.0");
        fullPlugin(root, "formatter");
        installedUser("formatter@acme", "/home/dev/.claude/plugins/cache/acme/formatter/1.0.0", "1.0.0");
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": true}}");

        // when
        ToolkitScan scan = scan();

        // then
        ToolkitOrigin on = new ToolkitOrigin.Plugin("formatter@acme", true);
        ToolkitItem skill = item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "formatter:s");
        assertThat(skill.origin()).isEqualTo(on);
        assertThat(skill.description()).contains("plugin skill");
        assertThat(skill.source())
                .isEqualTo(new SourceRef(
                        path(WSL, "/home/dev/.claude/plugins/cache/acme/formatter/1.0.0/skills/s/SKILL.md")));
        assertThat(item(scan, ToolkitKind.COMMAND, ToolkitScope.USER, "formatter:c")
                        .origin())
                .isEqualTo(on);
        ToolkitItem agent = item(scan, ToolkitKind.SUBAGENT, ToolkitScope.USER, "formatter:a");
        assertThat(agent.origin()).isEqualTo(on);
        assertThat(agent.attributes()).contains(plain("model", "sonnet"));
        assertThat(item(scan, ToolkitKind.HOOK, ToolkitScope.USER, "PostToolUse · Edit")
                        .origin())
                .isEqualTo(on);
        ToolkitItem server = item(scan, ToolkitKind.MCP_SERVER, ToolkitScope.USER, "plugin:formatter:srv");
        assertThat(server.origin()).isEqualTo(on);
        assertThat(server.attributes()).contains(new Attribute("env.API_TOKEN", new AttributeValue.Masked()));
        assertThat(server.toString()).doesNotContain("synthetic-secret-value");
        assertThat(withOrigin(scan, on)).hasSize(5).noneMatch(ToolkitItem::shadowed);
        assertThat(scan.warnings()).isEmpty();
    }

    @Test
    @DisplayName("꺼진 플러그인 Q 의 항목은 꺼짐 출처로 구분되고 가려짐에 끼지 않는다")
    void disabledMarketplacePlugin() throws IOException {
        // given
        fullPlugin(cache("acme", "quiet", "2.0.0"), "quiet");
        installedUser("quiet@acme", "/home/dev/.claude/plugins/cache/acme/quiet/2.0.0", "2.0.0");
        userSettings("{\"enabledPlugins\": {\"quiet@acme\": false}}");

        // when
        ToolkitScan scan = scan();

        // then
        List<ToolkitItem> items = withOrigin(scan, new ToolkitOrigin.Plugin("quiet@acme", false));
        assertThat(items).hasSize(5).noneMatch(ToolkitItem::shadowed);
        assertThat(items).noneMatch(i -> i.origin().available());
    }

    @Test
    @DisplayName("enabledPlugins 에 없는 마켓플레이스 플러그인은 꺼져 있다")
    void marketplacePluginWithoutEntryIsOff() throws IOException {
        // given
        fullPlugin(cache("acme", "quiet", "2.0.0"), "quiet");
        installedUser("quiet@acme", "/home/dev/.claude/plugins/cache/acme/quiet/2.0.0", "2.0.0");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "quiet:s").origin())
                .isEqualTo(new ToolkitOrigin.Plugin("quiet@acme", false));
    }

    @Test
    @DisplayName("켜짐은 사용자 < 프로젝트 < 로컬 < 관리형 순으로 키마다 덮어쓴다")
    void enabledPrecedence() throws IOException {
        // given — 사용자가 끄고 프로젝트가 켠다(로컬은 말하지 않는다)
        fullPlugin(cache("acme", "formatter", "1.0.0"), "formatter");
        installedUser("formatter@acme", "/home/dev/.claude/plugins/cache/acme/formatter/1.0.0", "1.0.0");
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": false}}");
        write(projectDir.resolve(".claude/settings.json"), "{\"enabledPlugins\": {\"formatter@acme\": true}}");
        write(projectDir.resolve(".claude/settings.local.json"), "{\"enabledPlugins\": {\"other@acme\": false}}");

        // when
        ToolkitOrigin byProject = item(scan(), ToolkitKind.SKILL, ToolkitScope.USER, "formatter:s")
                .origin();

        // then
        assertThat(byProject.available()).isTrue();

        // given — 로컬이 다시 끈다
        write(projectDir.resolve(".claude/settings.local.json"), "{\"enabledPlugins\": {\"formatter@acme\": false}}");
        assertThat(item(scan(), ToolkitKind.SKILL, ToolkitScope.USER, "formatter:s")
                        .origin()
                        .available())
                .isFalse();
    }

    @Test
    @DisplayName("관리형 설정의 enabledPlugins 는 다른 모든 설정보다 앞선다")
    void managedEnabledWins() throws IOException {
        // given
        Path managed = Files.createDirectories(tmp.resolve("etc"));
        fixture.mount(path(WSL, "/etc/claude-code"), managed);
        fullPlugin(cache("acme", "formatter", "1.0.0"), "formatter");
        installedUser("formatter@acme", "/home/dev/.claude/plugins/cache/acme/formatter/1.0.0", "1.0.0");
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": true}}");
        write(managed.resolve("managed-settings.json"), "{\"enabledPlugins\": {\"formatter@acme\": false}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "formatter:s")
                        .origin()
                        .available())
                .isFalse();
    }

    @Test
    @DisplayName("다른 폴더에 설치한 플러그인은 보이지 않고, 이 폴더에 프로젝트 · 로컬 범위로 설치한 것은 그 범위(Local 그룹)로 보인다")
    void projectScopedInstall() throws IOException {
        // given
        fullPlugin(cache("acme", "here", "1"), "here");
        fullPlugin(cache("acme", "mine", "1"), "mine");
        fullPlugin(cache("acme", "there", "1"), "there");
        write(plugins().resolve("installed_plugins.json"), """
                {"version": 2, "plugins": {
                  "here@acme": [{"scope": "project", "projectPath": "/srv/work/app",
                                 "installPath": "/home/dev/.claude/plugins/cache/acme/here/1", "version": "1"}],
                  "mine@acme": [{"scope": "local", "projectPath": "/srv/work/app",
                                 "installPath": "/home/dev/.claude/plugins/cache/acme/mine/1", "version": "1"}],
                  "there@acme": [{"scope": "local", "projectPath": "/srv/work/other",
                                  "installPath": "/home/dev/.claude/plugins/cache/acme/there/1", "version": "1"}]
                }}
                """);
        userSettings("{\"enabledPlugins\": {\"here@acme\": true, \"mine@acme\": true, \"there@acme\": true}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).isEmpty();
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.PROJECT)).containsExactly("here:s");
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.LOCAL)).containsExactly("mine:s");
        assertThat(names(scan, ToolkitKind.MCP_SERVER, ToolkitScope.LOCAL)).containsExactly("plugin:mine:srv");
    }

    @Test
    @DisplayName("installPath 가 플러그인 폴더 밖(다른 컴퓨터의 공유 폴더)이면 따라가지 않고 캐시 폴더만 본다")
    void installPathOutsidePluginsRootIsNotFollowed() throws IOException {
        // given — Windows 홈. 남이 고친 기록이 \\evil\share 를 가리킨다
        WorkspacePath home = path(WINDOWS, "C:\\Users\\dev");
        Path winHome = Files.createDirectories(tmp.resolve("win"));
        Path evil = Files.createDirectories(tmp.resolve("evil"));
        fullPlugin(evil.resolve("formatter"), "formatter");
        Path winPlugins = winHome.resolve(".claude").resolve("plugins");
        write(
                winPlugins.resolve("installed_plugins.json"),
                "{\"version\": 2, \"plugins\": {\"formatter@acme\": [{\"scope\": \"user\","
                        + " \"installPath\": \"\\\\\\\\evil\\\\share\\\\formatter\", \"version\": \"1.0.0\"}]}}");
        write(winHome.resolve(".claude/settings.json"), "{\"enabledPlugins\": {\"formatter@acme\": true}}");
        ClaudeFixture windows = new ClaudeFixture().mount(home, winHome).mount(path(WINDOWS, "\\\\evil\\share"), evil);
        List<Path> opened = new CopyOnWriteArrayList<>();
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider(file -> {
            opened.add(file);
            return Files.newInputStream(file);
        });
        ToolkitQuery query = new ToolkitQuery(home, Optional.of(home), windows.hostFunction());

        // when — 캐시 폴더가 없으면 아무것도 없다
        ToolkitScan none = ok(provider.scan(query));
        // 캐시 폴더가 생기면 그것을 읽는다
        fullPlugin(winPlugins.resolve("cache/acme/formatter/1.0.0"), "formatter");
        ToolkitScan cached = ok(provider.scan(query));

        // then
        assertThat(none.items()).noneMatch(i -> i.origin() instanceof ToolkitOrigin.Plugin);
        assertThat(item(cached, ToolkitKind.SKILL, ToolkitScope.USER, "formatter:s")
                        .source())
                .isEqualTo(new SourceRef(path(
                        WINDOWS,
                        "C:\\Users\\dev\\.claude\\plugins\\cache\\acme\\formatter\\1.0.0\\skills\\s\\SKILL.md")));
        assertThat(opened).noneMatch(file -> file.startsWith(evil));
        assertThat(none.stamp().orElseThrow().inputs().keySet()).noneMatch(file -> file.startsWith(evil));
    }

    @Test
    @DisplayName("플러그인 .mcp.json 이 mcpServers 없이 서버 맵 그대로여도 서버를 읽는다")
    void bareMcpMap() throws IOException {
        // given
        Path root = cache("acme", "gitlab", "1");
        write(root.resolve(".claude-plugin/plugin.json"), "{\"name\": \"gitlab\"}");
        write(root.resolve(".mcp.json"), "{\"gitlab\": {\"type\": \"http\", \"url\": \"https://example.test/mcp\"}}");
        installedUser("gitlab@acme", "/home/dev/.claude/plugins/cache/acme/gitlab/1", "1");
        userSettings("{\"enabledPlugins\": {\"gitlab@acme\": true}}");

        // when
        ToolkitScan scan = scan();

        // then
        ToolkitItem server = item(scan, ToolkitKind.MCP_SERVER, ToolkitScope.USER, "plugin:gitlab:gitlab");
        assertThat(server.attributes()).contains(plain("type", "http"));
    }

    @Test
    @DisplayName("installed_plugins.json 형식이 틀리면 형식 경고를 싣고 나머지는 그대로 읽는다")
    void malformedInstalledPlugins() throws IOException {
        // given
        write(plugins().resolve("installed_plugins.json"), "{\"plugins\": [");
        write(claude().resolve("skills/tdd/SKILL.md"), "---\nname: tdd\n---\n");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactly("tdd");
        assertThat(scan.warnings())
                .singleElement()
                .isInstanceOfSatisfying(
                        ToolkitWarning.Malformed.class,
                        w -> assertThat(w.source())
                                .isEqualTo(
                                        new SourceRef(path(WSL, "/home/dev/.claude/plugins/installed_plugins.json"))));
    }

    // ---- 스킬 폴더 플러그인 · 계정 플러그인 ----

    @Test
    @DisplayName(
            "~/.claude/skills/<폴더>/.claude-plugin/plugin.json 은 @skills-dir 플러그인으로 기본 켜짐, defaultEnabled=false 면 꺼짐")
    void skillsDirPlugins() throws IOException {
        // given
        fullPlugin(claude().resolve("skills/kit"), "kit");
        fullPlugin(claude().resolve("skills/lazy"), "lazy");
        write(
                claude().resolve("skills/lazy/.claude-plugin/plugin.json"),
                "{\"name\": \"lazy\", \"defaultEnabled\": false}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "kit:s").origin())
                .isEqualTo(new ToolkitOrigin.Plugin("kit@skills-dir", true));
        assertThat(item(scan, ToolkitKind.SUBAGENT, ToolkitScope.USER, "lazy:a").origin())
                .isEqualTo(new ToolkitOrigin.Plugin("lazy@skills-dir", false));
    }

    @Test
    @DisplayName("계정에서 받은 플러그인 plugins/synced/<버킷>/<폴더>/ 는 <이름>@synced 로 켜져 있고, 설정에서 false 면 꺼진다")
    void syncedPlugins() throws IOException {
        // given
        fullPlugin(plugins().resolve("synced").resolve(BUCKET).resolve("team-kit"), "team-kit");
        fullPlugin(plugins().resolve("synced").resolve(BUCKET).resolve("muted"), "muted");
        userSettings("{\"enabledPlugins\": {\"muted@synced\": false}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "team-kit:s")
                        .origin())
                .isEqualTo(new ToolkitOrigin.Plugin("team-kit@synced", true));
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "muted:s").origin())
                .isEqualTo(new ToolkitOrigin.Plugin("muted@synced", false));
    }

    @Test
    @DisplayName("syncClaudeAiPlugins=false 면 계정에서 받은 플러그인을 보이지 않는다")
    void syncedPluginsTurnedOff() throws IOException {
        // given
        fullPlugin(plugins().resolve("synced").resolve(BUCKET).resolve("team-kit"), "team-kit");
        userSettings("{\"syncClaudeAiPlugins\": false}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(scan.items()).noneMatch(i -> i.origin() instanceof ToolkitOrigin.Plugin);
    }

    @Test
    @DisplayName("켜진 플러그인끼리 이름이 같으면 마켓플레이스 > 스킬 폴더 > 계정 순으로 하나만 읽는다")
    void sameNamePluginsLoadOnce() throws IOException {
        // given
        fullPlugin(cache("acme", "kit", "1"), "kit");
        installedUser("kit@acme", "/home/dev/.claude/plugins/cache/acme/kit/1", "1");
        userSettings("{\"enabledPlugins\": {\"kit@acme\": true}}");
        fullPlugin(claude().resolve("skills/kit"), "kit");
        fullPlugin(plugins().resolve("synced").resolve(BUCKET).resolve("kit"), "kit");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "kit:s").origin())
                .isEqualTo(new ToolkitOrigin.Plugin("kit@acme", true));
    }

    @Test
    @DisplayName("플러그인이 있어도 아무것도 바꾸지 않으면 stamp 가 scan 의 지문과 같고, 플러그인 파일이나 켜짐이 바뀌면 달라진다")
    void stamp() throws IOException {
        // given
        fullPlugin(cache("acme", "formatter", "1.0.0"), "formatter");
        installedUser("formatter@acme", "/home/dev/.claude/plugins/cache/acme/formatter/1.0.0", "1.0.0");
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": true}}");
        fullPlugin(claude().resolve("skills/kit"), "kit");
        fullPlugin(plugins().resolve("synced").resolve(BUCKET).resolve("team-kit"), "team-kit");
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider();
        ScanStamp scanned = ok(provider.scan(query())).stamp().orElseThrow();

        // when
        Optional<ScanStamp> same = provider.stamp(query());
        write(cache("acme", "formatter", "1.0.0").resolve("skills/t/SKILL.md"), "---\nname: t\n---\n");
        Optional<ScanStamp> changed = provider.stamp(query());
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": false}}");
        Optional<ScanStamp> toggled = provider.stamp(query());

        // then
        assertThat(same).contains(scanned);
        assertThat(changed).isPresent().get().isNotEqualTo(scanned);
        assertThat(toggled).isPresent().get().isNotEqualTo(changed.orElseThrow());
    }

    @Test
    @DisplayName("플러그인 폴더가 없으면 플러그인 항목도 경고도 없다")
    void noPlugins() {
        // when
        ToolkitScan scan = scan();

        // then
        assertThat(scan.items()).isEmpty();
        assertThat(scan.warnings()).isEmpty();
    }

    // ---- 리뷰 보강 ----

    @Test
    @DisplayName("프로젝트가 홈이어도 스킬 폴더 플러그인은 한 번만 읽어 꺼진 플러그인의 훅 · MCP 가 겹치지 않는다")
    void projectIsHomeReadsSkillsDirOnce() throws IOException {
        // given
        fullPlugin(claude().resolve("skills/lazy"), "lazy");
        write(
                claude().resolve("skills/lazy/.claude-plugin/plugin.json"),
                "{\"name\": \"lazy\", \"defaultEnabled\": false}");
        ToolkitQuery atHome = new ToolkitQuery(HOME, Optional.of(HOME), fixture.hostFunction());

        // when
        ToolkitScan scan = ok(new ClaudeToolkitProvider().scan(atHome));

        // then
        assertThat(withOrigin(scan, new ToolkitOrigin.Plugin("lazy@skills-dir", false)))
                .hasSize(5);
    }

    @Test
    @DisplayName("프로젝트의 .claude/skills/<폴더>/.claude-plugin 은 @skills-dir 플러그인으로 이 프로젝트 범위(Local 그룹)에 보인다")
    void projectSkillsDirPlugin() throws IOException {
        // given
        fullPlugin(projectDir.resolve(".claude/skills/pk"), "pk");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).isEmpty();
        assertThat(item(scan, ToolkitKind.SUBAGENT, ToolkitScope.PROJECT, "pk:a"))
                .isNotNull();
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.PROJECT, "pk:s").origin())
                .isEqualTo(new ToolkitOrigin.Plugin("pk@skills-dir", true));
    }

    @Test
    @DisplayName("plugin.json 의 mcpServers 가 .mcp.json 의 같은 이름 서버보다 나중에 읽혀 이긴다")
    void manifestServersOverrideMcpJson() throws IOException {
        // given
        Path root = cache("acme", "formatter", "1.0.0");
        fullPlugin(root, "formatter");
        write(
                root.resolve(".claude-plugin/plugin.json"),
                "{\"name\": \"formatter\", \"mcpServers\": {\"srv\": {\"type\": \"http\","
                        + " \"url\": \"https://example.test/mcp\"}}}");
        installedUser("formatter@acme", "/home/dev/.claude/plugins/cache/acme/formatter/1.0.0", "1.0.0");
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": true}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.MCP_SERVER, ToolkitScope.USER)).containsExactly("plugin:formatter:srv");
        assertThat(item(scan, ToolkitKind.MCP_SERVER, ToolkitScope.USER, "plugin:formatter:srv")
                        .attributes())
                .contains(plain("type", "http"));
    }

    @Test
    @DisplayName("managed-mcp.json 이 있으면 켜진 플러그인의 MCP 는 막히고 꺼진 플러그인의 MCP 는 꺼짐 그대로 둔다")
    void managedMcpBlocksOnlyAvailablePluginServers() throws IOException {
        // given
        Path managed = Files.createDirectories(tmp.resolve("etc"));
        fixture.mount(path(WSL, "/etc/claude-code"), managed);
        write(managed.resolve("managed-mcp.json"), "{\"mcpServers\": {\"db\": {\"command\": \"db\"}}}");
        fullPlugin(cache("acme", "on", "1"), "on");
        fullPlugin(cache("acme", "off", "1"), "off");
        write(plugins().resolve("installed_plugins.json"), """
                {"version": 2, "plugins": {
                  "on@acme": [{"scope": "user", "installPath": "/home/dev/.claude/plugins/cache/acme/on/1", "version": "1"}],
                  "off@acme": [{"scope": "user", "installPath": "/home/dev/.claude/plugins/cache/acme/off/1", "version": "1"}]
                }}
                """);
        userSettings("{\"enabledPlugins\": {\"on@acme\": true, \"off@acme\": false}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(item(scan, ToolkitKind.MCP_SERVER, ToolkitScope.USER, "plugin:on:srv")
                        .shadowed())
                .isTrue();
        assertThat(item(scan, ToolkitKind.MCP_SERVER, ToolkitScope.USER, "plugin:off:srv")
                        .shadowed())
                .isFalse();
    }

    @Test
    @DisplayName("프로젝트 .claude/settings.json 의 syncClaudeAiPlugins 는 무시한다(사용자 · 로컬 · 관리형만 정한다)")
    void projectSyncSettingIsIgnored() throws IOException {
        // given
        fullPlugin(plugins().resolve("synced").resolve(BUCKET).resolve("team-kit"), "team-kit");
        write(projectDir.resolve(".claude/settings.json"), "{\"syncClaudeAiPlugins\": false}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "team-kit:s")
                        .origin())
                .isEqualTo(new ToolkitOrigin.Plugin("team-kit@synced", true));
    }

    @Test
    @DisplayName("installPath 에 .. 이 있어 플러그인 폴더 밖으로 나가면 따라가지 않는다")
    void installPathWithDotDotIsNotFollowed() throws IOException {
        // given — 홈 아래 다른 폴더에 같은 모양의 플러그인을 둔다
        fullPlugin(homeDir.resolve("elsewhere"), "formatter");
        installedUser("formatter@acme", "/home/dev/.claude/plugins/../../elsewhere", "1.0.0");
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": true}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(scan.items()).noneMatch(i -> i.origin() instanceof ToolkitOrigin.Plugin);
    }

    @Test
    @DisplayName("syncClaudeAi* 는 어느 설정이든 false 가 있으면 끈다 — 사용자 false 는 관리형 true 보다도 이긴다")
    void syncFalseWinsOverManagedTrue() throws IOException {
        // given
        Path managed = Files.createDirectories(tmp.resolve("etc"));
        fixture.mount(path(WSL, "/etc/claude-code"), managed);
        write(claude().resolve("skills/synced").resolve(BUCKET).resolve("pdf/SKILL.md"), "---\nname: pdf\n---\n");
        fullPlugin(plugins().resolve("synced").resolve(BUCKET).resolve("team-kit"), "team-kit");
        userSettings("{\"syncClaudeAiSkills\": false, \"syncClaudeAiPlugins\": false}");
        write(
                managed.resolve("managed-settings.json"),
                "{\"syncClaudeAiSkills\": true, \"syncClaudeAiPlugins\": true}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(scan.items()).noneMatch(i -> i.origin() instanceof ToolkitOrigin.Account);
        assertThat(scan.items()).noneMatch(i -> i.origin() instanceof ToolkitOrigin.Plugin);
    }

    @Test
    @DisplayName("기록의 이름 · 마켓 · 버전에 Windows 예약 문자(* ? < > | 등)가 있어도 공급자는 실패하지 않고 나머지 플러그인 · Claude 항목은 그대로 보인다")
    void windowsReservedCharactersInRecordsDoNotFailTheProvider() throws IOException {
        // given — 기록에만 예약 문자를 둔다(Windows 에서는 그런 폴더를 만들 수 없다). 정상 플러그인 하나를 곁에 둔다
        fullPlugin(cache("acme", "formatter", "1.0.0"), "formatter");
        write(plugins().resolve("installed_plugins.json"), """
                {"version": 2, "plugins": {
                  "fmt@acme": [{"scope": "user", "version": "1.0*"}],
                  "f?x@acme": [{"scope": "user", "version": "1"}],
                  "lint@ac<me": [{"scope": "user", "version": "1"}],
                  "formatter@acme": [{"scope": "user", "version": "1.0.0"}]
                }}
                """);
        userSettings("{\"enabledPlugins\": {\"fmt@acme\": true, \"f?x@acme\": true, \"lint@ac<me\": true,"
                + " \"formatter@acme\": true}}");
        fullPlugin(claude().resolve("skills/pipe"), "pi|pe");
        write(claude().resolve("skills/tdd/SKILL.md"), "---\nname: tdd\n---\n");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.SKILL, ToolkitScope.USER)).containsExactlyInAnyOrder("tdd", "formatter:s");
        assertThat(scan.items())
                .filteredOn(i -> i.origin() instanceof ToolkitOrigin.Plugin)
                .allMatch(i -> i.origin().equals(new ToolkitOrigin.Plugin("formatter@acme", true)));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // 예약 문자가 든 폴더는 Windows 에서 만들 수 없다
    @DisplayName("폴더가 실제로 있어도 이름 · 마켓 · 버전에 Windows 예약 문자가 있는 플러그인은 읽지 않는다 — 어느 OS 에서든 같은 결과")
    void windowsReservedCharactersAreSkippedEvenIfFoldersExist() throws IOException {
        // given — Linux 에서는 만들 수 있는 폴더 이름
        fullPlugin(cache("acme", "fmt", "1.0*"), "fmt");
        fullPlugin(cache("acme", "f?x", "1"), "f?x");
        fullPlugin(cache("ac<me", "lint", "1"), "lint");
        write(plugins().resolve("installed_plugins.json"), """
                {"version": 2, "plugins": {
                  "fmt@acme": [{"scope": "user", "version": "1.0*"}],
                  "f?x@acme": [{"scope": "user", "version": "1"}],
                  "lint@ac<me": [{"scope": "user", "version": "1"}]
                }}
                """);
        userSettings("{\"enabledPlugins\": {\"fmt@acme\": true, \"f?x@acme\": true, \"lint@ac<me\": true}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(scan.items()).noneMatch(i -> i.origin() instanceof ToolkitOrigin.Plugin);
    }

    @Test
    @DisplayName("플러그인 훅 명령의 Authorization: Bearer 토큰은 가린다")
    void pluginHookBearerTokenIsMasked() throws IOException {
        // given
        Path root = cache("acme", "formatter", "1.0.0");
        fullPlugin(root, "formatter");
        write(
                root.resolve("hooks/hooks.json"),
                "{\"hooks\": {\"Stop\": [{\"hooks\": [{\"type\": \"command\","
                        + " \"command\": \"curl -H 'Authorization: Bearer S3CR3T-9' https://example.test\"}]}]}}");
        installedUser("formatter@acme", "/home/dev/.claude/plugins/cache/acme/formatter/1.0.0", "1.0.0");
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": true}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(scan.items()).filteredOn(i -> i.kind() == ToolkitKind.HOOK).isNotEmpty();
        assertThat(scan.items().toString()).doesNotContain("S3CR3T-9");
    }

    @Test
    @DisplayName("4 MiB 를 넘는 플러그인 .mcp.json 은 끝까지 읽지 않고 형식 경고로 남긴다")
    void oversizedPluginMcpJsonIsCapped() throws IOException {
        // given
        Path root = cache("acme", "formatter", "1.0.0");
        fullPlugin(root, "formatter");
        write(
                root.resolve(".mcp.json"),
                "{\"mcpServers\": {\"srv\": {\"command\": \"" + "x".repeat(5 * 1024 * 1024) + "\"}}}");
        installedUser("formatter@acme", "/home/dev/.claude/plugins/cache/acme/formatter/1.0.0", "1.0.0");
        userSettings("{\"enabledPlugins\": {\"formatter@acme\": true}}");

        // when
        ToolkitScan scan = scan();

        // then
        assertThat(names(scan, ToolkitKind.MCP_SERVER, ToolkitScope.USER)).isEmpty();
        assertThat(scan.warnings()).anySatisfy(w -> assertThat(w).isInstanceOf(ToolkitWarning.Malformed.class));
        assertThat(item(scan, ToolkitKind.SKILL, ToolkitScope.USER, "formatter:s"))
                .isNotNull();
    }
}
