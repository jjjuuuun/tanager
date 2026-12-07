package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.Transcripts.call;
import static tanager.adapter.toolkit.claude.Transcripts.snapshot;
import static tanager.adapter.toolkit.claude.Transcripts.updated;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ScanSink;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ChangeSummary;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.FileText;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.TouchedFile;

/**
 * 대화가 고친 파일의 이전 내용을 되감기 스냅샷({@code file-history/<대화>/<경로 해시>@v<판>})에서 읽는다(#374). 홈 · 스냅샷 · 파일은 모두 합성이다 — 형식(이름
 * 규칙)만 실제를 따른다: 해시는 그 환경의 절대 경로 글자의 SHA-256 앞 16자, 판 1 이 그 대화가 처음 손대기 전 내용이다.
 */
class ClaudeFileChangesTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ProviderId CLAUDE = new ProviderId("claude-code");
    private static final ConversationId C1 = new ConversationId("00000000-0000-4000-8000-000000000001");
    private static final String FILE = "/home/user/work/a.txt";

    @TempDir
    Path root;

    private final List<Path> opened = new ArrayList<>();
    private boolean failing;
    private final ClaudeArtifactSource source = new ClaudeArtifactSource(file -> {
        if (failing) {
            throw new IOException("synthetic");
        }
        opened.add(file);
        return Files.newInputStream(file);
    });
    private Path history;

    @BeforeEach
    void folders() throws IOException {
        history = Files.createDirectories(
                root.resolve("home/user/.claude/file-history").resolve(C1.value()));
        Files.createDirectories(root.resolve("home/user/work"));
    }

    private static WorkspacePath path(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    private ProviderQuery query() {
        return new ProviderQuery(
                UBUNTU,
                path(UBUNTU, "/home/user"),
                Map.of(),
                Map.of(),
                p -> Optional.of(root.resolve(String.join("/", p.segments()))));
    }

    private static String hash(String path) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(path.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void backup(String path, int version, String content) throws IOException {
        Files.writeString(history.resolve(hash(path) + "@v" + version), content);
    }

    private Path now(String content) throws IOException {
        return Files.writeString(root.resolve(FILE.substring(1)), content);
    }

    private static ChangedFile changed(TouchedFile.Change change) {
        return new ChangedFile(CLAUDE, C1, new TouchedFile(path(UBUNTU, FILE), change, true));
    }

    @Test
    @DisplayName("고친 파일은 첫 판(대화가 처음 손대기 전)과 지금 파일을 비교한다 — 나중 판은 쓰지 않는다")
    void editedComparesFirstBackupWithNow() throws IOException {
        // given
        backup(FILE, 1, "a\nb\n");
        backup(FILE, 2, "a\nzzz\n");
        now("a\nB\nc\n");

        // when
        FileChange change = source.change(query(), changed(TouchedFile.Change.EDITED));

        // then
        assertThat(change.summary()).isEqualTo(ChangeSummary.counted(2, 1));
        assertThat(change)
                .isInstanceOfSatisfying(
                        FileChange.Compared.class, c -> assertThat(c.created()).isFalse());
    }

    @Test
    @DisplayName("새로 만든 파일은 스냅샷이 없어도 빈 파일과 비교한다")
    void createdWithoutBackup() throws IOException {
        // given
        now("x\ny\n");

        // when
        FileChange change = source.change(query(), changed(TouchedFile.Change.CREATED));

        // then
        assertThat(change)
                .isInstanceOfSatisfying(
                        FileChange.Compared.class, c -> assertThat(c.created()).isTrue());
        assertThat(change.summary()).isEqualTo(ChangeSummary.counted(2, 0));
    }

    @Test
    @DisplayName("고친 파일에 첫 판이 없으면(서브에이전트만 고쳤거나 지워졌다) 비교할 이전 내용이 없다")
    void editedWithoutFirstBackup() throws IOException {
        // given
        backup(FILE, 2, "later\n");
        now("x\n");

        // when / then
        assertThat(source.change(query(), changed(TouchedFile.Change.EDITED))).isEqualTo(new FileChange.NoSnapshot());
        assertThat(source.summary(query(), changed(TouchedFile.Change.EDITED)))
                .isEqualTo(ChangeSummary.of(ChangeSummary.Kind.NO_SNAPSHOT));
    }

    @Test
    @DisplayName("지금 없는 파일은 모두 뺀 줄이고, 이진 파일은 이진, 큰 파일은 큰 파일이다")
    void goneBinaryLarge() throws IOException {
        // given
        backup(FILE, 1, "a\nb\n");

        // when / then — 지금 없음
        assertThat(source.change(query(), changed(TouchedFile.Change.EDITED)))
                .isInstanceOfSatisfying(FileChange.Compared.class, c -> {
                    assertThat(c.gone()).isTrue();
                    assertThat(c.diff().removed()).isEqualTo(2);
                });

        // when / then — 이진
        Files.write(root.resolve(FILE.substring(1)), new byte[] {'a', 0, 'b'});
        assertThat(source.change(query(), changed(TouchedFile.Change.EDITED))).isEqualTo(new FileChange.Binary());

        // when / then — 큰 파일
        now("x".repeat(FileText.MAX_BYTES + 10));
        assertThat(source.change(query(), changed(TouchedFile.Change.EDITED))).isEqualTo(new FileChange.TooLarge());
    }

    @Test
    @DisplayName("Windows 대화는 백슬래시 경로 글자 그대로의 해시로 찾는다")
    void windowsPathHash() throws IOException {
        // given
        ShellEnvironment windows = new ShellEnvironment.Windows();
        String raw = "C:\\work\\a.txt";
        Path userDir = Files.createDirectories(
                root.resolve("c/Users/me/.claude/file-history").resolve(C1.value()));
        Files.writeString(userDir.resolve(hash(raw) + "@v1"), "old\n");
        Files.createDirectories(root.resolve("c/work"));
        Files.writeString(root.resolve("c/work/a.txt"), "new\n");
        ProviderQuery query = new ProviderQuery(
                windows,
                path(windows, "C:\\Users\\me"),
                Map.of(),
                Map.of(),
                // C:\a\b → <root>/c/a/b
                p -> Optional.of(root.resolve(p.path().substring(0, 1).toLowerCase(Locale.ROOT)
                        + p.path().substring(2).replace('\\', '/'))));

        // when
        FileChange change = source.change(
                query,
                new ChangedFile(CLAUDE, C1, new TouchedFile(path(windows, raw), TouchedFile.Change.EDITED, true)));

        // then
        assertThat(change.summary()).isEqualTo(ChangeSummary.counted(1, 1));
    }

    @Test
    @DisplayName("요약은 스냅샷 · 지금 파일의 크기 · 시각이 그대로면 다시 읽지 않는다")
    void summaryIsCached() throws IOException {
        // given
        backup(FILE, 1, "a\n");
        now("a\nb\n");

        // when
        ChangeSummary first = source.summary(query(), changed(TouchedFile.Change.EDITED));
        int reads = opened.size();
        ChangeSummary again = source.summary(query(), changed(TouchedFile.Change.EDITED));

        // then
        assertThat(first).isEqualTo(ChangeSummary.counted(1, 0));
        assertThat(again).isEqualTo(first);
        assertThat(reads).isEqualTo(2);
        assertThat(opened).hasSize(reads);

        // when — 지금 파일이 바뀌었다
        now("a\nb\nc\n");

        // then
        assertThat(source.summary(query(), changed(TouchedFile.Change.EDITED))).isEqualTo(ChangeSummary.counted(2, 0));
    }

    @Test
    @DisplayName("스냅샷 · 사용자 파일을 고치지 않는다")
    void readOnly() throws IOException {
        // given
        backup(FILE, 1, "a\n");
        Path file = now("b\n");
        long before = Files.getLastModifiedTime(file).toMillis();

        // when
        source.change(query(), changed(TouchedFile.Change.EDITED));

        // then
        assertThat(Files.readString(file)).isEqualTo("b\n");
        assertThat(Files.getLastModifiedTime(file).toMillis()).isEqualTo(before);
        try (var listing = Files.list(history)) {
            assertThat(listing.toList()).hasSize(1);
        }
    }

    @Test
    @DisplayName("읽다 실패한 요약은 기억하지 않는다 — 다음에 다시 읽는다")
    void ioFailureIsNotCached() throws IOException {
        // given
        backup(FILE, 1, "a\n");
        now("a\nb\n");
        failing = true;

        // when
        ChangeSummary failed = source.summary(query(), changed(TouchedFile.Change.EDITED));
        failing = false;
        ChangeSummary again = source.summary(query(), changed(TouchedFile.Change.EDITED));

        // then
        assertThat(failed).isEqualTo(ChangeSummary.of(ChangeSummary.Kind.NO_SNAPSHOT));
        assertThat(again).isEqualTo(ChangeSummary.counted(1, 0));
    }

    private void transcript(String... lines) throws IOException {
        Path file = root.resolve("home/user/.claude/projects/-home-user-work").resolve(C1.value() + ".jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, String.join("\n", lines) + "\n");
    }

    private void scan() {
        source.scan(query(), ConversationScope.of(path(UBUNTU, "/home/user/work")), new ScanSink<>() {
            @Override
            public void found(ArtifactPart part) {}

            @Override
            public boolean cancelled() {
                return false;
            }
        });
    }

    @Test
    @DisplayName("대화 기록의 스냅샷 줄이 적은 판 1 백업을 먼저 쓴다 — 이름이 해시 규칙과 달라도 찾는다")
    void snapshotLineFirst() throws IOException {
        // given
        Files.writeString(history.resolve("custom-name@v1"), "a\nb\n");
        backup(FILE, 1, "unrelated\n");
        now("a\nB\n");
        transcript(
                snapshot(1, Map.of(FILE, "custom-name@v1")),
                call("/home/user/work", "t1", "Edit", FILE),
                updated("/home/user/work", "t1", FILE));
        scan();

        // when
        FileChange change = source.change(query(), changed(TouchedFile.Change.EDITED));

        // then
        assertThat(change.summary()).isEqualTo(ChangeSummary.counted(1, 1));
        assertThat(source.summary(query(), changed(TouchedFile.Change.EDITED))).isEqualTo(ChangeSummary.counted(1, 1));
    }

    @Test
    @DisplayName("스냅샷 줄이 그때 파일이 없었다고(null) 하면 고친 파일도 빈 파일과 비교한다 — 대화 기록의 cwd 기준 상대 경로도 찾는다")
    void snapshotLineAbsentAndRelative() throws IOException {
        // given
        now("x\n");
        Map<String, String> backups = new LinkedHashMap<>();
        backups.put("a.txt", null);
        transcript(
                call("/home/user/work", "t1", "Edit", FILE),
                updated("/home/user/work", "t1", FILE),
                snapshot(1, backups));
        scan();

        // when
        FileChange change = source.change(query(), changed(TouchedFile.Change.EDITED));

        // then
        assertThat(change)
                .isInstanceOfSatisfying(
                        FileChange.Compared.class, c -> assertThat(c.created()).isTrue());
        assertThat(change.summary()).isEqualTo(ChangeSummary.counted(1, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../secret@v1", "..\\secret@v1", "C:secret@v1", "/abs/secret@v1", "missing@v1"})
    @DisplayName("스냅샷 줄의 백업 이름이 폴더 밖 · 절대 경로 · 드라이브를 가리키거나 그런 파일이 없으면 해시 규칙으로 찾는다")
    void snapshotLineUnsafeFallsBack(String name) throws IOException {
        // given
        Files.writeString(root.resolve("home/user/.claude/secret@v1"), "secret\n");
        backup(FILE, 1, "a\n");
        now("a\nb\n");
        transcript(
                snapshot(1, Map.of(FILE, name)),
                call("/home/user/work", "t1", "Edit", FILE),
                updated("/home/user/work", "t1", FILE));
        scan();

        // when
        FileChange change = source.change(query(), changed(TouchedFile.Change.EDITED));

        // then
        assertThat(change.summary()).isEqualTo(ChangeSummary.counted(1, 0));
        assertThat(opened).noneMatch(file -> file.getFileName().toString().equals("secret@v1"));
    }
}
