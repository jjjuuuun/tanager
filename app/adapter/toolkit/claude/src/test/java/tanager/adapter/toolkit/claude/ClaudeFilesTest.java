package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Claude Code 의 프로젝트 폴더 이름 인코딩(#379). */
class ClaudeFilesTest {

    @Test
    @DisplayName("영문 · 숫자 밖의 글자는 UTF-16 단위마다 - 하나 — 한글 한 자는 -, 서로게이트 쌍(이모지)은 -- 다(Claude Code 의 JS 와 같다)")
    void encodesPerUtf16Unit() {
        // when / then
        assertThat(ClaudeFiles.encoded("/a/한b")).isEqualTo("-a--b");
        assertThat(ClaudeFiles.encoded("/a/\uD83D\uDE00b")).isEqualTo("-a---b");
        assertThat(ClaudeFiles.encoded("C:\\Work")).isEqualTo("C--Work");
    }

    @Test
    @DisplayName("200자 넘는 이름은 UTF-16 단위로 앞 200자가 같으면 같은 폴더 후보다")
    void truncatedNamesCompareUtf16Prefix() {
        // given — 서로게이트 쌍이 199 · 200 번째 글자다
        String path = "/" + "x".repeat(197) + "\uD83D\uDE00" + "tail".repeat(10);
        String prefix = ClaudeFiles.encoded(path).substring(0, ClaudeFiles.MAX_NAME);

        // then
        assertThat(prefix).endsWith("--");
        assertThat(ClaudeFiles.names(prefix + "-h4sh", path)).isTrue();
    }
}
