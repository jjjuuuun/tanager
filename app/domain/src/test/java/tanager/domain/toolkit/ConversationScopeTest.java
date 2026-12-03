package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** 산출물 · Claude 데이터의 대상(#353). */
class ConversationScopeTest {
    private static final WorkspacePath WORK = WorkspacePath.of(new ShellEnvironment.Wsl("Ubuntu"), "/home/user/work")
            .value()
            .orElseThrow();
    private static final ConversationId ONE = new ConversationId("c1");
    private static final ConversationId TWO = new ConversationId("c2");

    @Test
    @DisplayName("폴더 대상은 모든 대화를, 대화 대상은 그 대화만 담는다")
    void covers() {
        // given
        ConversationScope folder = ConversationScope.of(WORK);
        ConversationScope conversation = new ConversationScope(WORK, Optional.of(ONE));

        // when · then
        assertThat(folder.covers(ONE)).isTrue();
        assertThat(folder.covers(TWO)).isTrue();
        assertThat(conversation.covers(ONE)).isTrue();
        assertThat(conversation.covers(TWO)).isFalse();
    }
}
