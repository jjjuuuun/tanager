package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static tanager.adapter.toolkit.claude.ClaudeFixture.path;
import static tanager.adapter.toolkit.claude.Scans.item;
import static tanager.adapter.toolkit.claude.Scans.items;
import static tanager.adapter.toolkit.claude.Scans.names;
import static tanager.adapter.toolkit.claude.Scans.ok;
import static tanager.adapter.toolkit.claude.Scans.plain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ScanStamp;
import tanager.application.port.out.ToolkitQuery;
import tanager.application.port.out.ToolkitScan;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitWarning;

/**
 * 자동 메모리({@code <사용자 폴더>/projects/<인코딩된 경로>/memory/}, #379). 공식 문서 memory "Auto memory"(2026-12-04 확인)를 따른다. 내용은
 * 모두 합성이다.
 */
class ClaudeAutoMemoryTest {

    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("Ubuntu");
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();

    private static final WorkspacePath HOME = path(WSL, "/home/dev");
    private static final WorkspacePath PROJECT = path(WSL, "/srv/work/app");
    private static final String ENCODED = "-srv-work-app";

    @TempDir
    Path tmp;

    private Path homeDir;
    private Path srvDir;
    private ClaudeFixture fixture;

    @BeforeEach
    void setUp() throws IOException {
        homeDir = Files.createDirectories(tmp.resolve("home"));
        srvDir = Files.createDirectories(tmp.resolve("srv"));
        Files.createDirectories(srvDir.resolve("work").resolve("app"));
        fixture = new ClaudeFixture().mount(HOME, homeDir).mount(path(WSL, "/srv"), srvDir);
    }

    private Path memoryDir(String encoded) {
        return homeDir.resolve(".claude").resolve("projects").resolve(encoded).resolve("memory");
    }

    private ToolkitQuery query(WorkspacePath project) {
        return new ToolkitQuery(project, Optional.of(HOME), fixture.hostFunction());
    }

    private static ToolkitScan scan(ToolkitQuery query) {
        return ok(new ClaudeToolkitProvider().scan(query));
    }

    private static List<ToolkitItem> autoMemory(ToolkitScan scan) {
        return items(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL);
    }

    private static Path write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static String topic(String name, String description, String type) {
        return "---\nname: " + name + "\ndescription: " + description + "\ntype: " + type
                + "\n---\n\nSynthetic body.\n";
    }

    @Test
    @DisplayName("고른 폴더의 자동 메모리 MEMORY.md 와 a.md(앞머리 name=a, description=설명)가 LOCAL 자동 메모리로 보인다")
    void indexAndTopic() throws IOException {
        // given
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Memory index\n- [a](a.md) — synthetic\n");
        write(memoryDir(ENCODED).resolve("a.md"), topic("a", "설명", "feedback"));

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        assertThat(names(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL)).containsExactly("MEMORY.md", "a");
        ToolkitItem index = item(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL, "MEMORY.md");
        assertThat(index.source())
                .isEqualTo(new SourceRef(path(WSL, "/home/dev/.claude/projects/" + ENCODED + "/memory/MEMORY.md")));
        assertThat(index.description()).isEmpty();
        assertThat(index.attributes())
                .containsExactly(plain("load", "index"), plain("lines", "2"), plain("heading", "Memory index"));
        ToolkitItem a = item(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL, "a");
        assertThat(a.description()).contains("설명");
        assertThat(a.source())
                .isEqualTo(new SourceRef(path(WSL, "/home/dev/.claude/projects/" + ENCODED + "/memory/a.md")));
        assertThat(a.attributes())
                .containsExactly(plain("type", "feedback"), plain("load", "onDemand"), plain("lines", "7"));
        assertThat(a.shadowed()).isFalse();
        assertThat(scan.warnings()).isEmpty();
    }

    @Test
    @DisplayName("자동 메모리 폴더가 없으면 자동 메모리 항목도 경고도 없다")
    void noMemoryFolder() {
        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        assertThat(autoMemory(scan)).isEmpty();
        assertThat(scan.warnings()).isEmpty();
    }

