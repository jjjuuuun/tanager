package tanager.application.port.out;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.history.ConversationId;

/**
 * 도구가 "이 프로세스가 이 대화를 하고 있다"고 적어 둔 기록 하나(#322). 프로세스가 끝난 뒤에도 파일이 남을 수 있어 {@link AppProcesses} 로 확인해야
 * 한다.
 *
 * @param pid 그 환경 안의 프로세스 ID(WSL 이면 그 배포판의 pid)
 * @param started 도구가 적은 시작 시각의 원문. 뜻은 OS 마다 다르고 {@link AppProcesses} 가 안다 — pid 가 다시 쓰였는지 가린다
 * @param since 도구가 적은 프로세스 시작 시각(벽시계). 모르면 empty — 이 프로세스 전에 시작해 남은 일을 가를 때 쓴다(#378)
 */
public record ConversationProcess(ConversationId id, long pid, String started, Optional<Instant> since) {
    public ConversationProcess {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(started, "started");
        Objects.requireNonNull(since, "since");
        if (pid < 1) {
            throw new IllegalArgumentException("pid 는 1 이상이어야 한다: " + pid);
        }
    }

    /** 벽시계 시작 시각을 모르는 기록. */
    public ConversationProcess(ConversationId id, long pid, String started) {
        this(id, pid, started, Optional.empty());
    }
}
