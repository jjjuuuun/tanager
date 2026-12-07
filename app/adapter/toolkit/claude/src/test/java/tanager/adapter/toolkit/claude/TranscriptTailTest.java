package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.adapter.toolkit.claude.ClaudeHome.customTitle;
import static tanager.adapter.toolkit.claude.ClaudeHome.toolResult;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 기록 끝 창의 경계(#377) — 창이 줄 시작 · 줄 가운데 · 글자 가운데에서 시작할 때. 합성 줄만 쓴다. */
class TranscriptTailTest {

    private static final String CWD = "/home/dev/alpha";

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static Optional<String> read(byte[] content) throws IOException {
        return TranscriptTail.customTitle(new ByteArrayInputStream(content), content.length);
    }

    // 앞에 prefix 바이트가 있을 때 끝 창이 정확히 windowStart 에서 시작하도록 마지막 줄을 늘린다
    private static String lastLine(int windowStart, int prefix, String eol) {
        int base = utf8(toolResult(CWD, "") + eol).length;
        int pad = TranscriptTail.MAX_BYTES - (prefix - windowStart) - base;
        return toolResult(CWD, "z".repeat(pad)) + eol;
    }

    @Test
    @DisplayName("창이 이름 줄의 시작에 딱 맞으면 그 줄을 읽는다")
    void windowAtLineStartKeepsLine() throws IOException {
        // given 앞 줄 + 이름 줄 + 마지막 줄, 창 시작 = 이름 줄 시작
        String before = toolResult(CWD, "y".repeat(TranscriptTail.MAX_BYTES)) + "\n";
        int start = utf8(before).length;
        String named = customTitle("딱 맞은 이름");
        byte[] content = utf8(before + named + "\n" + lastLine(start, utf8(before + named + "\n").length, "\n"));

        // when / then
        assertThat(content.length - TranscriptTail.MAX_BYTES).isEqualTo(start);
        assertThat(read(content)).contains("딱 맞은 이름");
    }

    @Test
    @DisplayName("창이 줄 가운데에서 시작하면 잘린 뒷부분에 custom-title 이 있어도 읽지 않는다")
    void cutFragmentWithMarkIgnored() throws IOException {
        // given 다른 줄 안에 이름 모양 객체가 들었고, 창이 그 객체 바로 앞에서 시작한다
        String inner = "{\"type\":\"custom-title\",\"customTitle\":\"가짜\"}";
        String host =
                "{\"type\":\"user\",\"pad\":\"" + "y".repeat(TranscriptTail.MAX_BYTES) + "\",\"x\":" + inner + "}";
        int start = utf8(host).length - utf8(inner + "}").length;
        String last = lastLine(start, utf8(host + "\n").length, "\n");
        byte[] content = utf8(host + "\n" + last);

        // when / then
        assertThat(content.length - TranscriptTail.MAX_BYTES).isEqualTo(start);
        assertThat(read(content)).isEmpty();
    }

    @Test
    @DisplayName("CRLF 줄바꿈도 읽고, 이름에 \\r 이 붙지 않는다 — 창이 CRLF 바로 뒤에서 시작해도 그 줄을 읽는다")
    void crlfLines() throws IOException {
        // given
        String before = toolResult(CWD, "y".repeat(TranscriptTail.MAX_BYTES)) + "\r\n";
        int start = utf8(before).length;
        String named = customTitle("윈도 줄바꿈");
        byte[] content = utf8(before + named + "\r\n" + lastLine(start, utf8(before + named + "\r\n").length, "\r\n"));

        // when / then
        assertThat(content.length - TranscriptTail.MAX_BYTES).isEqualTo(start);
        assertThat(read(content)).contains("윈도 줄바꿈");
    }

    @Test
    @DisplayName("창이 한글 글자 가운데에서 시작하면 그 조각 줄은 버리고 다음 줄의 이름을 읽는다")
    void windowInsideUtf8Character() throws IOException {
        // given 앞 줄이 한글로 끝나고, 창이 마지막 글자(3바이트)의 둘째 바이트에서 시작한다
        String before = toolResult(CWD, "가".repeat(TranscriptTail.MAX_BYTES / 2)) + "\n";
        String named = customTitle("다음 줄 이름");
        String tail = named + "\n";
        int start = utf8(before).length - utf8(before.substring(before.lastIndexOf('가'))).length + 1;
        // 창 크기를 맞추려고 마지막에 줄을 붙인다
        String last = lastLine(start, utf8(before + tail).length, "\n");
        byte[] content = utf8(before + tail + last);

        // when / then
        assertThat(content.length - TranscriptTail.MAX_BYTES).isEqualTo(start);
        assertThat(read(content)).contains("다음 줄 이름");
    }
}