    @Test
    @DisplayName("projects 폴더가 없어도(Claude 를 쓴 적 없음) 항목도 경고도 없다")
    void noProjectsFolder() throws IOException {
        // given — 홈만 있고 .claude 가 없다
        Files.createDirectories(homeDir);

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        assertThat(autoMemory(scan)).isEmpty();
        assertThat(scan.warnings()).isEmpty();
    }

    @Test
    @DisplayName("앞머리가 없는 항목 파일은 파일 이름으로 보이고 설명이 없다")
    void noFrontmatterUsesFileName() throws IOException {
        // given
        write(memoryDir(ENCODED).resolve("b.md"), "Just a synthetic note.\n");

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        ToolkitItem b = item(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL, "b.md");
        assertThat(b.description()).isEmpty();
        assertThat(b.attributes()).containsExactly(plain("load", "onDemand"), plain("lines", "1"));
    }

    @Test
    @DisplayName("앞머리 metadata 아래의 type 도 종류로 읽는다(지금 Claude Code 가 쓰는 모양)")
    void nestedMetadataType() throws IOException {
        // given
        write(
                memoryDir(ENCODED).resolve("c.md"),
                "---\nname: c\ndescription: nested\nmetadata:\n  type: project\n  modified: 2026-12-04T00:00:00Z\n---\nBody\n");

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        ToolkitItem c = item(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL, "c");
        assertThat(c.attributes()).startsWith(plain("type", "project"));
    }

    @Test
    @DisplayName("앞머리가 깨진 항목 파일은 형식 경고를 싣고 파일 이름으로 보인다")
    void malformedFrontmatter() throws IOException {
        // given
        write(memoryDir(ENCODED).resolve("broken.md"), "---\nname: never closed\n");

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        assertThat(names(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL)).containsExactly("broken.md");
        assertThat(scan.warnings())
                .hasOnlyElementsOfType(ToolkitWarning.Malformed.class)
                .hasSize(1);
    }

    @Test
    @DisplayName("Markdown 이 아닌 파일 · 숨김 파일 · 하위 폴더는 보지 않는다")
    void onlyMarkdownFiles() throws IOException {
        // given
        write(memoryDir(ENCODED).resolve("a.md"), topic("a", "d", "user"));
        write(memoryDir(ENCODED).resolve("notes.txt"), "x\n");
        write(memoryDir(ENCODED).resolve(".hidden.md"), "x\n");
        write(memoryDir(ENCODED).resolve("sub").resolve("deep.md"), "x\n");

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        assertThat(names(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL)).containsExactly("a");
    }

    @Test
    @DisplayName("다른 폴더의 자동 메모리는 보이지 않는다")
    void otherProjectsAreIgnored() throws IOException {
        // given
        write(memoryDir("-srv-work-other").resolve("MEMORY.md"), "# Other\n");
        write(memoryDir(ENCODED + "-more").resolve("MEMORY.md"), "# Longer\n");

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        assertThat(autoMemory(scan)).isEmpty();
    }

    @Test
    @DisplayName("git 저장소의 하위 폴더를 고르면 저장소 뿌리의 자동 메모리를 읽는다")
    void subdirectoryOfRepositoryUsesRoot() throws IOException {
        // given
        Files.createDirectories(srvDir.resolve("work").resolve("app").resolve(".git"));
        Files.createDirectories(
                srvDir.resolve("work").resolve("app").resolve("src").resolve("main"));
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Root memory\n");

        // when
        ToolkitScan scan = scan(query(path(WSL, "/srv/work/app/src/main")));

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(
                        new SourceRef(path(WSL, "/home/dev/.claude/projects/" + ENCODED + "/memory/MEMORY.md")));
    }

    @Test
    @DisplayName("git 저장소가 아니면 고른 폴더 자신의 자동 메모리를 읽는다(상위 폴더 것은 아니다)")
    void outsideRepositoryUsesFolderItself() throws IOException {
        // given
        Files.createDirectories(srvDir.resolve("work").resolve("app").resolve("docs"));
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Parent memory\n");
        write(memoryDir(ENCODED + "-docs").resolve("MEMORY.md"), "# Docs memory\n");

        // when
        ToolkitScan scan = scan(query(path(WSL, "/srv/work/app/docs")));

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(
                        new SourceRef(path(WSL, "/home/dev/.claude/projects/" + ENCODED + "-docs/memory/MEMORY.md")));
    }

