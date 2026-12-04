package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** 산출물 값(FR-TK-12, #330). */
class ArtifactPartTest {
    private static final WorkspacePath FILE = WorkspacePath.of(new ShellEnvironment.Windows(), "C:\\work\\a.txt")
            .value()
            .orElseThrow();

    @Test
    @DisplayName("파일 목록은 복사해 담고 뺀 수는 음수일 수 없다")
    void conversationFiles() {
        // given
        List<TouchedFile> files = new ArrayList<>(List.of(new TouchedFile(FILE, TouchedFile.Change.CREATED, true)));

        // when
        ConversationFiles conversation =
                new ConversationFiles(new ProviderId("claude-code"), new ConversationId("c1"), Instant.EPOCH, files, 0);
        files.clear();

        // then
        assertThat(conversation.files()).hasSize(1);
        assertThatThrownBy(() -> new ConversationFiles(
                        new ProviderId("claude-code"), new ConversationId("c1"), Instant.EPOCH, List.of(), -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("크기 · 파일 수는 음수일 수 없고, 읽지 않은 대화 수는 1 이상이다")
    void rejectsBadNumbers() {
        assertThatThrownBy(() -> new StoredItem(FILE, -1, 0, false, Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StoredItem(FILE, 0, -1, false, Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ArtifactPart.OlderConversations(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("대화의 파일별 바뀐 줄 요약은 복사해 담는다")
    void changes() {
        // given
        Map<WorkspacePath, ChangeSummary> files = new HashMap<>(Map.of(FILE, ChangeSummary.counted(3, 1)));

        // when
        ArtifactPart.Changes changes = new ArtifactPart.Changes(new ConversationId("c1"), files);
        files.clear();

        // then
        assertThat(changes.files()).containsEntry(FILE, ChangeSummary.counted(3, 1));
    }
}
