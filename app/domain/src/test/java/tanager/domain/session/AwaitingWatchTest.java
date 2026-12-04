package tanager.domain.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 창 하나의 출력 신호로 Claude Code 가 입력을 기다리기 시작 · 끝났는지 판정한다(#375). */
class AwaitingWatchTest {
    private static final TerminalSignal WORKING = new TerminalSignal.Title("◐ 작업");
    private static final TerminalSignal WORKING_2 = new TerminalSignal.Title("◑ 작업");
    private static final TerminalSignal RESTING = new TerminalSignal.Title("✳ 작업");
    private static final TerminalSignal SHELL = new TerminalSignal.Title("user@host: ~");
    private static final TerminalSignal BELL = new TerminalSignal.Bell();

    private static List<AwaitingWatch.Change> run(TerminalSignal... signals) {
        AwaitingWatch watch = AwaitingWatch.initial();
        List<AwaitingWatch.Change> changes = new ArrayList<>();
        for (TerminalSignal signal : signals) {
            AwaitingWatch.Step step = watch.next(signal);
            step.change().ifPresent(changes::add);
            watch = step.watch();
        }
        return changes;
    }

    @Test
    @DisplayName("일하던(◐) Claude 가 쉬면(✳) 기다림이 시작된다 — 일을 마침 · 권한 확인")
    void workingThenRestingStarts() {
        assertThat(run(WORKING, WORKING_2, RESTING)).containsExactly(AwaitingWatch.Change.STARTED);
    }

    @Test
    @DisplayName("막 켠 Claude 의 첫 ✳ 는 기다림이 아니다 — 아직 아무 일도 하지 않았다")
    void firstRestingIsNotAwaiting() {
        assertThat(run(RESTING)).isEmpty();
    }

    @Test
    @DisplayName("쉬던 Claude 가 다시 일하면 기다림이 끝난다")
    void restingThenWorkingEnds() {
        assertThat(run(WORKING, RESTING, WORKING))
                .containsExactly(AwaitingWatch.Change.STARTED, AwaitingWatch.Change.ENDED);
    }

    @Test
    @DisplayName("스피너가 돌기만 하면(◐ → ◑) 바뀐 것이 없다")
    void spinnerAloneChangesNothing() {
        assertThat(run(WORKING, WORKING_2, WORKING)).isEmpty();
    }

    @Test
    @DisplayName("기다리던 Claude 가 끝나 제목이 표시 없는 글자로 바뀌면 기다림이 끝난다")
    void claudeLeavingEnds() {
        assertThat(run(WORKING, RESTING, SHELL))
                .containsExactly(AwaitingWatch.Change.STARTED, AwaitingWatch.Change.ENDED);
    }

    @Test
    @DisplayName("Claude 표시가 없던 창의 제목 변화는 아무것도 아니다")
    void shellTitlesChangeNothing() {
        assertThat(run(SHELL, SHELL)).isEmpty();
    }

    @Test
    @DisplayName("Claude 제목이 없는 창의 벨은 벨로 알린다 — 실행 중 Claude 인지는 상태가 판단한다")
    void bellWithoutClaudeTitleIsReported() {
        assertThat(run(SHELL, BELL)).containsExactly(AwaitingWatch.Change.BELL);
    }

    @Test
    @DisplayName("Claude 제목을 쓰는 창의 벨은 무시한다 — 제목이 이미 알린다")
    void bellWithClaudeTitleIsIgnored() {
        assertThat(run(WORKING, RESTING, BELL)).containsExactly(AwaitingWatch.Change.STARTED);
        assertThat(run(WORKING, BELL)).isEmpty();
    }

    @Test
    @DisplayName("Claude 가 끝난 뒤의 벨은 다시 벨로 알린다")
    void bellAfterClaudeLeftIsReported() {
        assertThat(run(WORKING, SHELL, BELL)).containsExactly(AwaitingWatch.Change.BELL);
    }

    @Test
    @DisplayName("한 걸음은 다음 값과 바뀜을 준다")
    void stepCarriesNextWatch() {
        AwaitingWatch.Step step = AwaitingWatch.initial().next(WORKING);
        assertThat(step.change()).isEmpty();
        assertThat(step.watch().next(RESTING).change()).isEqualTo(Optional.of(AwaitingWatch.Change.STARTED));
    }
}