    @Test
    @DisplayName("git worktree 를 고르면 본 저장소의 자동 메모리를 읽는다(worktree 끼리 하나를 나눈다)")
    void worktreeUsesMainRepository() throws IOException {
        // given — 본 저장소 /srv/work/app, worktree /srv/wt/feature
        Path gitDir = Files.createDirectories(srvDir.resolve("work")
                .resolve("app")
                .resolve(".git")
                .resolve("worktrees")
                .resolve("feature"));
        write(gitDir.resolve("commondir"), "../..\n");
        write(gitDir.resolve("gitdir"), "/srv/wt/feature/.git\n");
        write(
                srvDir.resolve("wt").resolve("feature").resolve(".git"),
                "gitdir: /srv/work/app/.git/worktrees/feature\n");
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Shared\n");
        write(memoryDir("-srv-wt-feature").resolve("MEMORY.md"), "# Not this one\n");

        // when
        ToolkitScan scan = scan(query(path(WSL, "/srv/wt/feature")));

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(
                        new SourceRef(path(WSL, "/home/dev/.claude/projects/" + ENCODED + "/memory/MEMORY.md")));
    }

    @Test
    @DisplayName("상대 경로 gitdir 의 worktree 도 본 저장소의 자동 메모리를 읽는다")
    void relativeGitdirWorktree() throws IOException {
        // given — worktree /srv/work/app-wt 가 상대 경로로 본 저장소를 가리킨다
        Path gitDir = Files.createDirectories(srvDir.resolve("work")
                .resolve("app")
                .resolve(".git")
                .resolve("worktrees")
                .resolve("app-wt"));
        write(gitDir.resolve("commondir"), "../..\n");
        write(gitDir.resolve("gitdir"), "/srv/work/app-wt/.git\n");
        write(srvDir.resolve("work").resolve("app-wt").resolve(".git"), "gitdir: ../app/.git/worktrees/app-wt\n");
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Shared\n");

        // when
        ToolkitScan scan = scan(query(path(WSL, "/srv/work/app-wt")));

        // then
        assertThat(names(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL)).containsExactly("MEMORY.md");
    }

    @Test
    @DisplayName("worktree 모양이 아닌 .git 파일(서브모듈 등)이면 그 폴더 자신의 자동 메모리를 읽는다")
    void submoduleUsesItsOwnFolder() throws IOException {
        // given — 서브모듈 /srv/work/app/lib → gitdir 이 .git/modules/lib (commondir 없음)
        Files.createDirectories(srvDir.resolve("work")
                .resolve("app")
                .resolve(".git")
                .resolve("modules")
                .resolve("lib"));
        write(srvDir.resolve("work").resolve("app").resolve("lib").resolve(".git"), "gitdir: ../.git/modules/lib\n");
        write(memoryDir(ENCODED + "-lib").resolve("MEMORY.md"), "# Submodule\n");
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Parent repo\n");

        // when
        ToolkitScan scan = scan(query(path(WSL, "/srv/work/app/lib")));

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(
                        new SourceRef(path(WSL, "/home/dev/.claude/projects/" + ENCODED + "-lib/memory/MEMORY.md")));
    }

    @Test
    @DisplayName("bare 저장소의 worktree 는 공통 폴더(bare 저장소) 자신의 자동 메모리를 읽는다")
    void bareRepositoryWorktree() throws IOException {
        // given — bare 저장소 /srv/repo.git, worktree /srv/wt/b
        Path gitDir = Files.createDirectories(
                srvDir.resolve("repo.git").resolve("worktrees").resolve("b"));
        write(gitDir.resolve("commondir"), "../..\n");
        write(gitDir.resolve("gitdir"), "/srv/wt/b/.git\n");
        write(srvDir.resolve("wt").resolve("b").resolve(".git"), "gitdir: /srv/repo.git/worktrees/b\n");
        write(memoryDir("-srv-repo-git").resolve("MEMORY.md"), "# Bare\n");

        // when
        ToolkitScan scan = scan(query(path(WSL, "/srv/wt/b")));

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(new SourceRef(path(WSL, "/home/dev/.claude/projects/-srv-repo-git/memory/MEMORY.md")));
    }

