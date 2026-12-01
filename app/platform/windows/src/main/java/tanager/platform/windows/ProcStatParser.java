package tanager.platform.windows;

import java.util.Optional;
import tanager.domain.monitor.CpuTicks;

/**
 * WSL {@code /proc/stat} 의 첫 줄({@code cpu  user nice system idle iowait irq softirq steal guest guest_nice})에서 누적 틱을 읽는다
 * (FR-MON-02, #295). guest · guest_nice 는 user · nice 에 이미 들어 있어 더하지 않는다. 오래된 커널은 칸이 적을 수 있어 idle 까지 넷만
 * 있으면 읽는다.
 */
final class ProcStatParser {
    // user · nice · system · idle · iowait · irq · softirq · steal
    private static final int COUNTED = 8;
    private static final int IDLE = 3;
    private static final int IOWAIT = 4;

    private ProcStatParser() {}

    /** {@code text} 의 다른 줄(meminfo · df 출력 등)은 무시한다. 첫 {@code cpu } 줄이 없거나 숫자가 아니면 비어 있다. */
    static Optional<CpuTicks> parse(String text) {
        for (String line : text.split("\\R")) {
            String[] parts = line.strip().split("\\s+");
            if (parts[0].equals("cpu")) {
                return ticks(parts);
            }
        }
        return Optional.empty();
    }

    private static Optional<CpuTicks> ticks(String[] parts) {
        int fields = Math.min(COUNTED, parts.length - 1);
        if (fields <= IDLE) {
            return Optional.empty();
        }
        long total = 0;
        long idle = 0;
        for (int i = 0; i < fields; i++) {
            Optional<Long> value = Numbers.parseNonNegative(parts[i + 1]);
            if (value.isEmpty()) {
                return Optional.empty();
            }
            total += value.get();
            if (i == IDLE || i == IOWAIT) {
                idle += value.get();
            }
        }
        return Optional.of(new CpuTicks(total, idle));
    }
}
