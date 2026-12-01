package tanager.domain.monitor;

import java.util.Optional;

/**
 * 리눅스 {@code /proc/stat} 첫 줄의 누적 CPU 틱(FR-MON-02, #295). 한 번 읽은 값으로는 사용률을 모른다 — 앞 표본과의 차이로 잰다.
 *
 * <p>불변식: 0 ≤ idle ≤ total.
 *
 * @param total 모든 상태의 누적 틱(user · nice · system · idle · iowait · irq · softirq · steal)
 * @param idle 쉰 틱(idle + iowait)
 */
public record CpuTicks(long total, long idle) {

    public CpuTicks {
        if (idle < 0 || idle > total) {
            throw new IllegalArgumentException("틱은 0 ≤ idle ≤ total 이어야 한다: " + idle + " / " + total);
        }
    }

    /**
     * {@code previous} 이후의 CPU 사용률(0~1) = (총 틱 증가 − 쉰 틱 증가) ÷ 총 틱 증가. 틱이 늘지 않았거나 줄었으면(VM 재시작으로 카운터가
     * 처음부터) 모른다.
     */
    public Optional<Double> loadSince(CpuTicks previous) {
        long elapsed = total - previous.total;
        long rested = idle - previous.idle;
        if (elapsed <= 0 || rested < 0 || rested > elapsed) {
            return Optional.empty();
        }
        return Optional.of((double) (elapsed - rested) / elapsed);
    }
}