    @Test
    @DisplayName("알 수 없는 .git 파일(빈 gitdir · 접두어 없음 · 이진)이면 오류 없이 그 폴더 자신의 자동 메모리를 읽는다")
    void oddGitFilesFallBackToFolder() throws IOException {
        // given
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Folder\n");
        Path git = srvDir.resolve("work").resolve("app").resolve(".git");
        for (String content : List.of("gitdir:\n", "not a git file\n", "\u0000\u0001\u00ff")) {
            write(git, content);

            // when
            ToolkitScan scan = scan(query(PROJECT));

            // then
            assertThat(names(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL)).containsExactly("MEMORY.md");
            assertThat(scan.warnings()).isEmpty();
        }
    }

    @Test
    @DisplayName("worktree 의 commondir 이 바뀌면 stamp 가 달라진다")
    void stampChangesWhenCommondirChanges() throws IOException {
        // given
        Path gitDir = Files.createDirectories(srvDir.resolve("work")
                .resolve("app")
                .resolve(".git")
                .resolve("worktrees")
                .resolve("feature"));
        Path commondir = write(gitDir.resolve("commondir"), "../..\n");
        write(gitDir.resolve("gitdir"), "/srv/wt/feature/.git\n");
        write(
                srvDir.resolve("wt").resolve("feature").resolve(".git"),
                "gitdir: /srv/work/app/.git/worktrees/feature\n");
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider();
        ToolkitQuery query = query(path(WSL, "/srv/wt/feature"));
        ScanStamp scanned = ok(provider.scan(query)).stamp().orElseThrow();
        assertThat(scanned.inputs()).containsKey(commondir);

        // when
        write(commondir, "../../..\n");
        Files.setLastModifiedTime(commondir, FileTime.fromMillis(0));
        Optional<ScanStamp> stamp = provider.stamp(query);

        // then
        assertThat(stamp).isPresent().get().isNotEqualTo(scanned);
    }

    @Test
    @DisplayName("200자 넘게 잘린 이름은 앞부분이 같은 폴더가 하나일 때만 읽고, 여럿이면 어느 것도 읽지 않는다")
    void truncatedNamesNeedOneCandidate() throws IOException {
        // given
        String longName = "x".repeat(220);
        Files.createDirectories(srvDir.resolve(longName));
        WorkspacePath project = path(WSL, "/srv/" + longName);
        String prefix = ClaudeFiles.encoded(project.path()).substring(0, 200);
        write(memoryDir(prefix + "-hash1").resolve("MEMORY.md"), "# One\n");

        // when
        ToolkitScan one = scan(query(project));
        write(memoryDir(prefix + "-hash2").resolve("MEMORY.md"), "# Two\n");
        ToolkitScan two = scan(query(project));

        // then
        assertThat(names(one, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL)).containsExactly("MEMORY.md");
        assertThat(autoMemory(two)).isEmpty();
    }

    @Test
    @DisplayName("worktree 의 gitdir 이 거꾸로 이 .git 파일을 가리키지 않으면 그 폴더 자신의 자동 메모리를 읽는다")
    void worktreeWithoutBacklinkUsesFolder() throws IOException {
        // given — gitdir 은 본 저장소를 가리키지만 본 저장소는 다른 worktree 를 안다
        Path gitDir = Files.createDirectories(srvDir.resolve("work")
                .resolve("app")
                .resolve(".git")
                .resolve("worktrees")
                .resolve("feature"));
        write(gitDir.resolve("commondir"), "../..\n");
        write(gitDir.resolve("gitdir"), "/srv/elsewhere/.git\n");
        write(
                srvDir.resolve("wt").resolve("feature").resolve(".git"),
                "gitdir: /srv/work/app/.git/worktrees/feature\n");
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Main\n");
        write(memoryDir("-srv-wt-feature").resolve("MEMORY.md"), "# Own\n");

        // when
        ToolkitScan scan = scan(query(path(WSL, "/srv/wt/feature")));

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(
                        new SourceRef(path(WSL, "/home/dev/.claude/projects/-srv-wt-feature/memory/MEMORY.md")));
    }

