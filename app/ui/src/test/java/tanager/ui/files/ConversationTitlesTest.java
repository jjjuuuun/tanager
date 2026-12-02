package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;

/** 사이드바가 이미 가진 대화 제목 찾기(#330). */
class ConversationTitlesTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ConversationId ID = new ConversationId("c1");

    static ConversationTitles titles(ShellEnvironment env, ConversationId id, Optional<String> title) {
        PastConversation conversation = new PastConversation(
                VisitSource.CLAUDE_CODE, id, WorkspacePath.of(env, "/w").value().orElseThrow(), title, Instant.EPOCH);
        return ConversationTitles.of(Map.of(new ImportOrigin(VisitSource.CLAUDE_CODE, env), List.of(conversation)));
    }

    @Test
    @DisplayName("환경과 대화 ID 가 모두 같은 대화의 제목을 준다 — 제목이 없거나 목록에 없으면 비어 있다")
    void findsByEnvironmentAndId() {
        // given
        ConversationTitles titles = titles(UBUNTU, ID, Optional.of("로그인 고치기"));

        // when · then
        assertThat(titles.of(UBUNTU, ID)).contains("로그인 고치기");
        assertThat(titles.of(new ShellEnvironment.Wsl("Debian"), ID)).isEmpty();
        assertThat(titles.of(UBUNTU, new ConversationId("c2"))).isEmpty();
        assertThat(titles(UBUNTU, ID, Optional.empty()).of(UBUNTU, ID)).isEmpty();
        assertThat(ConversationTitles.NONE.of(UBUNTU, ID)).isEmpty();
    }

    @Test
    @DisplayName("문자열로 바꿔도 제목이 나오지 않는다 — 실수로 로그에 남지 않게")
    void toStringHidesTitles() {
        assertThat(titles(UBUNTU, ID, Optional.of("로그인 고치기")).toString()).doesNotContain("로그인");
    }
}
