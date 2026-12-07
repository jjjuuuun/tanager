package tanager.adapter.toolkit.claude;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitOrigin;
import tanager.domain.toolkit.ToolkitScope;

/**
 * 플러그인(#389)이 가져오는 스킬 · 커맨드 · 서브에이전트 · 훅 · MCP 서버. Claude Code 문서 plugins/loading · plugins-reference(2026-12-05
 * 확인)를 따른다. 플러그인은 셋에서 찾고, 켜진 것끼리 매니페스트 이름이 같으면 앞의 것만 읽는다(문서 "Name conflicts" — {@code --plugin-dir}
 * 는 세션마다라 알 수 없다):
 *
 * <ol>
 *   <li>마켓플레이스 — {@code <사용자 폴더>/plugins/installed_plugins.json} 의 기록 중 사용자 범위이거나 이 폴더에 설치한 것. 파일은 기록의
 *       {@code installPath} 가 {@code plugins/} 안일 때만 그곳, 아니면 {@code plugins/cache/<마켓>/<이름>/<버전>/}. 설정 {@code
 *       enabledPlugins} 가 {@code true} 여야 켜짐("A marketplace plugin with no entry at any scope stays off").
 *   <li>스킬 폴더 — {@code <사용자 폴더>/skills/<폴더>/} 다음 {@code <프로젝트>/.claude/skills/<폴더>/} 에
 *       {@code .claude-plugin/plugin.json} 이 있는 것({@code <이름>@skills-dir}). 설정이 말하지 않으면 매니페스트 {@code defaultEnabled}
 *       (기본 켜짐).
 *   <li>계정 — {@code <사용자 폴더>/plugins/synced/<버킷>/<폴더>/}({@code <이름>@synced}, 버킷은 {@link SyncedBuckets}). 기본 켜짐,
 *       {@code syncClaudeAiPlugins=false} 면 읽지 않는다.
 * </ol>
 *
 * <p>구성 요소는 표준 위치만 읽는다 — {@code skills/<이름>/SKILL.md}, {@code commands/**}{@code /*.md}, {@code agents/**}{@code
 * /*.md}, {@code hooks/hooks.json}, {@code .mcp.json} 과 매니페스트의 {@code mcpServers} 객체. 이름은 매니페스트 이름 공간을 붙인
 * {@code <플러그인>:<이름>}, MCP 서버는 {@code plugin:<플러그인>:<서버>} 다. 범위는 그 플러그인이 적용되는 곳 — 프로젝트 스킬 폴더 · 프로젝트 범위 설치는 PROJECT, 로컬 범위 설치는 LOCAL(Local 그룹), 나머지는 USER(Global) — 이고 출처는 {@link
 * ToolkitOrigin.Plugin}(꺼졌으면 쓸 수 없다고 표시). 비밀값은 기존 파서({@link McpJson} · {@link SettingsJson})가 읽는 자리에서 버린다.
 *
 * <p>길을 정하는 파일(설정 · {@code installed_plugins.json} · 매니페스트)은 {@link Collector#peek} 로 읽는다 — 지문 재기도 같은 폴더를 본다.
 * 다른 컴퓨터의 공유 폴더 등 {@code plugins/} 밖을 가리키는 기록은 따라가지 않는다. 읽기 전용이다.
 */
final class PluginReader implements ClaudeReader {

    static final String PLUGINS = "plugins";
    static final String INSTALLED = "installed_plugins.json";
    static final String CACHE = "cache";
    static final String MANIFEST_DIR = ".claude-plugin";
    static final String MANIFEST = "plugin.json";
    static final String MCP_FILE = ".mcp.json";
    static final String SKILLS_DIR_ORIGIN = "skills-dir";
    static final String SYNCED_ORIGIN = "synced";

    /** 길잡이 JSON 에서 읽는 최대 바이트. */
    static final int MAX_JSON_BYTES = 1024 * 1024;