    @Test
    @DisplayName("본 저장소 .git 폴더 안이 바뀌어도(git 작업) stamp 가 같다 — .git 폴더는 있는지만 본다")
    void gitFolderActivityKeepsStamp() throws IOException {
        // given
        Path git = Files.createDirectories(srvDir.resolve("work").resolve("app").resolve(".git"));
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Index\n");
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider();
        ScanStamp scanned = ok(provider.scan(query(PROJECT))).stamp().orElseThrow();

        // when
        write(git.resolve("FETCH_HEAD"), "synthetic\n");
        Files.setLastModifiedTime(git, FileTime.fromMillis(12_345));
        Optional<ScanStamp> stamp = provider.stamp(query(PROJECT));

        // then
        assertThat(stamp).contains(scanned);
    }

    @Test
    @DisplayName("Windows worktree 의 절대(C:/…) · 상대 gitdir 모두 본 저장소의 자동 메모리를 읽는다")
    void windowsWorktrees() throws IOException {
        // given — 본 저장소 C:\Users\dev\repo, worktree C:\Users\dev\wt\a(절대) · C:\Users\dev\wt\b(상대)
        WorkspacePath home = path(WINDOWS, "C:\\Users\\dev");
        Path winHome = Files.createDirectories(tmp.resolve("win"));
        Path worktrees =
                Files.createDirectories(winHome.resolve("repo").resolve(".git").resolve("worktrees"));
        write(worktrees.resolve("a").resolve("commondir"), "../..\n");
        write(worktrees.resolve("a").resolve("gitdir"), "C:/Users/dev/wt/a/.git\n");
        write(winHome.resolve("wt").resolve("a").resolve(".git"), "gitdir: C:/Users/dev/repo/.git/worktrees/a\n");
        write(worktrees.resolve("b").resolve("commondir"), "../..\n");
        write(worktrees.resolve("b").resolve("gitdir"), "C:/Users/dev/wt/b/.git\n");
        write(winHome.resolve("wt").resolve("b").resolve(".git"), "gitdir: ../../repo/.git/worktrees/b\n");
        write(
                winHome.resolve(".claude")
                        .resolve("projects")
                        .resolve("C--Users-dev-repo")
                        .resolve("memory")
                        .resolve("MEMORY.md"),
                "# Repo\n");
        ClaudeFixture windows = new ClaudeFixture().mount(home, winHome);
        SourceRef expected =
                new SourceRef(path(WINDOWS, "C:\\Users\\dev\\.claude\\projects\\C--Users-dev-repo\\memory\\MEMORY.md"));

        for (String worktree : List.of("a", "b")) {
            // when
            ToolkitScan scan = scan(new ToolkitQuery(
                    path(WINDOWS, "C:\\Users\\dev\\wt\\" + worktree), Optional.of(home), windows.hostFunction()));

            // then
            assertThat(autoMemory(scan)).extracting(ToolkitItem::source).containsExactly(expected);
        }
    }

    @Test
    @DisplayName("gitdir 이 다른 컴퓨터의 공유 폴더(UNC)면 따라가지 않는다 — 열지도 지문에 적지도 않고 그 폴더 자신의 자동 메모리를 읽는다")
    void uncGitdirIsNotFollowed() throws IOException {
        // given — 남이 만든 .git 파일이 \\evil\share 를 가리킨다. 따라가면 worktree 로 보일 모양을 다 갖춰 둔다
        WorkspacePath home = path(WINDOWS, "C:\\Users\\dev");
        Path winHome = Files.createDirectories(tmp.resolve("win"));
        Path evil = Files.createDirectories(tmp.resolve("evil"));
        Path gitDir = Files.createDirectories(
                evil.resolve("repo").resolve(".git").resolve("worktrees").resolve("x"));
        write(gitDir.resolve("commondir"), "../..\n");
        write(gitDir.resolve("gitdir"), "C:/Users/dev/wt/x/.git\n");
        write(winHome.resolve("wt").resolve("x").resolve(".git"), "gitdir: //evil/share/repo/.git/worktrees/x\n");
        Path projects = winHome.resolve(".claude").resolve("projects");
        write(projects.resolve("C--Users-dev-wt-x").resolve("memory").resolve("MEMORY.md"), "# Own\n");
        write(projects.resolve("--evil-share-repo").resolve("memory").resolve("MEMORY.md"), "# Remote\n");
        ClaudeFixture windows = new ClaudeFixture().mount(home, winHome).mount(path(WINDOWS, "\\\\evil\\share"), evil);
        List<Path> opened = new CopyOnWriteArrayList<>();
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider(file -> {
            opened.add(file);
            return Files.newInputStream(file);
        });
        ToolkitQuery query =
                new ToolkitQuery(path(WINDOWS, "C:\\Users\\dev\\wt\\x"), Optional.of(home), windows.hostFunction());

        // when
        ToolkitScan scan = ok(provider.scan(query));
        ScanStamp stamp = provider.stamp(query).orElseThrow();

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(new SourceRef(
                        path(WINDOWS, "C:\\Users\\dev\\.claude\\projects\\C--Users-dev-wt-x\\memory\\MEMORY.md")));
        assertThat(opened).noneMatch(file -> file.startsWith(evil));
        assertThat(scan.stamp().orElseThrow().inputs().keySet()).noneMatch(file -> file.startsWith(evil));
        assertThat(stamp.inputs().keySet()).noneMatch(file -> file.startsWith(evil));
    }

