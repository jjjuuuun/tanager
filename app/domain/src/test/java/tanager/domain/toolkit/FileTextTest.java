package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.FileText.LineEnding;

/** 비교할 파일 내용 풀기(#374): UTF-8 글자만 줄로, 나머지는 이진 · 큰 파일. */
class FileTextTest {

    private static FileText decode(String text) {
        return FileText.decode(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("LF 로 나눈 줄이고, 마지막 줄바꿈 뒤의 빈 줄은 없다")
    void splitsLf() {
        assertThat(decode("a\nb\n")).isEqualTo(new FileText.Text(List.of("a", "b"), LineEnding.LF));
        assertThat(decode("a\nb")).isEqualTo(new FileText.Text(List.of("a", "b"), LineEnding.LF));
        assertThat(decode("a\n\n")).isEqualTo(new FileText.Text(List.of("a", ""), LineEnding.LF));
    }

    @Test
    @DisplayName("CRLF 는 줄 끝의 CR 을 떼어 LF 파일과 같은 줄이 되고, 줄바꿈 종류는 따로 남는다")
    void stripsCrlf() {
        assertThat(decode("a\r\nb\r\n")).isEqualTo(new FileText.Text(List.of("a", "b"), LineEnding.CRLF));
        assertThat(decode("a\r\nb\n")).isEqualTo(new FileText.Text(List.of("a", "b"), LineEnding.MIXED));
        // 줄 가운데의 CR 은 글자다
        assertThat(decode("a\rb")).isEqualTo(new FileText.Text(List.of("a\rb"), LineEnding.NONE));
    }

    @Test
    @DisplayName("빈 파일은 줄이 없고 한글 · BOM 을 풀어 BOM 은 뗀다")
    void emptyAndUnicode() {
        assertThat(decode("")).isEqualTo(new FileText.Text(List.of(), LineEnding.NONE));
        assertThat(decode("\uFEFF한글\n")).isEqualTo(new FileText.Text(List.of("한글"), LineEnding.LF));
    }

    @Test
    @DisplayName("NUL 바이트가 있거나 UTF-8 이 아니면 이진 파일이다")
    void binary() {
        assertThat(FileText.decode(new byte[] {'a', 0, 'b'})).isEqualTo(new FileText.Binary());
        assertThat(FileText.decode(new byte[] {'a', (byte) 0xC3, '(', '\n'})).isEqualTo(new FileText.Binary());
        assertThat(FileText.decode(new byte[] {(byte) 0xFF, (byte) 0xFE})).isEqualTo(new FileText.Binary());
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
