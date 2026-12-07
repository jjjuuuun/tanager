package tanager.application.port.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;

/** 처음 읽는 중인 대화 기록(#387). */
class ConversationReadsTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final Instant T0 = Instant.parse("2026-12-04T00:00:00Z");

    @Test
    @DisplayName("환경의 읽기 시작 시각은 그 환경의 origin 중 가장 이른 것이고, 읽지 않는 환경은 없다")
    void sinceIsEarliestOfEnvironment() {
        // given
        Map<ImportOrigin, Instant> loading = new HashMap<>();
        loading.put(new ImportOrigin(VisitSource.CLAUDE_CODE, UBUNTU), T0.plusSeconds(5));
        loading.put(new ImportOrigin(VisitSource.SHELL, UBUNTU), T0);
        ConversationReads reads = new ConversationReads(loading);

        // when
        loading.clear();

        // then
        assertThat(reads.since(UBUNTU)).contains(T0);
        assertThat(reads.since(WIN)).isEmpty();
        assertThat(ConversationReads.NONE.loading()).isEmpty();
    }
}