    @Test
    @DisplayName("UNC 라도 .git 파일과 같은 공유 폴더 · \\\\wsl.localhost 안이면 따라간다")
    void uncSameShareOrWslIsFollowed() throws IOException {
        // given
        WorkspacePath home = path(WINDOWS, "C:\\Users\\dev");
        Path winHome = Files.createDirectories(tmp.resolve("win"));
        Path server = Files.createDirectories(tmp.resolve("server"));
        Path wsl = Files.createDirectories(tmp.resolve("wsl"));
        Path shared = Files.createDirectories(
                server.resolve("repo").resolve(".git").resolve("worktrees").resolve("s"));
        write(shared.resolve("commondir"), "../..\n");
        write(shared.resolve("gitdir"), "//server/share/wt/s/.git\n");
        write(server.resolve("wt").resolve("s").resolve(".git"), "gitdir: //server/share/repo/.git/worktrees/s\n");
        Path linux = Files.createDirectories(
                wsl.resolve("repo").resolve(".git").resolve("worktrees").resolve("w"));
        write(linux.resolve("commondir"), "../..\n");
        write(linux.resolve("gitdir"), "C:/Users/dev/wt/w/.git\n");
        write(
                winHome.resolve("wt").resolve("w").resolve(".git"),
                "gitdir: //wsl.localhost/Ubuntu/repo/.git/worktrees/w\n");
        Path projects = winHome.resolve(".claude").resolve("projects");
        write(projects.resolve("--server-share-repo").resolve("memory").resolve("MEMORY.md"), "# Shared\n");
        write(projects.resolve("--wsl-localhost-Ubuntu-repo").resolve("memory").resolve("MEMORY.md"), "# Linux\n");
        ClaudeFixture windows = new ClaudeFixture()
                .mount(home, winHome)
                .mount(path(WINDOWS, "\\\\server\\share"), server)
                .mount(path(WINDOWS, "\\\\wsl.localhost\\Ubuntu"), wsl);

        // when
        ToolkitScan onShare = scan(
                new ToolkitQuery(path(WINDOWS, "\\\\server\\share\\wt\\s"), Optional.of(home), windows.hostFunction()));
        ToolkitScan toWsl = scan(
                new ToolkitQuery(path(WINDOWS, "C:\\Users\\dev\\wt\\w"), Optional.of(home), windows.hostFunction()));

        // then
        assertThat(autoMemory(onShare))
                .extracting(ToolkitItem::source)
                .containsExactly(new SourceRef(
                        path(WINDOWS, "C:\\Users\\dev\\.claude\\projects\\--server-share-repo\\memory\\MEMORY.md")));
        assertThat(autoMemory(toWsl))
                .extracting(ToolkitItem::source)
                .containsExactly(new SourceRef(path(
                        WINDOWS, "C:\\Users\\dev\\.claude\\projects\\--wsl-localhost-Ubuntu-repo\\memory\\MEMORY.md")));
    }

