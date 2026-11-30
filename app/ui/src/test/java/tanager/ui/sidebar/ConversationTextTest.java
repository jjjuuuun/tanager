package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;

/** 대화 줄의 글자 — 요약 · 검색 강조 · 앞 자르기 · 끝 말줄임(순수, #219, ADR-0006 개정 #203). */
class ConversationTextTest {
    private static final WorkspacePath A = WorkspacePath.of(new ShellEnvironment.Wsl("Ubuntu"), "/home/me/a")
            .value()
            .orElseThrow();
    // 글자마다 폭 10
    private static final ToIntFunction<String> TEN = s -> s.length() * 10;

    private static PastConversation talk(Optional<String> title) {
        return new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId("c1"), A, title, Instant.parse("2026-11-27T00:00:00Z"));
    }

    @Test
    @DisplayName("요약이 있으면 요약, 없으면 '(제목 없음)' 키의 글자다")
    void summaryOrUntitled() {
        // when · then
        assertThat(ConversationText.summary(talk(Optional.of("로그인 고치기")))).isEqualTo("로그인 고치기");
        assertThat(ConversationText.summary(talk(Optional.empty()))).isEqualTo("(제목 없음)");
    }

    @Test
    @DisplayName("검색어는 대소문자 없이 요약에서 찾고, 빈 검색어 · 없는 검색어는 강조가 없다")
    void findIgnoresCase() {
        // when · then
        assertThat(ConversationText.find("Fix LOGIN flow", " login ")).contains(new ConversationText.Highlight(4, 9));
        assertThat(ConversationText.find("Fix LOGIN flow", "  ")).isEmpty();
        assertThat(ConversationText.find("Fix LOGIN flow", "logout")).isEmpty();
    }

    @Test
    @DisplayName("맞은 곳이 앞 12자 뒤면 앞을 '…' 로 잘라 맞은 곳이 보이게 한다 — 강조 위치도 옮긴다")
    void cutsFrontBeforeLateMatch() {
        // given: '로그인' 은 20번째 글자부터
        String text = "아주 긴 요약의 앞부분이 여기까지 이어지고 로그인 이야기";
        int start = text.indexOf("로그인");
        ConversationText.Line line =
                new ConversationText.Line(text, Optional.of(new ConversationText.Highlight(start, start + 3)));

        // when
        ConversationText.Line shown = ConversationText.revealMatch(line);

        // then
        assertThat(shown.text()).startsWith("…").endsWith("로그인 이야기");
        ConversationText.Highlight moved = shown.highlight().orElseThrow();
        assertThat(shown.text().substring(moved.start(), moved.end())).isEqualTo("로그인");
        assertThat(moved.start()).isLessThanOrEqualTo(12);
    }

    @Test
    @DisplayName("맞은 곳이 앞 12자 안이면 자르지 않는다")
    void keepsFrontForEarlyMatch() {
        // given
        ConversationText.Line line =
                new ConversationText.Line("로그인 화면 고치기", Optional.of(new ConversationText.Highlight(0, 3)));

        // when · then
        assertThat(ConversationText.revealMatch(line)).isEqualTo(line);
    }

    @Test
    @DisplayName("폭을 넘으면 끝을 '…' 로 줄이고, 잘린 강조는 보이는 데까지만 남는다")
    void fitsWidthWithEllipsis() {
        // given
        ConversationText.Line line =
                new ConversationText.Line("abcdefghij", Optional.of(new ConversationText.Highlight(4, 9)));

        // when
        ConversationText.Line fitted = ConversationText.fit(line, 70, TEN);
        ConversationText.Line roomy = ConversationText.fit(line, 100, TEN);
        ConversationText.Line hiddenMatch = ConversationText.fit(line, 40, TEN);

        // then
        assertThat(fitted.text()).isEqualTo("abcdef…");
        assertThat(fitted.highlight()).contains(new ConversationText.Highlight(4, 6));
        assertThat(roomy).isEqualTo(line);
        assertThat(hiddenMatch.text()).isEqualTo("abc…");
        assertThat(hiddenMatch.highlight()).isEmpty();
    }

    @Test
    @DisplayName("한 글자도 들어가지 않는 폭이면 '…' 만 남는다")
    void tinyWidth() {
        // when · then
        assertThat(ConversationText.fit(new ConversationText.Line("abc", Optional.empty()), 5, TEN)
                        .text())
                .isEqualTo("…");
    }
}
