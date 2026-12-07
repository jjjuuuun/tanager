package tanager.domain.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 실행 중인 대화의 서브에이전트 · 백그라운드 명령 하나(#378). */
class RunningTaskTest {
    private static final Instant T0 = Instant.parse("2026-12-07T01:00:00Z");

    private static RunningTask task(String id, Optional<Instant> started) {
        return new RunningTask(RunningTask.Kind.SUBAGENT, id, "리뷰", Optional.of("reviewer"), started);
    }

    @Test
    @DisplayName("경과 시간은 시작부터 지금까지다")
    void elapsed() {
        // given
        RunningTask task = task("a1", Optional.of(T0));

        // when / then
        assertThat(task.elapsed(T0.plusSeconds(75))).contains(Duration.ofSeconds(75));
    }

    @Test
    @DisplayName("시계가 어긋나 시작이 지금보다 뒤면 경과 시간은 0 이다")
    void elapsedNeverNegative() {
        // given
        RunningTask task = task("a1", Optional.of(T0));

        // when / then
        assertThat(task.elapsed(T0.minusSeconds(3))).contains(Duration.ZERO);
    }

    @Test
    @DisplayName("시작을 모르면 경과 시간도 없다")
    void elapsedUnknown() {
        assertThat(task("a1", Optional.empty()).elapsed(T0)).isEmpty();
    }

    @Test
    @DisplayName("보일 순서는 먼저 시작한 것이 위, 시작을 모르면 아래, 같으면 ID 순이다")
    void order() {
        // given
        RunningTask late = task("b", Optional.of(T0.plusSeconds(5)));
        RunningTask early = task("z", Optional.of(T0));
        RunningTask sameEarly = task("a", Optional.of(T0));
        RunningTask unknown = task("c", Optional.empty());
        List<RunningTask> tasks = new ArrayList<>(List.of(unknown, late, early, sameEarly));

        // when
        tasks.sort(RunningTask.ORDER);

        // then
        assertThat(tasks).containsExactly(sameEarly, early, late, unknown);
    }

    @Test
    @DisplayName("이름 · 종류는 한 줄 요약이어야 한다 — 줄바꿈 · 제어 문자가 든 값은 받지 않는다")
    void labelMustBeSummarized() {
        assertThatThrownBy(() -> new RunningTask(
                        RunningTask.Kind.COMMAND, "b1", "make\nbuild", Optional.empty(), Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RunningTask(
                        RunningTask.Kind.SUBAGENT, "a1", "리뷰", Optional.of("re\u0007viewer"), Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () -> new RunningTask(RunningTask.Kind.COMMAND, "b1", "", Optional.empty(), Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("ID 는 글자 · 숫자 · _ · - 로 64자까지다 — 경로 문자가 든 ID 는 받지 않는다")
    void idShape() {
        assertThatThrownBy(() -> task("../x", Optional.empty())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> task("a".repeat(RunningTask.MAX_ID + 1), Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(task("a".repeat(RunningTask.MAX_ID), Optional.empty()).id()).hasSize(RunningTask.MAX_ID);
    }
}