    /** 구성 요소 JSON({@code hooks/hooks.json} · {@code .mcp.json} · 매니페스트의 {@code mcpServers})에서 읽는 최대 바이트. 넘으면 형식 오류. */
    static final int MAX_COMPONENT_BYTES = 4 * 1024 * 1024;

    /** 이름의 최대 길이(코드 포인트). 식별자 {@code 이름@마켓} 이 항목 이름 상한 안에 들게. */
    static final int MAX_NAME = 64;

    /** Windows 가 경로 이름에 쓰지 못하는 글자. 이름 · 마켓 · 버전이 그 아래 폴더 이름이 되므로 어느 OS 에서든 막는다. */
    private static final String RESERVED = "<>:\"|?*";

    private static final List<String> APPLY_EVERYWHERE = List.of("user", "managed");
    private static final List<String> APPLY_HERE = List.of("project", "local");

    /**
     * 찾은 플러그인 하나. {@code namespace} 는 구성 요소 이름 앞에 붙는 매니페스트 이름, {@code scope} 는 그 플러그인이 적용되는 범위 — 이 폴더에만
     * 적용되면 PROJECT · LOCAL, 어디서나면 USER.
     */
    private record Plugin(
            String id,
            String namespace,
            Location root,
            Optional<Location> manifest,
            boolean enabled,
            ToolkitScope scope) {}

    @Override
    public void read(ClaudeLayout layout, Collector out) {
        Optional<Location> user = layout.locations().userDir();
        if (user.isEmpty()) {
            return;
        }
        PluginSettings settings = PluginSettings.read(layout, out);
        // 계정 스킬이 플러그인보다 앞 — 같은 이름이면 계정 스킬이 이긴다(문서 skills "Names reserved for synced skills")
        AccountSkillReader.read(layout, settings, out);
        Optional<Location> plugins = user.get().child(PLUGINS);
        List<Plugin> found = new ArrayList<>();
        plugins.ifPresent(root -> found.addAll(marketplace(layout, root, settings, out)));
        user.get()
                .child("skills")
                .ifPresent(
                        dir -> found.addAll(folders(dir, SKILLS_DIR_ORIGIN, false, ToolkitScope.USER, settings, out)));
        layout.base()
                .flatMap(base -> base.child(layout.projectDirName()))
                .flatMap(dir -> dir.child("skills"))
                .ifPresent(dir ->
                        found.addAll(folders(dir, SKILLS_DIR_ORIGIN, false, ToolkitScope.PROJECT, settings, out)));
        if (settings.syncPlugins()) {
            plugins.flatMap(root -> root.child(AccountSkillReader.SYNCED))
                    .flatMap(synced -> SyncedBuckets.current(out, synced))
                    .ifPresent(bucket ->
                            found.addAll(folders(bucket, SYNCED_ORIGIN, true, ToolkitScope.USER, settings, out)));
        }
        Set<String> taken = new HashSet<>();
        Set<Location> roots = new HashSet<>();
        for (Plugin plugin : found) {
            // 프로젝트가 홈이면 ~/.claude/skills 가 두 번 잡힌다 — 같은 폴더는 한 번만 읽는다
            if (!roots.add(plugin.root())) {
                continue;
            }
            // 켜진 것만 이름을 차지한다 — 꺼진 플러그인은 다른 것을 막지 않는다(문서 "Keep a session-only plugin from loading")
            if (!plugin.enabled() || taken.add(plugin.namespace())) {
                components(plugin, out);
            }
        }
    }