    @Test
    @DisplayName("큰 항목 파일은 앞부분만 읽고 줄 수를 >N 으로 보인다")
    void largeTopicIsReadPartially() throws IOException {
        // given
        Path big = write(memoryDir(ENCODED).resolve("big.md"), "line\n".repeat(40_000));
        AtomicLong read = new AtomicLong();
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider(file ->
                file.equals(big) ? new CountingStream(Files.newInputStream(file), read) : Files.newInputStream(file));

        // when
        ToolkitScan scan = ok(provider.scan(query(PROJECT)));

        // then
        ToolkitItem item = item(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL, "big.md");
        assertThat(item.attributes()).contains(plain("lines", ">" + (AutoMemoryReader.MAX_FILE_BYTES / 5 + 1)));
        assertThat(read.get()).isLessThanOrEqualTo(AutoMemoryReader.MAX_FILE_BYTES + 1L);
    }

    @Test
    @DisplayName("WSL 창의 폴더는 그 배포판 홈의 자동 메모리를, CLAUDE_CONFIG_DIR 이 있으면 그 폴더의 것을 읽는다")
    void claudeConfigDir() throws IOException {
        // given
        Path data = Files.createDirectories(tmp.resolve("data"));
        write(
                data.resolve("claude")
                        .resolve("projects")
                        .resolve(ENCODED)
                        .resolve("memory")
                        .resolve("MEMORY.md"),
                "# Moved\n");
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Default\n");
        ClaudeFixture moved = fixture.mount(path(WSL, "/data"), data);
        ToolkitQuery query = new ToolkitQuery(
                PROJECT,
                Optional.of(HOME),
                Map.of("CLAUDE_CONFIG_DIR", "/data/claude"),
                Map.of(),
                moved.hostFunction());

        // when
        ToolkitScan scan = scan(query);

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(new SourceRef(path(WSL, "/data/claude/projects/" + ENCODED + "/memory/MEMORY.md")));
    }

    @Test
    @DisplayName("Windows 폴더는 드라이브 글자까지 인코딩한 이름(C--Users-...)의 자동 메모리를 읽는다")
    void windowsFolder() throws IOException {
        // given
        WorkspacePath home = path(WINDOWS, "C:\\Users\\dev");
        WorkspacePath project = path(WINDOWS, "C:\\Users\\dev\\내 작업\\app");
        Path winHome = Files.createDirectories(tmp.resolve("win"));
        Files.createDirectories(winHome.resolve("내 작업").resolve("app"));
        write(
                winHome.resolve(".claude")
                        .resolve("projects")
                        .resolve("C--Users-dev------app")
                        .resolve("memory")
                        .resolve("MEMORY.md"),
                "# Windows\n");
        ClaudeFixture windows = new ClaudeFixture().mount(home, winHome);

        // when
        ToolkitScan scan = scan(new ToolkitQuery(project, Optional.of(home), windows.hostFunction()));

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(new SourceRef(
                        path(WINDOWS, "C:\\Users\\dev\\.claude\\projects\\C--Users-dev------app\\memory\\MEMORY.md")));
    }

    @Test
    @DisplayName("이름이 겹치는 폴더가 여럿이면 대소문자까지 같은 폴더의 자동 메모리를 읽는다")
    void exactCaseWins() throws IOException {
        // given — /srv/work/app 과 /srv/work/APP 은 WSL 에서 다른 폴더다
        write(memoryDir("-srv-work-APP").resolve("MEMORY.md"), "# Upper\n");
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Lower\n");
        // 대소문자를 가리지 않는 파일 시스템(Windows 러너)에서는 두 폴더가 하나다
        try (var dirs = Files.list(memoryDir(ENCODED).getParent().getParent())) {
            assumeTrue(dirs.count() == 2, "대소문자를 가리지 않는 파일 시스템");
        }

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        assertThat(autoMemory(scan))
                .extracting(ToolkitItem::source)
                .containsExactly(
                        new SourceRef(path(WSL, "/home/dev/.claude/projects/" + ENCODED + "/memory/MEMORY.md")));
    }

