package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.Transcripts.call;
import static tanager.adapter.toolkit.claude.Transcripts.created;
import static tanager.adapter.toolkit.claude.Transcripts.updated;

import java.io.IOException;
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
import tanager.application.port.out.ArtifactSource;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ScanSink;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.TouchedFile;

/** 한 폴더의 Claude 산출물(FR-TK-12, #330). 홈 · 임시 폴더 · 기록은 모두 합성이다. */
class ClaudeArtifactSourceTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final String CWD = "/home/user/my work";
    private static final WorkspacePath WORK = path(CWD);
    private static final String ENCODED = "-home-user-my-work";
    private static final String FIRST = "00000000-0000-4000-8000-000000000001";
    private static final String SECOND = "00000000-0000-4000-8000-000000000002";
    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");

    @TempDir
    Path root;

    private final List<Path> opened = new ArrayList<>();
    private final ClaudeArtifactSource source = new ClaudeArtifactSource(file -> {
        opened.add(file);
        return Files.newInputStream(file);
    });
    private Path projects;

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    @BeforeEach
    void folders() throws IOException {
        projects = Files.createDirectories(root.resolve("home/user/.claude/projects"));
        Files.createDirectories(root.resolve("home/user/my work"));
        Files.createDirectories(root.resolve("tmp"));
    }

    private Path host(String path) {
        return root.resolve(path.substring(1));
    }

    private static Path write(Path file, Instant modified, String... lines) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, String.join("\n", lines) + "\n");
        Files.setLastModifiedTime(file, FileTime.from(modified));
        return file;
    }

    private static final class Collected implements ScanSink<ArtifactPart> {
        final List<ArtifactPart> parts = new ArrayList<>();
        boolean cancelled;

        @Override
        public void found(ArtifactPart part) {
            parts.add(part);
        }

        @Override
        public boolean cancelled() {
            return cancelled;
        }

        <T> List<T> of(Class<T> type) {
            return parts.stream().filter(type::isInstance).map(type::cast).toList();
        }
    }

    private Collected scan() {
        return scan(ConversationScope.of(WORK));
    }

    private Collected scan(ConversationScope scope) {
        Collected sink = new Collected();
        scan(scope, sink);
        return sink;
    }

    private void scan(ConversationScope scope, Collected sink) {
        source.scan(
                new ProviderQuery(
                        UBUNTU,
                        path("/home/user"),
                        Map.of(),
                        Map.of(),
                        path -> Optional.of(root.resolve(String.join("/", path.segments())))),
                scope,
                sink);
    }

    @Test
    @DisplayName("그 폴더의 대화마다 만든 · 고친 파일을 최근 대화부터, 지금 없는 파일은 없다고 표시해 준다")
    void filesByConversation() throws IOException {
        // given
        Files.writeString(host(CWD + "/kept.txt"), "x");
        write(
                projects.resolve(ENCODED).resolve(FIRST + ".jsonl"),
                T0,
                call(CWD, "t1", "Write", CWD + "/kept.txt"),
                created(CWD, "t1", CWD + "/kept.txt"),
                call(CWD, "t2", "Edit", CWD + "/gone.txt"),
                updated(CWD, "t2", CWD + "/gone.txt"));
        write(
                projects.resolve(ENCODED).resolve(SECOND + ".jsonl"),
                T0.plusSeconds(60),
                call(CWD, "t1", "Write", "/etc/outside"),
                created(CWD, "t1", "/etc/outside"));

        // when
        List<ArtifactPart.Files> found = scan().of(ArtifactPart.Files.class);

        // then
        assertThat(found)
                .extracting(ArtifactPart.Files::files)
                .containsExactly(
                        new ConversationFiles(
                                ClaudeToolkitProvider.ID,
                                new ConversationId(SECOND),
                                T0.plusSeconds(60),
                                List.of(new TouchedFile(path("/etc/outside"), TouchedFile.Change.CREATED, false)),
                                0),
                        new ConversationFiles(
                                ClaudeToolkitProvider.ID,
                                new ConversationId(FIRST),
                                T0,
                                List.of(
                                        new TouchedFile(path(CWD + "/gone.txt"), TouchedFile.Change.EDITED, false),
                                        new TouchedFile(path(CWD + "/kept.txt"), TouchedFile.Change.CREATED, true)),
                                0));
    }

    @Test
    @DisplayName("서브에이전트가 만든 파일도 그 대화의 것으로 센다")
    void includesSubagents() throws IOException {
        // given
        write(
                projects.resolve(ENCODED).resolve(FIRST + ".jsonl"),
                T0,
                call(CWD, "t1", "Edit", "/w/a.txt"),
                updated(CWD, "t1", "/w/a.txt"));
        write(
                projects.resolve(ENCODED).resolve(FIRST).resolve("subagents").resolve("agent-x1.jsonl"),
                T0,
                call(CWD, "s1", "Write", "/w/by-agent.txt"),
                created(CWD, "s1", "/w/by-agent.txt"),
                call(CWD, "s2", "Write", "/w/a.txt"),
                created(CWD, "s2", "/w/a.txt"));

        // when
        List<TouchedFile> files =
                scan().of(ArtifactPart.Files.class).getFirst().files().files();

        // then
        assertThat(files)
                .containsExactly(
                        new TouchedFile(path("/w/a.txt"), TouchedFile.Change.CREATED, false),
                        new TouchedFile(path("/w/by-agent.txt"), TouchedFile.Change.CREATED, false));
    }

    @Test
    @DisplayName("폴더 이름이 같은 다른 폴더의 대화(되돌릴 수 없는 인코딩)는 기록 안의 cwd 로 걸러낸다 — 다른 프로젝트는 열지도 않는다")
    void otherFoldersAreNotRead() throws IOException {
        // given
        String twin = "/home/user/my-work";
        write(
                projects.resolve(ENCODED).resolve(FIRST + ".jsonl"),
                T0,
                call(twin, "t1", "Write", twin + "/a.txt"),
                created(twin, "t1", twin + "/a.txt"));
        write(projects.resolve("-home-user-other").resolve(SECOND + ".jsonl"), T0, call("/o", "t", "Write", "/o/a"));

        // when
        Collected sink = scan();

        // then
        assertThat(sink.parts).isEmpty();
        assertThat(opened).containsExactly(projects.resolve(ENCODED).resolve(FIRST + ".jsonl"));
    }

    @Test
    @DisplayName("임시 폴더(scratchpad · tasks · images)를 대화별 크기와 함께 준다. 빈 폴더와 다른 폴더의 것은 뺀다 — 내용은 열지 않는다")
    void temporaryFolders() throws IOException {
        // given
        Path session = root.resolve("tmp/claude-1000").resolve(ENCODED).resolve(FIRST);
        write(session.resolve("scratchpad/deep/a.txt"), T0, "12345");
        write(session.resolve("tasks/b.output"), T0.plusSeconds(5), "1");
        Files.createDirectories(session.resolve("images"));
        write(root.resolve("tmp/claude-1000/-other").resolve(SECOND).resolve("tasks/c.output"), T0, "1");
        write(root.resolve("tmp/claude-notes").resolve(ENCODED).resolve(FIRST).resolve("tasks/c"), T0, "1");

        // when
        List<ArtifactPart.Temporary> found = scan().of(ArtifactPart.Temporary.class);

        // then
        assertThat(found)
                .hasSize(2)
                .allSatisfy(t -> assertThat(t.conversation().value()).isEqualTo(FIRST));
        ArtifactPart.Temporary scratchpad = found.stream()
                .filter(t -> t.kind() == ArtifactPart.TemporaryKind.SCRATCHPAD)
                .findFirst()
                .orElseThrow();
        assertThat(scratchpad.item().path())
                .isEqualTo(path("/tmp/claude-1000/" + ENCODED + "/" + FIRST + "/scratchpad"));
        assertThat(scratchpad.item().bytes()).isEqualTo(6);
        assertThat(scratchpad.item().files()).isEqualTo(1);
        assertThat(opened).isEmpty();
    }

    @Test
    @DisplayName("남은 agent worktree 를 크기와 함께 준다")
    void worktrees() throws IOException {
        // given
        Path worktrees = host(CWD).resolve(".claude/worktrees");
        write(worktrees.resolve("agent-a1/src/A.java"), T0, "abc");
        write(worktrees.resolve("mine/B.java"), T0, "abc");

        // when
        List<ArtifactPart.Worktree> found = scan().of(ArtifactPart.Worktree.class);

        // then
        assertThat(found).hasSize(1);
        assertThat(found.getFirst().item().path()).isEqualTo(path(CWD + "/.claude/worktrees/agent-a1"));
        assertThat(found.getFirst().item().bytes()).isEqualTo(4);
    }

    @Test
    @DisplayName("대화가 상한보다 많으면 최근 것만 읽고 나머지 수를 알린다. 그대로인 기록은 다시 열지 않는다")
    void limitsAndCaches() throws IOException {
        // given
        for (int i = 0; i < ClaudeArtifactSource.MAX_CONVERSATIONS + 2; i++) {
            write(
                    projects.resolve(ENCODED).resolve("c" + i + ".jsonl"),
                    T0.plusSeconds(i),
                    call(CWD, "t", "Write", "/w/" + i),
                    created(CWD, "t", "/w/" + i));
        }

        // when
        Collected first = scan();
        int openedOnce = opened.size();
        Collected second = scan();

        // then
        assertThat(first.parts).hasSize(ClaudeArtifactSource.MAX_CONVERSATIONS + 1);
        assertThat(first.parts.getLast()).isEqualTo(new ArtifactPart.OlderConversations(2));
        assertThat(second.parts).isEqualTo(first.parts);
        assertThat(opened).hasSize(openedOnce).hasSize(ClaudeArtifactSource.MAX_CONVERSATIONS);
    }

    @Test
    @DisplayName("대화를 고르면 그 대화의 파일 · 임시 파일만 준다 — 상한보다 오래됐어도 읽고, 다른 대화의 기록은 열지 않으며, 작업 폴더는 없다(#353)")
    void oneConversationOnly() throws IOException {
        // given
        write(
                projects.resolve(ENCODED).resolve(FIRST + ".jsonl"),
                T0,
                call(CWD, "t1", "Write", "/w/mine"),
                created(CWD, "t1", "/w/mine"));
        for (int i = 0; i < ClaudeArtifactSource.MAX_CONVERSATIONS; i++) {
            write(
                    projects.resolve(ENCODED).resolve("c" + i + ".jsonl"),
                    T0.plusSeconds(i + 1),
                    call(CWD, "t", "Write", "/w/" + i),
                    created(CWD, "t", "/w/" + i));
        }
        Path temporary = root.resolve("tmp/claude-1000").resolve(ENCODED);
        write(temporary.resolve(FIRST).resolve("tasks/a.output"), T0, "1");
        write(temporary.resolve(SECOND).resolve("tasks/b.output"), T0, "1");
        write(host(CWD).resolve(".claude/worktrees/agent-a1/A.java"), T0, "abc");

        // when
        Collected found = scan(new ConversationScope(WORK, Optional.of(new ConversationId(FIRST))));

        // then
        assertThat(found.parts).hasSize(2);
        assertThat(found.of(ArtifactPart.Files.class))
                .extracting(part -> part.files().id().value())
                .containsExactly(FIRST);
        assertThat(found.of(ArtifactPart.Temporary.class))
                .extracting(part -> part.conversation().value())
                .containsExactly(FIRST);
        assertThat(opened).containsExactly(projects.resolve(ENCODED).resolve(FIRST + ".jsonl"));
    }

    @Test
    @DisplayName("취소됐으면 기록을 열지 않고 돌아온다")
    void cancelled() throws IOException {
        // given
        write(projects.resolve(ENCODED).resolve(FIRST + ".jsonl"), T0, call(CWD, "t1", "Write", "/w/a"));
        Collected sink = new Collected();
        sink.cancelled = true;

        // when
        scan(ConversationScope.of(WORK), sink);

        // then
        assertThat(sink.parts).isEmpty();
        assertThat(opened).isEmpty();
    }

    @Test
    @DisplayName("경로 → 폴더 이름: 영문 · 숫자 밖은 모두 - 이고 대소문자를 가리지 않으며, 긴 이름은 앞 200자로 본다")
    void folderNames() {
        assertThat(ClaudeFiles.names("c--work-한글".replace("한글", "--"), "C:\\work\\한글"))
                .isTrue();
        assertThat(ClaudeFiles.names("-home-user", "/home/user2")).isFalse();
        String longPath = "/" + "a".repeat(250);
        assertThat(ClaudeFiles.names("-" + "a".repeat(199) + "-x1y2z3", longPath))
                .isTrue();
    }

    @Test
    @DisplayName("크기 재기는 항목 수 상한에서 멈추고 끝까지 세지 못했다고 밝힌다")
    void sizeIsBounded() throws IOException {
        // given
        Path dir = host(CWD).resolve("many");
        for (int i = 0; i < 5; i++) {
            write(dir.resolve(i + ".txt"), T0, "1");
        }
        Location location = new Location(path(CWD + "/many"), dir);

        // when · then
        assertThat(FolderSize.of(location, 3, () -> false).orElseThrow().partial())
                .isTrue();
        assertThat(FolderSize.of(location, 3, () -> false).orElseThrow().files())
                .isEqualTo(2);
        assertThat(FolderSize.of(location, () -> false).orElseThrow().files()).isEqualTo(5);
        assertThat(FolderSize.of(new Location(path("/none"), root.resolve("none")), () -> false))
                .isEmpty();
    }

    @Test
    @DisplayName("ServiceLoader 로 등록돼 있다")
    void registered() {
        // when
        List<ArtifactSource> found = new ArrayList<>();
        ServiceLoader.load(ArtifactSource.class).forEach(found::add);

        // then
        assertThat(found).hasSize(1).first().isInstanceOf(ClaudeArtifactSource.class);
    }

    @Test
    @DisplayName("스냅샷 줄의 상대 경로는 대화 cwd 의 구분자로 잇는다 — Windows 는 역슬래시(#374)")
    void relativeSnapshotPathJoinsCwd() {
        ShellEnvironment windows = new ShellEnvironment.Windows();

        assertThat(ClaudeArtifactSource.under(windows, "C:\\work", "src\\a.txt"))
                .contains(WorkspacePath.of(windows, "C:\\work\\src\\a.txt")
                        .value()
                        .orElseThrow());
        assertThat(ClaudeArtifactSource.under(UBUNTU, "/home/user/work", "src/a.txt"))
                .contains(path("/home/user/work/src/a.txt"));
    }
}