    private static List<Plugin> marketplace(
            ClaudeLayout layout, Location root, PluginSettings settings, Collector out) {
        Optional<Location> file = root.child(INSTALLED);
        if (file.isEmpty()) {
            return List.of();
        }
        Optional<List<PluginJson.Install>> installs = out.peek(file.get(), MAX_JSON_BYTES, PluginJson::installed)
                .flatMap(read -> {
                    read.error().ifPresent(error -> out.malformed(file.get(), error));
                    return read.value();
                });
        List<Plugin> plugins = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (PluginJson.Install install : installs.orElse(List.of())) {
            int at = install.id().lastIndexOf('@');
            if (at < 0 || seen.contains(install.id()) || !appliesHere(install, layout)) {
                continue;
            }
            String name = install.id().substring(0, at);
            String marketplace = install.id().substring(at + 1);
            if (!isName(name) || !isName(marketplace)) {
                continue;
            }
            Optional<Location> dir = installDir(root, install, name, marketplace, out);
            if (dir.isEmpty()) {
                continue;
            }
            seen.add(install.id());
            Optional<Location> manifest = manifestFile(dir.get());
            PluginJson.Manifest read = manifest.flatMap(m -> manifest(m, out)).orElse(PluginJson.Manifest.EMPTY);
            boolean enabled = settings.enabledOf(install.id()).orElse(false);
            plugins.add(new Plugin(
                    install.id(),
                    read.name().filter(PluginReader::isName).orElse(name),
                    dir.get(),
                    manifest,
                    enabled,
                    scopeOf(install)));
        }
        return plugins;
    }

    // 사용자 · 관리형 범위는 어디서나, 프로젝트 · 로컬 범위는 그 폴더에서만(범위가 없으면 사용자)
    private static boolean appliesHere(PluginJson.Install install, ClaudeLayout layout) {
        String scope = install.scope().orElse("user");
        if (APPLY_EVERYWHERE.contains(scope)) {
            return true;
        }
        return APPLY_HERE.contains(scope)
                && install.projectPath()
                        .flatMap(raw ->
                                WorkspacePath.of(layout.project().env(), raw).value())
                        .filter(layout.project()::equals)
                        .isPresent();
    }

    // 프로젝트 범위 설치는 PROJECT, 로컬 범위는 LOCAL(둘 다 이 폴더에만 적용), 사용자 · 관리형은 USER
    private static ToolkitScope scopeOf(PluginJson.Install install) {
        return switch (install.scope().orElse("user")) {
            case "project" -> ToolkitScope.PROJECT;
            case "local" -> ToolkitScope.LOCAL;
            default -> ToolkitScope.USER;
        };
    }

