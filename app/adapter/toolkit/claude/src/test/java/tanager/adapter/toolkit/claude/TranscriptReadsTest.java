package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.ClaudeHome.customTitle;
import static tanager.adapter.toolkit.claude.ClaudeHome.toolResult;
import static tanager.adapter.toolkit.claude.ClaudeHome.user;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ConversationScan;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;

/**
 * 다시 읽을 때 같은 기록의 끝부분을 또 열지 않는다(#377) — {@code \\wsl.localhost} 위에서는 파일을 여는 것마다 왕복이다. 끝부분 결과는 (경로, 크기, 수정
 * 시각)으로 기억하고, 앞부분 읽기가 파일 전체를 이미 읽었으면 끝부분을 열지 않는다.
 */
class TranscriptReadsTest {

    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("Ubuntu");
    private static final String ID = "11111111-1111-4111-8111-111111111111";
    private static final String CWD = "/home/dev/alpha";
    private static final Instant T1 = Instant.parse("2026-11-01T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-11-02T10:00:00Z");

    @TempDir
    Path tmp;

    private ClaudeHome home;
    private final List<Path> opened = new ArrayList<>();
    private final FileOpener opener = file -> {
        opened.add(file);
        return new CountingStream(Files.newInputStream(file), new AtomicLong());
    };

    @BeforeEach
    void setUp() {
        home = new ClaudeHome(tmp);
    }

    private PastConversation scan(ClaudeProjectsImporter importer) {
        ConversationScan scan = importer.scan(WSL, home.home()).value().orElseThrow();
        assertThat(scan.conversations()).hasSize(1);
        return scan.conversations().getFirst();
    }

    // 앞부분이 첫 줄에서 멈추고(cwd · 요약) 끝부분은 따로 열어야 하는 크기
    private Path bigConversation(String name) {
        return home.conversation(
                "-home-dev-alpha",
                ID + ".jsonl",
                T1,
                user(CWD, "첫 메시지"),
                toolResult(CWD, "x".repeat(200 * 1024)),
                customTitle(name));
    }

    @Test
    @DisplayName("바뀌지 않은 기록을 다시 읽으면 끝부분은 열지 않는다 — 앞부분만 다시 연다")
    void unchangedFileTailNotReopened() {
        // given
        Path file = bigConversation("기억한 이름");
        ClaudeProjectsImporter importer = new ClaudeProjectsImporter(opener);
        PastConversation first = scan(importer);
        opened.clear();

        // when
        PastConversation again = scan(importer);

        // then
        assertThat(first.customTitle()).contains("기억한 이름");
        assertThat(again.customTitle()).contains("기억한 이름");
        assertThat(opened).containsExactly(file);
    }

    @Test
    @DisplayName("기록이 바뀌면(크기 · 수정 시각) 끝부분을 다시 읽어 새 이름을 본다")
    void changedFileTailReread() throws IOException {
        // given
        Path file = bigConversation("처음 이름");
        ClaudeProjectsImporter importer = new ClaudeProjectsImporter(opener);
        scan(importer);
        Files.writeString(file, customTitle("새 이름") + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        Files.setLastModifiedTime(file, FileTime.from(T2));
        opened.clear();

        // when
        PastConversation again = scan(importer);

        // then
        assertThat(again.customTitle()).contains("새 이름");
        assertThat(opened).containsExactly(file, file);
    }

    @Test
    @DisplayName("앞부분 읽기가 파일 전체를 읽었으면 끝부분을 열지 않고 그 안의 이름을 쓴다")
    void smallFileOpenedOnce() {
        // given
        Path file =
                home.conversation("-home-dev-alpha", ID + ".jsonl", T1, user(CWD, "첫 메시지"), customTitle("작은 기록 이름"));

        // when
        PastConversation c = scan(new ClaudeProjectsImporter(opener));

        // then
        assertThat(c.customTitle()).contains("작은 기록 이름");
        assertThat(opened).containsExactly(file);
    }
}
