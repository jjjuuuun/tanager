package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.FileText.Encoding;
import tanager.domain.toolkit.FileText.Format;
import tanager.domain.toolkit.FileText.LineEnding;

/** 비교할 파일 내용 풀기(#374): UTF-8 · BOM 있는 UTF-16 글자만 줄로, 나머지는 이진 · 큰 파일. */
class FileTextTest {

    private static FileText decode(String text) {
        return FileText.decode(text.getBytes(StandardCharsets.UTF_8));
    }

    private static FileText.Text text(LineEnding ending, Encoding encoding, boolean finalNewline, String... lines) {
        return new FileText.Text(List.of(lines), new Format(ending, encoding, finalNewline));
    }

    private static FileText.Text utf8(LineEnding ending, boolean finalNewline, String... lines) {
        return text(ending, Encoding.UTF_8, finalNewline, lines);
    }

    @Test
    @DisplayName("LF 로 나눈 줄이고, 마지막 줄바꿈 뒤의 빈 줄은 없다 — 마지막 줄바꿈이 있는지는 따로 남는다")
    void splitsLf() {
        assertThat(decode("a\nb\n")).isEqualTo(utf8(LineEnding.LF, true, "a", "b"));
        assertThat(decode("a\nb")).isEqualTo(utf8(LineEnding.LF, false, "a", "b"));
        assertThat(decode("a\n\n")).isEqualTo(utf8(LineEnding.LF, true, "a", ""));
    }

    @Test
    @DisplayName("CRLF 는 줄 끝의 CR 을 떼어 LF 파일과 같은 줄이 되고, 줄바꿈 종류는 따로 남는다")
    void stripsCrlf() {
        assertThat(decode("a\r\nb\r\n")).isEqualTo(utf8(LineEnding.CRLF, true, "a", "b"));
        assertThat(decode("a\r\nb\n")).isEqualTo(utf8(LineEnding.MIXED, true, "a", "b"));
        // 줄 가운데의 CR 은 글자다
        assertThat(decode("a\rb")).isEqualTo(utf8(LineEnding.NONE, false, "a\rb"));
    }

    @Test
    @DisplayName("빈 파일은 줄이 없고 한글을 풀며, UTF-8 BOM 은 떼고 인코딩으로 남긴다")
    void emptyAndUnicode() {
        assertThat(decode("")).isEqualTo(new FileText.Text(List.of(), Format.EMPTY));
        assertThat(decode("\uFEFF한글\n")).isEqualTo(text(LineEnding.LF, Encoding.UTF_8_BOM, true, "한글"));
    }

    @Test
    @DisplayName("BOM 이 있는 UTF-16(LE · BE)은 글자로 풀고, 홀수 바이트 · NUL 글자면 이진이다")
    void utf16() {
        byte[] le = concat(new byte[] {(byte) 0xFF, (byte) 0xFE}, "한\r\nb\r\n".getBytes(StandardCharsets.UTF_16LE));
        byte[] be = concat(new byte[] {(byte) 0xFE, (byte) 0xFF}, "a\nb".getBytes(StandardCharsets.UTF_16BE));

        assertThat(FileText.decode(le)).isEqualTo(text(LineEnding.CRLF, Encoding.UTF_16LE, true, "한", "b"));
        assertThat(FileText.decode(be)).isEqualTo(text(LineEnding.LF, Encoding.UTF_16BE, false, "a", "b"));
        assertThat(FileText.decode(new byte[] {(byte) 0xFF, (byte) 0xFE, 'a'})).isEqualTo(new FileText.Binary());
        assertThat(FileText.decode(new byte[] {(byte) 0xFF, (byte) 0xFE, 0, 0})).isEqualTo(new FileText.Binary());
    }

    private static byte[] concat(byte[] head, byte[] tail) {
        byte[] all = Arrays.copyOf(head, head.length + tail.length);
        System.arraycopy(tail, 0, all, head.length, tail.length);
        return all;
    }

    @Test
    @DisplayName("NUL 바이트가 있거나 UTF-8 이 아니면 이진 파일이다")
    void binary() {
        assertThat(FileText.decode(new byte[] {'a', 0, 'b'})).isEqualTo(new FileText.Binary());
        assertThat(FileText.decode(new byte[] {'a', (byte) 0xC3, '(', '\n'})).isEqualTo(new FileText.Binary());
        assertThat(FileText.decode(new byte[] {(byte) 0xFF, 'a'})).isEqualTo(new FileText.Binary());
    }

    @Test
    @DisplayName("바이트 상한 · 줄 수 상한을 넘으면 큰 파일이다")
    void tooLarge() {
        // given
        byte[] big = new byte[FileText.MAX_BYTES + 1];
        Arrays.fill(big, (byte) 'a');
        String manyLines = "x\n".repeat(FileText.MAX_LINES + 1);

        // when / then
        assertThat(FileText.decode(big)).isEqualTo(new FileText.TooLarge());
        assertThat(decode(manyLines)).isEqualTo(new FileText.TooLarge());
        assertThat(decode("x\n".repeat(FileText.MAX_LINES))).isInstanceOf(FileText.Text.class);
    }
}