    // installPath 가 plugins/ 안이면 그곳, 아니면 cache/<마켓>/<이름>/<버전>. 폴더가 있는 첫 것
    private static Optional<Location> installDir(
            Location root, PluginJson.Install install, String name, String marketplace, Collector out) {
        List<Location> candidates = new ArrayList<>();
        install.installPath()
                .flatMap(raw -> WorkspacePath.of(root.env().env(), raw).value())
                .flatMap(path -> inside(root, path))
                .ifPresent(candidates::add);
        install.version()
                .filter(PluginReader::isSegment)
                .flatMap(version -> root.child(CACHE)
                        .flatMap(cache -> cache.child(marketplace))
                        .flatMap(dir -> dir.child(name))
                        .flatMap(dir -> dir.child(version)))
                .filter(cached -> candidates.stream().noneMatch(c -> c.env().equals(cached.env())))
                .ifPresent(candidates::add);
        for (Location candidate : candidates) {
            if (out.present(candidate.host()) == Collector.Presence.DIRECTORY) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    /**
     * {@code path} 가 {@code root} 아래면 {@code root} 에서 이름을 하나씩 이어 만든 위치 — 앱이 읽을 경로가 늘 {@code root} 안이다(다른 컴퓨터의
     * 공유 폴더 · 다른 드라이브로 나가지 않는다). 아래가 아니면 empty.
     */
    static Optional<Location> inside(Location root, WorkspacePath path) {
        List<String> names = new ArrayList<>();
        Optional<WorkspacePath> current = Optional.of(path);
        while (current.isPresent() && !current.get().equals(root.env())) {
            List<String> segments = current.get().segments();
            if (segments.isEmpty()) {
                return Optional.empty();
            }
            names.addFirst(segments.getLast());
            current = current.get().parent();
        }
        if (current.isEmpty() || names.isEmpty()) {
            return Optional.empty();
        }
        Optional<Location> location = Optional.of(root);
        for (String name : names) {
            location = location.flatMap(dir -> dir.child(name));
        }
        return location;
    }

    // 폴더마다 매니페스트가 있는 것(스킬 폴더) 또는 모든 폴더(계정, 매니페스트가 없으면 폴더 이름)
    private static List<Plugin> folders(
            Location parent,
            String origin,
            boolean withoutManifest,
            ToolkitScope scope,
            PluginSettings settings,
            Collector out) {
        List<Plugin> plugins = new ArrayList<>();
        for (Location dir : out.list(parent)) {
            if (dir.name().startsWith(".")
                    || dir.name().equalsIgnoreCase(AccountSkillReader.SYNCED)
                    || !Files.isDirectory(dir.host())) {
                continue;
            }
            Optional<Location> manifest = manifestFile(dir);
            Optional<PluginJson.Manifest> read = manifest.flatMap(m -> manifest(m, out));
            Optional<String> name = read.flatMap(PluginJson.Manifest::name)
                    .or(() -> withoutManifest ? Optional.of(dir.name()) : Optional.empty())
                    .filter(PluginReader::isName);
            if (name.isEmpty()) {
                continue;
            }
            String id = name.get() + "@" + origin;
            boolean byDefault =
                    read.flatMap(PluginJson.Manifest::defaultEnabled).orElse(true);
            plugins.add(new Plugin(
                    id, name.get(), dir, manifest, settings.enabledOf(id).orElse(byDefault), scope));
        }
        return plugins;
    }

    private static Optional<Location> manifestFile(Location root) {
        return root.child(MANIFEST_DIR).flatMap(dir -> dir.child(MANIFEST));
    }

    private static Optional<PluginJson.Manifest> manifest(Location file, Collector out) {
        return out.peek(file, MAX_JSON_BYTES, PluginJson::manifest).flatMap(read -> {
            read.error().ifPresent(error -> out.malformed(file, error));
            return read.value();
        });
    }

    private static void components(Plugin plugin, Collector out) {
        ToolkitOrigin origin = new ToolkitOrigin.Plugin(plugin.id(), plugin.enabled());
        ToolkitScope scope = plugin.scope();
        String prefix = plugin.namespace() + ":";
        plugin.root().child("skills").ifPresent(skills -> {
            for (Location dir : out.list(skills)) {
                if (Files.isDirectory(dir.host()) && out.enter(dir)) {
                    dir.child("SKILL.md")
                            .ifPresent(file -> out.frontmatterOrEmpty(file)
                                    .ifPresent(fm -> emit(
                                            out,
                                            origin,
                                            ClaudeItems.item(
                                                    ToolkitKind.SKILL,
                                                    scope,
                                                    prefix + ClaudeItems.declaredName(fm, dir.name()),
                                                    fm,
                                                    file,
                                                    List.of()))));
                }
            }
        });
        plugin.root()
                .child("commands")
                .ifPresent(commands -> MarkdownTree.walk(
                        out,
                        commands,
                        (file, path) -> out.frontmatterOrEmpty(file)
                                .ifPresent(fm -> emit(
                                        out,
                                        origin,
                                        ClaudeItems.item(
                                                ToolkitKind.COMMAND,
                                                scope,
                                                prefix + String.join(":", path),
                                                fm,
                                                file,
                                                List.of("argument-hint"))))));
        plugin.root()
                .child("agents")
                .ifPresent(agents -> MarkdownTree.walk(
                        out,
                        agents,
                        (file, path) -> out.frontmatter(file)
                                .ifPresent(fm -> emit(
                                        out,
                                        origin,
                                        ClaudeItems.item(
                                                ToolkitKind.SUBAGENT,
                                                scope,
                                                prefix + ClaudeItems.declaredName(fm, String.join(":", path)),
                                                fm,
                                                file,
                                                List.of("model", "tools"))))));
        plugin.root()
                .child("hooks")
                .flatMap(dir -> dir.child("hooks.json"))
                .ifPresent(file -> hooks(file, scope, origin, out));
        servers(plugin, origin, out);
    }

    private static void hooks(Location file, ToolkitScope scope, ToolkitOrigin origin, Collector out) {
        out.read(file, in -> SettingsJson.read(new BoundedInputStream(in, MAX_COMPONENT_BYTES)))
                .ifPresent(read -> {
                    read.error().ifPresent(error -> out.malformed(file, error));
                    read.value().ifPresent(settings -> {
                        for (SettingsJson.Entry hook : settings.hooks()) {
                            emit(
                                    out,
                                    origin,
                                    ClaudeItems.item(
                                            ToolkitKind.HOOK,
                                            scope,
                                            hook.name(),
                                            Optional.empty(),
                                            file,
                                            hook.attributes()));
                        }
                    });
                });
    }

    /** 서버와 그 정의가 있는 파일. */
    private record Server(McpServer server, Location file) {}

    // .mcp.json 다음 매니페스트의 mcpServers — 같은 이름은 뒤의 것이 이긴다(문서 plugins-reference "mcpServers")
    private static void servers(Plugin plugin, ToolkitOrigin origin, Collector out) {
        Map<String, Server> byName = new LinkedHashMap<>();
        plugin.root()
                .child(MCP_FILE)
                .ifPresent(file -> out.read(file, in -> McpJson.plugin(new BoundedInputStream(in, MAX_COMPONENT_BYTES)))
                        .ifPresent(read -> {
                            read.error().ifPresent(error -> out.malformed(file, error));
                            read.value()
                                    .ifPresent(
                                            servers -> servers.forEach(s -> byName.put(s.name(), new Server(s, file))));
                        }));
        plugin.manifest()
                .ifPresent(file -> out.read(
                                file,
                                in -> McpJson.read(new BoundedInputStream(in, MAX_COMPONENT_BYTES), Optional.empty()))
                        .flatMap(read -> read.value())
                        .ifPresent(config -> config.servers().forEach(s -> byName.put(s.name(), new Server(s, file)))));
        for (Server server : byName.values()) {
            emit(
                    out,
                    origin,
                    ClaudeItems.item(
                            ToolkitKind.MCP_SERVER,
                            plugin.scope(),
                            "plugin:" + plugin.namespace() + ":"
                                    + server.server().name(),
                            Optional.empty(),
                            server.file(),
                            server.server().attributes()));
        }
    }

    private static void emit(Collector out, ToolkitOrigin origin, ToolkitItem item) {
        out.item(item.withOrigin(origin));
    }

    /**
     * 폴더 이름 한 칸으로 쓸 수 있는 이름 — {@link ClaudeLocations#isName}({@code .} · {@code ..} · 경로 구분자 · 제어 문자 아님)이고 Windows 예약
     * 문자({@code < > : " | ? *})가 없다. 앱이 Windows 에서 돌 때 경로를 만들다 공급자 전체가 실패하지 않게.
     */
    static boolean isSegment(String name) {
        return ClaudeLocations.isName(name) && name.chars().noneMatch(c -> RESERVED.indexOf(c) >= 0);
    }

    /**
     * 플러그인 · 마켓 이름 — 비지 않고, 공백 · {@code @} · {@code :} · 경로 구분자 · 제어 · 서식 문자가 없고 {@link #MAX_NAME} 코드 포인트
     * 이하(문서 plugins-reference "name"). 폴더 이름으로도 쓸 수 있다({@link #isSegment}).
     */
    static boolean isName(String name) {
        if (name.isEmpty() || name.codePointCount(0, name.length()) > MAX_NAME || !isSegment(name)) {
            return false;
        }
        return name.codePoints()
                .noneMatch(c -> c == '@'
                        || c == ':'
                        || Character.isWhitespace(c)
                        || Character.isSpaceChar(c)
                        || Character.isISOControl(c)
                        || Character.getType(c) == Character.FORMAT);
    }
}