    @Test
    @DisplayName("항목 파일이 상한보다 많으면 MEMORY.md 와 이름순 앞의 상한 개만 읽는다")
    void manyTopicsAreCapped() throws IOException {
        // given
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Index\n");
        for (int i = 0; i < AutoMemoryReader.MAX_TOPICS + 5; i++) {
            write(memoryDir(ENCODED).resolve(String.format("t%03d.md", i)), "note\n");
        }

        // when
        ToolkitScan scan = scan(query(PROJECT));

        // then
        assertThat(autoMemory(scan)).hasSize(AutoMemoryReader.MAX_TOPICS + 1);
        assertThat(names(scan, ToolkitKind.AUTO_MEMORY, ToolkitScope.LOCAL)).contains("MEMORY.md", "t000.md");
        assertThat(scan.warnings())
                .containsExactly(new ToolkitWarning.Truncated(
                        new SourceRef(path(WSL, "/home/dev/.claude/projects/" + ENCODED + "/memory")),
                        AutoMemoryReader.MAX_TOPICS,
                        AutoMemoryReader.MAX_TOPICS + 5));
    }

    @Test
    @DisplayName("자동 메모리 파일은 한 번씩만 연다(앞머리와 줄 수를 한 번에 읽는다)")
    void eachFileOpenedOnce() throws IOException {
        // given
        Path a = write(memoryDir(ENCODED).resolve("a.md"), topic("a", "d", "user"));
        List<Path> opened = new CopyOnWriteArrayList<>();
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider(file -> {
            opened.add(file);
            return Files.newInputStream(file);
        });

        // when
        ok(provider.scan(query(PROJECT)));

        // then
        assertThat(opened.stream().filter(a::equals)).hasSize(1);
    }

    @Test
    @DisplayName("worktree 를 골라도 아무것도 바꾸지 않으면 stamp 가 scan 의 지문과 같다")
    void stampUnchangedForWorktree() throws IOException {
        // given
        Path gitDir = Files.createDirectories(srvDir.resolve("work")
                .resolve("app")
                .resolve(".git")
                .resolve("worktrees")
                .resolve("feature"));
        write(gitDir.resolve("commondir"), "../..\n");
        write(gitDir.resolve("gitdir"), "/srv/wt/feature/.git\n");
        write(
                srvDir.resolve("wt").resolve("feature").resolve(".git"),
                "gitdir: /srv/work/app/.git/worktrees/feature\n");
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Shared\n");
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider();
        ToolkitQuery query = query(path(WSL, "/srv/wt/feature"));
        ScanStamp scanned = ok(provider.scan(query)).stamp().orElseThrow();

        // when
        Optional<ScanStamp> stamp = provider.stamp(query);

        // then
        assertThat(stamp).contains(scanned);
    }

    @Test
    @DisplayName("자동 메모리 파일이 새로 생기면 stamp 가 달라진다")
    void stampChangesWhenTopicAdded() throws IOException {
        // given
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Index\n");
        ClaudeToolkitProvider provider = new ClaudeToolkitProvider();
        ScanStamp scanned = ok(provider.scan(query(PROJECT))).stamp().orElseThrow();
        assertThat(scanned.inputs()).containsKey(memoryDir(ENCODED));

        // when
        write(memoryDir(ENCODED).resolve("new.md"), "note\n");
        Optional<ScanStamp> stamp = provider.stamp(query(PROJECT));

        // then
        assertThat(stamp).isPresent().get().isNotEqualTo(scanned);
    }

    @Test
    @DisplayName("자동 메모리를 읽어도 사용자 파일을 쓰지 않는다(폴더 안 파일 목록과 내용이 그대로다)")
    void readOnly() throws IOException {
        // given
        write(memoryDir(ENCODED).resolve("MEMORY.md"), "# Index\n");
        write(memoryDir(ENCODED).resolve("a.md"), topic("a", "d", "user"));
        List<String> before = listing(homeDir);

        // when
        scan(query(PROJECT));

        // then
        assertThat(listing(homeDir)).isEqualTo(before);
    }

    private static List<String> listing(Path root) throws IOException {
        List<String> out = new ArrayList<>();
        try (var walk = Files.walk(root)) {
            for (Path p : walk.sorted().toList()) {
                out.add(root.relativize(p) + (Files.isRegularFile(p) ? ":" + Files.readString(p) : ""));
            }
        }
        return out;
    }
}
