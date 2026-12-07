package tanager.domain.history;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

/**
 * 실행 중인 대화가 지금 돌리고 있는 일 하나(#378) — 서브에이전트나 백그라운드 명령. 읽기 전용 표시용 값이고 저장하지 않는다.
 *
 * <p>불변식: {@code label} · {@code type} 은 이미 {@link PastConversation#summarize} 규칙대로다(한 줄, 제어 문자 없음, {@value
 * PastConversation#TITLE_MAX_CODE_POINTS} 코드 포인트 이하). 비밀값 가리기는 읽는 쪽(공급자)이 이 값을 만들기 전에 한다.
 *
 * @param kind 서브에이전트인지 백그라운드 명령인지
 * @param id 그 대화 안에서 이 일의 ID(서브에이전트 ID · 백그라운드 작업 ID)
 * @param label 보일 이름(서브에이전트의 설명 · 명령의 설명이나 명령 줄)
 * @param type 서브에이전트 종류(예: {@code general-purpose}). 명령이면 empty
 * @param started 시작한 때. 모르면 empty — 경과 시간 없이 보인다
 */
public record RunningTask(Kind kind, String id, String label, Optional<String> type, Optional<Instant> started) {

    /** ID 로 쓸 수 있는 가장 긴 길이. */
    public static final int MAX_ID = 64;

    /** 보일 순서: 먼저 시작한 것이 위, 시작을 모르면 아래, 같으면 ID 순. */
    public static final Comparator<RunningTask> ORDER = Comparator.comparing(
                    (RunningTask task) -> task.started().orElse(Instant.MAX))
            .thenComparing(RunningTask::id);

    /** 일의 종류. */
    public enum Kind {
        /** 서브에이전트(Agent · Task 도구). */
        SUBAGENT,
        /** 백그라운드로 도는 셸 명령. */
        COMMAND
    }

    public RunningTask {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(started, "started");
        if (!id.matches("[A-Za-z0-9_-]{1," + MAX_ID + "}")) {
            throw new IllegalArgumentException("일 ID 가 틀렸다: " + id.length() + "자");
        }
        if (!PastConversation.summarize(label).equals(Optional.of(label))) {
            throw new IllegalArgumentException("이름이 요약 규칙대로가 아니다");
        }
        if (type.isPresent() && !PastConversation.summarize(type.get()).equals(type)) {
            throw new IllegalArgumentException("종류가 요약 규칙대로가 아니다");
        }
    }

    /** 시작한 뒤 {@code now} 까지 지난 시간. 시작을 모르면 empty, 시계가 어긋나 음수면 0. */
    public Optional<Duration> elapsed(Instant now) {
        Objects.requireNonNull(now, "now");
        return started.map(at -> {
            Duration d = Duration.between(at, now);
            return d.isNegative() ? Duration.ZERO : d;
        });
    }
}
