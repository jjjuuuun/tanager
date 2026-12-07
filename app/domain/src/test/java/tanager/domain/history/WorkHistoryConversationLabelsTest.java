package tanager.domain.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 이력 애그리거트가 대화 이름 · 보관(#377)을 함께 들고, 다른 연산이 그것을 잃지 않는다. */
class WorkHistoryConversationLabelsTest {

    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("U");
    private static final Instant T = Instant.parse("2026-11-01T00:00:00Z");
    private static final WorkspacePath A = WorkspacePath.of(WSL, "/a").value().orElseThrow();
    private static final WorkspacePath B = WorkspacePath.of(WSL, "/b").value().orElseThrow();
    private static final ConversationKey KEY =
            new ConversationKey(new ImportOrigin(VisitSource.CLAUDE_CODE, WSL), new ConversationId("c1"));

    private static WorkHistory labelled() {
        return WorkHistory.empty(HistoryPolicy.DEFAULT)
                .recordVisit(A, T)
                .renameConversation(KEY, Optional.of("이름"))
                .value()
                .orElseThrow()
                .archiveConversation(KEY, true);
    }

    @Test
    @DisplayName("빈 이력에는 대화 표시 정보가 없다")
    void emptyHasNoLabels() {
        assertThat(WorkHistory.empty(HistoryPolicy.DEFAULT).conversationLabels())
                .isEqualTo(ConversationLabels.empty());
    }

    @Test
    @DisplayName("이름을 바꾸고 보관하면 이력에 남는다")
    void renameAndArchive() {
        // when
        ConversationLabel label = labelled().conversationLabels().of(KEY);

        // then
        assertThat(label).isEqualTo(new ConversationLabel(Optional.of(new Alias("이름")), true));
    }

    @Test
    @DisplayName("틀린 이름은 거부하고 이력은 그대로다")
    void invalidNameRejected() {
        // when
        var result = labelled().renameConversation(KEY, Optional.of("a\u0000b"));

        // then
        assertThat(result.error()).containsInstanceOf(HistoryError.InvalidAlias.class);
    }

    @Test
    @DisplayName("방문 · 고정 · 별칭 · 숨김 · 잊기 · 정책 · 가져오기는 대화 표시 정보를 잃지 않는다")
    void otherOperationsKeepLabels() {
        // given
        WorkHistory h = labelled();
        ConversationLabels expected = h.conversationLabels();

        // when
        List<WorkHistory> results = List.of(
                h.recordVisit(B, T.plusSeconds(1)),
                h.pin(A, true).value().orElseThrow(),
                h.alias(A, Optional.of("별칭")).value().orElseThrow(),
                h.hide(A, true).value().orElseThrow(),
                h.forget(A).value().orElseThrow(),
                h.withPolicy(new HistoryPolicy(1, List.of())),
                h.importVisits(new ImportBatch(VisitSource.CLAUDE_CODE, WSL, T, List.of(new ImportedVisit(B, T, T)))));

        // then
        assertThat(results).allSatisfy(r -> assertThat(r.conversationLabels()).isEqualTo(expected));
    }

    @Test
    @DisplayName("저장된 표시 정보로 이력을 되살린다")
    void restoreWithLabels() {
        // given
        ConversationLabels labels = labelled().conversationLabels();

        // when
        WorkHistory restored = WorkHistory.restore(
                List.of(VisitedDirectory.firstVisit(A, T)), HistoryPolicy.DEFAULT, Map.of(), labels);

        // then
        assertThat(restored.conversationLabels()).isEqualTo(labels);
    }
}
