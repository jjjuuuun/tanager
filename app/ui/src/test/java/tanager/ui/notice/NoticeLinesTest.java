package tanager.ui.notice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 카드 한 줄 요약 · 시각 · 펼친 문장의 줄바꿈(#391). */
class NoticeLinesTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String PATH = "/tmp/claude-1000/s/abc/def/scratchpad/git_tab2.py";

    private static NoticeEntry entry(String text, Optional<String> path) {
        return new NoticeEntry(1, Instant.EPOCH, NoticeLevel.INFO, text, path, true);
    }

    @Test
    @DisplayName("요약은 경로의 가운데를 줄인다 — 루트와 파일 이름은 남는다")
    void summaryShortensPath() {
        // given
        NoticeEntry entry = entry("실행될 수 있는 파일이라 담긴 폴더를 열었다: " + PATH, Optional.of(PATH));

        // when · then
        assertThat(NoticeLines.summary(entry)).isEqualTo("실행될 수 있는 파일이라 담긴 폴더를 열었다: /tmp/…/git_tab2.py");
    }

    @Test
    @DisplayName("요약은 첫 줄만이다")
    void summaryIsFirstLine() {
        assertThat(NoticeLines.summary(entry("첫 줄\n둘째 줄", Optional.empty()))).isEqualTo("첫 줄");
    }

    @Test
    @DisplayName("경로가 없거나 짧으면 문장 그대로다")
    void summaryWithoutLongPath() {
        assertThat(NoticeLines.summary(entry("문장", Optional.empty()))).isEqualTo("문장");
        assertThat(NoticeLines.summary(entry("열었다: /tmp/a", Optional.of("/tmp/a"))))
                .isEqualTo("열었다: /tmp/a");
    }

    @ParameterizedTest(name = "{0} (지금 {1}) → {2}")
    @CsvSource({
        "2026-12-04T05:07:00Z, 2026-12-04T09:00:00Z, 14:07",
        "2026-12-03T05:07:00Z, 2026-12-04T09:00:00Z, 12.03 14:07",
        "2025-12-31T05:07:00Z, 2026-12-04T09:00:00Z, 25.12.31 14:07",
    })
    @DisplayName("시각은 오늘이면 시:분, 올해 다른 날이면 월.일 시:분, 다른 해면 연.월.일 시:분")
    void time(String at, String now, String shown) {
        assertThat(NoticeLines.time(Instant.parse(at), Instant.parse(now), SEOUL))
                .isEqualTo(shown);
    }

    @Test
    @DisplayName("펼친 문장은 낱말 사이에서 줄을 바꾸고, 폭보다 긴 낱말(경로)은 폭에 맞춰 쪼갠다")
    void wrapSplitsLongWords() {
        // when — 글자 하나를 폭 1 로 잰다
        var lines = NoticeLines.wrap("열었다: abcdefghij", 4, String::length);

        // then
        assertThat(lines).containsExactly("열었다:", "abcd", "efgh", "ij");
    }

    @Test
    @DisplayName("줄바꿈 문자는 그대로 줄을 나눈다")
    void wrapKeepsNewlines() {
        assertThat(NoticeLines.wrap("ab\ncd", 10, String::length)).containsExactly("ab", "cd");
    }
}
