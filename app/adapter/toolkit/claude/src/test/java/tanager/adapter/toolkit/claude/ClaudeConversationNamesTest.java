package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.ClaudeHome.assistant;
import static tanager.adapter.toolkit.claude.ClaudeHome.customTitle;
import static tanager.adapter.toolkit.claude.ClaudeHome.toolResult;
import static tanager.adapter.toolkit.claude.ClaudeHome.user;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * Claude Code {@code /rename} 이름 읽기(#377). 이름은 대화 기록에 {@code custom-title} 줄로 쌓이고 마지막 줄이 이긴다. 앞부분과 끝부분(끝
 * {@link TranscriptTail#MAX_BYTES})만 읽고 기록은 쓰지 않는다.
 */
class ClaudeConversationNamesTest {

    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("Ubuntu");
    private static final String ID = "11111111-1111-4111-8111-111111111111";
    private static final String CWD = "/home/dev/alpha";
    private static final Instant T1 = Instant.parse("2026-11-01T10:00:00Z");

    @TempDir
    Path tmp;

    private ClaudeHome home;

    @BeforeEach
    void setUp() {
        home = new ClaudeHome(tmp);
    }

    private PastConversation only() {
        ConversationScan scan =
                new ClaudeProjectsImporter().scan(WSL, home.home()).value().orElseThrow();
        assertThat(scan.conversations()).hasSize(1);
        return scan.conversations().getFirst();
    }

    @Test
    @DisplayName("/rename 줄이 없으면 이름이 없고 제목은 첫 메시지 요약이다")
    void noCustomTitle() {
        // given
        home.conversation("-home-dev-alpha", ID + ".jsonl", T1, user(CWD, "첫 메시지"), assistant(CWD));

        // when
        PastConversation c = only();

        // then
        assertThat(c.customTitle()).isEmpty();
        assertThat(c.shownTitle()).contains("첫 메시지");
    }

    @Test
    @DisplayName("대화 끝의 /rename 이름을 읽는다 — 여러 번 바꿨으면 마지막 것")
    void lastCustomTitleWins() {
        // given
        home.conversation(
                "-home-dev-alpha",
                ID + ".jsonl",
                T1,
                user(CWD, "첫 메시지"),
                customTitle("처음 이름"),
                assistant(CWD),
                customTitle("로그인 버그"),
                assistant(CWD));

        // when
        PastConversation c = only();

        // then
        assertThat(c.customTitle()).contains("로그인 버그");
        assertThat(c.title()).contains("첫 메시지");
    }

    @Test
    @DisplayName("이름의 줄바꿈 · 제어 문자는 요약 규칙대로 접고 지운다")
    void customTitleIsSummarized() {
        // given
        home.conversation("-home-dev-alpha", ID + ".jsonl", T1, user(CWD, "m"), customTitle("  로그인\n\u001b버그  "));

        // when / then
        assertThat(only().customTitle()).contains("로그인 버그");
    }

    @Test
    @DisplayName("마지막 /rename 이 빈 이름이면 이름이 없다(지웠다)")
    void blankLastTitleClears() {
        // given
        home.conversation("-home-dev-alpha", ID + ".jsonl", T1, user(CWD, "m"), customTitle("이름"), customTitle("  "));

        // when / then
        assertThat(only().customTitle()).isEmpty();
    }

    @Test
    @DisplayName("끝부분 상한에 걸쳐 잘린 첫 줄은 버린다 — 잘린 조각을 이름으로 읽지 않는다")
    void cutLineIgnored() {
        // given 끝부분 창이 이름 줄 가운데에서 시작하도록 마지막 줄 길이를 맞춘다
        String named = customTitle("잘린 이름");
        int namedBytes = bytes(named) + 1;
        int lastBase = bytes(toolResult(CWD, "")) + 1;
        String last = toolResult(CWD, "z".repeat(TranscriptTail.MAX_BYTES - namedBytes / 2 - lastBase));
        home.conversation(
                "-home-dev-alpha",
                ID + ".jsonl",
                T1,
                user(CWD, "m"),
                toolResult(CWD, "y".repeat(TranscriptTail.MAX_BYTES * 2)),
                named,
                last);

        // when / then
        assertThat(only().customTitle()).isEmpty();
    }

    @Test
    @DisplayName("끝부분 창 안에 온전히 든 이름 줄은 읽는다")
    void wholeLineInsideTailRead() {
        // given 이름 줄 바로 앞에서 창이 시작한다
        String named = customTitle("온전한 이름");
        int namedBytes = bytes(named) + 1;
        int lastBase = bytes(toolResult(CWD, "")) + 1;
        String last = toolResult(CWD, "z".repeat(TranscriptTail.MAX_BYTES - namedBytes - lastBase - 10));
        home.conversation(
                "-home-dev-alpha",
                ID + ".jsonl",
                T1,
                user(CWD, "m"),
                toolResult(CWD, "y".repeat(TranscriptTail.MAX_BYTES * 2)),
                named,
                last);

        // when / then
        assertThat(only().customTitle()).contains("온전한 이름");
    }

    @Test
    @DisplayName("큰 대화도 앞 1MB 와 끝부분만 읽는다 — 끝부분은 상한을 넘게 읽지 않는다")
    void readsOnlyHeadAndTail() throws IOException {
        // given 6MB 대화, 끝에 이름
        List<String> lines = new ArrayList<>();
        lines.add(user(CWD, "m"));
        for (int i = 0; i < 6; i++) {
            lines.add(toolResult(CWD, "x".repeat(1024 * 1024)));
        }
        lines.add(customTitle("끝 이름"));
        home.conversation("-home-dev-alpha", ID + ".jsonl", T1, lines.toArray(String[]::new));
        List<AtomicLong> counts = new ArrayList<>();
        FileOpener opener = f -> {
            AtomicLong count = new AtomicLong();
            counts.add(count);
            return new CountingStream(Files.newInputStream(f), count);
        };

        // when
        ConversationScan scan = new ClaudeProjectsImporter(opener)
                .scan(WSL, home.home())
                .value()
                .orElseThrow();

        // then
        assertThat(scan.conversations().getFirst().customTitle()).contains("끝 이름");
        assertThat(counts).hasSize(2);
        assertThat(counts.get(0).get()).isLessThanOrEqualTo(TranscriptHead.MAX_BYTES);
        // 창 바로 앞 1바이트로 창이 줄 시작인지 본다
        assertThat(counts.get(1).get()).isLessThanOrEqualTo(TranscriptTail.MAX_BYTES + 1L);
    }

    private static int bytes(String line) {
        return line.getBytes(StandardCharsets.UTF_8).length;
    }
}
