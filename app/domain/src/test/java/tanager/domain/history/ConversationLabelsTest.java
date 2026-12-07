package tanager.domain.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.shared.Result;

/** Tanager 가 대화에 붙이는 이름 · 보관(#377). 대화 파일은 건드리지 않고 이 값만 저장한다. */
class ConversationLabelsTest {

    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("Ubuntu");
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ConversationId ID = new ConversationId("c1");
    private static final ConversationKey KEY = new ConversationKey(new ImportOrigin(VisitSource.CLAUDE_CODE, WSL), ID);

    @Test
    @DisplayName("대화의 키는 (출처, cwd 의 환경, ID) — 다른 환경의 같은 ID 는 다른 대화다")
    void keyIncludesEnvironment() {
        // given
        PastConversation inWsl = new PastConversation(
                VisitSource.CLAUDE_CODE,
                ID,
                WorkspacePath.of(WSL, "/home/me").value().orElseThrow(),
                Optional.empty(),
                Instant.EPOCH);
        PastConversation inWindows = new PastConversation(
                VisitSource.CLAUDE_CODE,
                ID,
                WorkspacePath.of(WIN, "C:\\work").value().orElseThrow(),
                Optional.empty(),
                Instant.EPOCH);

        // when / then
        assertThat(inWsl.key()).isEqualTo(KEY);
        assertThat(inWindows.key()).isNotEqualTo(inWsl.key());
    }

    @Test
    @DisplayName("이름을 붙이면 앞뒤 공백을 벗겨 담는다")
    void renameStrips() {
        // when
        Result<ConversationLabels, HistoryError> result =
                ConversationLabels.empty().rename(KEY, Optional.of("  로그인 버그 "));

        // then
        assertThat(result.value().orElseThrow().of(KEY).name()).contains(new Alias("로그인 버그"));
    }

    @Test
    @DisplayName("빈 이름 · 공백뿐인 이름 · empty 는 이름을 지운다 — 다른 이름으로 돌아간다")
    void blankNameClears() {
        // given
        ConversationLabels named = ConversationLabels.empty()
                .rename(KEY, Optional.of("이름"))
                .value()
                .orElseThrow();

        // when / then
        for (Optional<String> raw : java.util.List.of(Optional.<String>empty(), Optional.of(""), Optional.of("  \t"))) {
            ConversationLabels cleared = named.rename(KEY, raw).value().orElseThrow();
            assertThat(cleared.of(KEY).name()).isEmpty();
            assertThat(cleared.labels()).isEmpty();
        }
    }

    @Test
    @DisplayName("너무 긴 이름 · 제어 문자가 든 이름은 거부하고 그대로 둔다")
    void invalidNameRejected() {
        // when
        Result<ConversationLabels, HistoryError> tooLong =
                ConversationLabels.empty().rename(KEY, Optional.of("가".repeat(Alias.MAX_CODE_POINTS + 1)));
        Result<ConversationLabels, HistoryError> control =
                ConversationLabels.empty().rename(KEY, Optional.of("줄\n바꿈"));

        // then
        assertThat(tooLong.error())
                .contains(new HistoryError.InvalidAlias("가".repeat(Alias.MAX_CODE_POINTS + 1), AliasProblem.TOO_LONG));
        assertThat(control.error()).containsInstanceOf(HistoryError.InvalidAlias.class);
    }

    @Test
    @DisplayName("보관하고 꺼낼 수 있고, 이름과 보관은 서로를 지우지 않는다")
    void archiveKeepsName() {
        // given
        ConversationLabels named = ConversationLabels.empty()
                .rename(KEY, Optional.of("이름"))
                .value()
                .orElseThrow();

        // when
        ConversationLabels archived = named.archive(KEY, true);
        ConversationLabels restored = archived.archive(KEY, false);

        // then
        assertThat(archived.of(KEY)).isEqualTo(new ConversationLabel(Optional.of(new Alias("이름")), true));
        assertThat(restored.of(KEY)).isEqualTo(new ConversationLabel(Optional.of(new Alias("이름")), false));
    }

    @Test
    @DisplayName("이름도 없고 보관도 안 한 대화는 담지 않는다 — 같은 상태는 한 모양")
    void emptyLabelsAreDropped() {
        // when
        ConversationLabels archivedThenRestored =
                ConversationLabels.empty().archive(KEY, true).archive(KEY, false);

        // then
        assertThat(archivedThenRestored).isEqualTo(ConversationLabels.empty());
        assertThat(archivedThenRestored.of(KEY)).isEqualTo(ConversationLabel.NONE);
        assertThat(new ConversationLabels(Map.of(KEY, ConversationLabel.NONE))).isEqualTo(ConversationLabels.empty());
    }

    @Test
    @DisplayName("같은 ID 라도 환경이 다르면 따로 기억한다")
    void otherEnvironmentIsSeparate() {
        // given
        ConversationKey windows = new ConversationKey(new ImportOrigin(VisitSource.CLAUDE_CODE, WIN), ID);

        // when
        ConversationLabels labels = ConversationLabels.empty().archive(KEY, true);

        // then
        assertThat(labels.of(KEY).archived()).isTrue();
        assertThat(labels.of(windows).archived()).isFalse();
    }

    @Test
    @DisplayName("키 · 표시 정보는 null 을 받지 않는다")
    void rejectsNull() {
        assertThatThrownBy(() -> new ConversationKey(null, ID)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ConversationLabel(null, false)).isInstanceOf(NullPointerException.class);
    }
}
