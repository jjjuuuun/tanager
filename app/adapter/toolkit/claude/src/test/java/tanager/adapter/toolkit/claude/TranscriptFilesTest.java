package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static tanager.adapter.toolkit.claude.Transcripts.call;
import static tanager.adapter.toolkit.claude.Transcripts.created;
import static tanager.adapter.toolkit.claude.Transcripts.done;
import static tanager.adapter.toolkit.claude.Transcripts.failed;
import static tanager.adapter.toolkit.claude.Transcripts.snapshot;
import static tanager.adapter.toolkit.claude.Transcripts.updated;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.TouchedFile.Change;

/** 대화 기록에서 만든 · 고친 파일 뽑기(FR-TK-12, #330). 기록은 모두 합성이다. */
class TranscriptFilesTest {
    private static final String CWD = "/home/user/work";

    private static TranscriptFiles read(TranscriptFiles from, byte[] all) throws IOException {
        ByteArrayInputStream in = new ByteArrayInputStream(all);
        in.skipNBytes(from.offset());
        return from.resume(in, () -> false);
    }

    private static byte[] bytes(String... lines) {
        return (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static TranscriptFiles read(String... lines) throws IOException {
        return read(TranscriptFiles.EMPTY, bytes(lines));
    }

    @Test
    @DisplayName("성공한 Write · Edit · MultiEdit · NotebookEdit 의 경로를 새로 만듦 · 고침으로 나눈다 — 나중에 손댄 것이 뒤다")
    void createdAndEdited() throws IOException {
        // when
        TranscriptFiles files = read(
                call(CWD, "t1", "Write", "/w/new.txt"),
                created(CWD, "t1", "/w/new.txt"),
                call(CWD, "t2", "Edit", "/w/old.txt"),
                updated(CWD, "t2", "/w/old.txt"),
                call(CWD, "t3", "Write", "/w/typed.txt"),
                done(CWD, "t3", "synthetic", Optional.of("create")),
                call(CWD, "t4", "Write", "/w/over.txt"),
                done(CWD, "t4", "synthetic", Optional.of("update")),
                call(CWD, "t5", "NotebookEdit", "/w/n.ipynb"),
                done(CWD, "t5", "Updated cell", Optional.empty()),
                call(CWD, "t6", "Edit", "/w/new.txt"),
                updated(CWD, "t6", "/w/new.txt"));

        // then
        assertThat(files.files())
                .containsExactly(
                        entry("/w/old.txt", Change.EDITED),
                        entry("/w/typed.txt", Change.CREATED),
                        entry("/w/over.txt", Change.EDITED),
                        entry("/w/n.ipynb", Change.EDITED),
                        entry("/w/new.txt", Change.CREATED));
        assertThat(files.cwd()).contains(CWD);
        assertThat(files.pending()).isEmpty();
    }

    @Test
    @DisplayName("실패 · 결과 없음 · 다른 도구 · 같은 호출을 담은 다른 종류의 줄 · 깨진 줄 · 모르는 모양은 세지 않는다")
    void skipsWhatIsNotCertain() throws IOException {
        // when
        TranscriptFiles files = read(
                "{ broken \"tool_use\" \"file_path\"",
                "[\"tool_use\", \"file_path\"]",
                call(CWD, "t1", "Write", "/w/failed.txt"),
                failed(CWD, "t1"),
                call(CWD, "t2", "Read", "/w/read.txt"),
                done(CWD, "t2", "synthetic", Optional.empty()),
                call(CWD, "t3", "Write", "/w/echo.txt").replace("\"assistant\"", "\"api-request-blob\""),
                created(CWD, "t3", "/w/echo.txt"),
                "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"tool_use\",\"id\":5,\"name\":\"Write\","
                        + "\"input\":{\"file_path\":[]}}]}}",
                call(CWD, "t6", "Write", "/w/waiting.txt"));

        // then
        assertThat(files.files()).isEmpty();
        assertThat(files.pending()).containsOnlyKeys("t6");
    }

    @Test
    @DisplayName("쓰는 중인 마지막 줄은 남기고, 다음에는 이어 읽어 결과가 온 호출을 마저 센다")
    void resumesAfterAppend() throws IOException {
        // given
        byte[] complete = bytes(call(CWD, "t1", "Write", "/w/a.txt"), created(CWD, "t1", "/w/a.txt"));
        byte[] cut = java.util.Arrays.copyOf(complete, complete.length - 20);

        // when
        TranscriptFiles first = read(TranscriptFiles.EMPTY, cut);
        TranscriptFiles second = read(first, complete);

        // then
        assertThat(first.files()).isEmpty();
        assertThat(first.offset()).isLessThan(cut.length);
        assertThat(second.files()).containsExactly(entry("/w/a.txt", Change.CREATED));
        assertThat(second.offset()).isEqualTo(complete.length);
    }

    @Test
    @DisplayName("읽는 조각보다 긴 줄을 잇고, 상한보다 긴 줄은 버린 뒤 다음 줄부터 다시 읽는다")
    void longLines() throws IOException {
        // given
        String padded = call(CWD, "t1", "Write", "/w/a.txt").replace(Transcripts.SECRET, "x".repeat(300_000));
        String tooLong =
                call(CWD, "t2", "Write", "/w/b.txt").replace(Transcripts.SECRET, "x".repeat(TranscriptFiles.MAX_LINE));
        byte[] all = bytes(
                padded,
                created(CWD, "t1", "/w/a.txt"),
                tooLong,
                created(CWD, "t2", "/w/b.txt"),
                call(CWD, "t3", "Edit", "/w/c.txt"),
                updated(CWD, "t3", "/w/c.txt"));

        // when
        TranscriptFiles files = read(TranscriptFiles.EMPTY, all);

        // then
        assertThat(files.files().keySet()).containsExactly("/w/a.txt", "/w/c.txt");
        assertThat(files.offset()).isEqualTo(all.length);
    }

    @Test
    @DisplayName("취소하면 바로 멈추고 읽은 줄까지만 남긴다")
    void cancels() throws IOException {
        // when
        TranscriptFiles files = TranscriptFiles.EMPTY.resume(
                new ByteArrayInputStream(bytes(call(CWD, "t1", "Write", "/w/a.txt"))), () -> true);

        // then
        assertThat(files).isEqualTo(TranscriptFiles.EMPTY);
    }

    @Test
    @DisplayName("결과에 파일 내용은 남지 않는다")
    void keepsNoContent() throws IOException {
        assertThat(read(call(CWD, "t1", "Write", "/w/a.txt"), created(CWD, "t1", "/w/a.txt"))
                        .toString())
                .doesNotContain(Transcripts.SECRET);
    }

    @Test
    @DisplayName("되감기 스냅샷 줄에서 경로마다 판 1 의 백업 이름을 처음 것만 모은다 — null 은 그때 파일이 없었다는 뜻이다")
    void firstBackups() throws IOException {
        // given
        Map<String, String> first = new LinkedHashMap<>();
        first.put("/w/a.txt", "aaaa@v1");
        first.put("/w/new.txt", null);
        Map<String, String> later = new LinkedHashMap<>();
        later.put("/w/a.txt", "bbbb@v1");
        later.put("rel/b.txt", "cccc@v1");

        // when
        TranscriptFiles files = read(
                snapshot(1, first),
                snapshot(2, Map.of("/w/a.txt", "aaaa@v2", "/w/late.txt", "dddd@v2")),
                snapshot(1, later));

        // then
        assertThat(files.firstBackups())
                .containsOnly(
                        entry("/w/a.txt", Optional.of("aaaa@v1")),
                        entry("/w/new.txt", Optional.empty()),
                        entry("rel/b.txt", Optional.of("cccc@v1")));
        assertThat(files.files()).isEmpty();
    }

    @Test
    @DisplayName("이어 읽어도 앞서 모은 백업 이름은 남는다")
    void firstBackupsResume() throws IOException {
        // given
        byte[] head = bytes(snapshot(1, Map.of("/w/a.txt", "aaaa@v1")));

        // when
        TranscriptFiles first = read(TranscriptFiles.EMPTY, head);
        byte[] all = (new String(head, StandardCharsets.UTF_8) + snapshot(1, Map.of("/w/b.txt", "bbbb@v1")) + "\n")
                .getBytes(StandardCharsets.UTF_8);
        TranscriptFiles next = read(first, all);

        // then
        assertThat(next.firstBackups())
                .containsOnly(entry("/w/a.txt", Optional.of("aaaa@v1")), entry("/w/b.txt", Optional.of("bbbb@v1")));
    }

    @Test
    @DisplayName("백업 이름이 null 일 때만 그때 없던 파일이다 — 키가 없거나 다른 모양이면 모르는 것으로 둔다")
    void backupNameMustBeNullOrText() throws IOException {
        // when
        TranscriptFiles files = read("{\"type\":\"file-history-snapshot\",\"snapshot\":{\"trackedFileBackups\":{"
                + "\"/w/missing.txt\":{\"version\":1},"
                + "\"/w/number.txt\":{\"backupFileName\":5,\"version\":1},"
                + "\"/w/object.txt\":{\"backupFileName\":{\"x\":1},\"version\":1},"
                + "\"/w/absent.txt\":{\"backupFileName\":null,\"version\":1}}}}");

        // then
        assertThat(files.firstBackups()).containsOnly(entry("/w/absent.txt", Optional.empty()));
    }
}
