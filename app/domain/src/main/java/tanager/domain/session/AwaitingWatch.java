package tanager.domain.session;

import java.util.Objects;
import java.util.Optional;

/**
 * 창 하나의 출력 신호로 Claude Code 가 입력을 기다리기 시작했는지 · 끝났는지 판정한다(#375). 불변 값이다 — {@link #next} 는 다음 값을 돌려준다.
 *
 * <ul>
 *   <li>제목 표시가 일함(◐) → 쉼(✳) 으로 바뀌면 {@link Change#STARTED}: 일을 마쳤거나 권한을 묻는다. 막 켠 Claude 의 첫 ✳ 는 아니다.
 *   <li>쉼 → 일함이면 {@link Change#ENDED}.
 *   <li>빈 제목은 Claude 가 끝났다는 뜻이다(종료 때 제목을 비운다) — 처음으로 돌아가고, 쉬던(기다리던) 중이었으면 {@link Change#ENDED}.
 *   <li>그 밖의 Claude 표시가 없는 제목은 마지막 Claude 표시를 지우지 않는다 — Windows ConPTY 는 Claude 가 돌리는 훅 · 상태 줄 명령이 잠깐 바꾼
 *       콘솔 제목도 내보내므로, 그 사이에 끼어도 기다림이 꺼지거나 시작을 놓치지 않게.
 *   <li>벨은 Claude 제목을 보지 못한 창에서만 {@link Change#BELL} — 제목을 끈 Claude 가 {@code terminal_bell} 로 알리는 경우다. Claude 인지는
 *       부르는 쪽이 판단한다(셸 자동 완성 벨과 구별). 제목을 쓰는 Claude 의 벨은 제목이 이미 알렸으니 무시한다. 벨로 켜진 기다림은 끝을 알 신호가
 *       없어 포커스 · 셸 종료로만 풀린다.
 * </ul>
 */
public record AwaitingWatch(ClaudeMark last) {
    private static final AwaitingWatch INITIAL = new AwaitingWatch(ClaudeMark.NONE);

    public AwaitingWatch {
        Objects.requireNonNull(last, "last");
    }

    /** 아직 아무 제목도 보지 못한 창. */
    public static AwaitingWatch initial() {
        return INITIAL;
    }

    /** 판정 결과. */
    public enum Change {
        /** Claude 가 입력을 기다리기 시작했다. */
        STARTED,
        /** Claude 가 더는 기다리지 않는다(다시 일함 · 끝남). */
        ENDED,
        /** Claude 제목이 없는 창에서 벨이 울렸다. */
        BELL
    }

    /** 신호 하나를 먹인 결과: 다음 값과 (있으면) 바뀜. */
    public record Step(AwaitingWatch watch, Optional<Change> change) {
        public Step {
            Objects.requireNonNull(watch, "watch");
            Objects.requireNonNull(change, "change");
        }
    }

    /** {@code signal} 을 먹인다. */
    public Step next(TerminalSignal signal) {
        Objects.requireNonNull(signal, "signal");
        return switch (signal) {
            case TerminalSignal.Bell _ ->
                new Step(this, last == ClaudeMark.NONE ? Optional.of(Change.BELL) : Optional.empty());
            case TerminalSignal.Title(String text) -> text.isEmpty() ? cleared() : titled(ClaudeMark.of(text));
        };
    }

    // Claude 가 끝나며 제목을 비웠다 — 기다리던 중이면 끝이다(머리줄 · 탭에 표시가 남지 않게)
    private Step cleared() {
        return new Step(INITIAL, last == ClaudeMark.RESTING ? Optional.of(Change.ENDED) : Optional.empty());
    }

    private Step titled(ClaudeMark mark) {
        if (mark == ClaudeMark.NONE) {
            return new Step(this, Optional.empty());
        }
        AwaitingWatch next = mark == last ? this : new AwaitingWatch(mark);
        Optional<Change> change = Optional.empty();
        if (last == ClaudeMark.WORKING && mark == ClaudeMark.RESTING) {
            change = Optional.of(Change.STARTED);
        } else if (last == ClaudeMark.RESTING && mark == ClaudeMark.WORKING) {
            change = Optional.of(Change.ENDED);
        }
        return new Step(next, change);
    }
}
