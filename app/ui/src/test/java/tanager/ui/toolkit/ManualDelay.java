package tanager.ui.toolkit;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** 손으로 돌리는 일회용 타이머. {@link #advance} 가 그 사이에 걸린 일을 시각 순서로 부른다. 한 스레드에서 쓴다. */
final class ManualDelay implements ToolkitController.Delay {
    private record Due(long at, Runnable task) {}

    private final List<Due> due = new ArrayList<>();
    private long now;

    @Override
    public void after(Duration delay, Runnable task) {
        due.add(new Due(now + delay.toNanos(), task));
    }

    void advance(Duration amount) {
        long until = now + amount.toNanos();
        while (true) {
            Optional<Due> next = due.stream().filter(d -> d.at() <= until).min(Comparator.comparingLong(Due::at));
            if (next.isEmpty()) {
                break;
            }
            due.remove(next.get());
            now = next.get().at();
            next.get().task().run();
        }
        now = until;
    }

    /** 걸려 있고 아직 부르지 않은 일 수. */
    int pending() {
        return due.size();
    }
}
