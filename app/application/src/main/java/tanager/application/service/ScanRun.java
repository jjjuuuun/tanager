package tanager.application.service;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import tanager.application.port.out.ScanSink;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.UiDispatcher;

/**
 * 조회 하나의 부분 보고와 취소(#330). 읽는 스레드 하나가 {@link #found} 를 부르고, 취소는 어느 스레드에서나 온다. 보고는 {@code gap} 마다 한 번으로
 * 줄인다.
 */
final class ScanRun<T> implements ScanSink<T>, Subscription {
    private final InstantSource clock;
    private final Duration gap;
    private final UiDispatcher ui;
    private final BiConsumer<List<T>, Boolean> listener;
    private volatile boolean cancelled;
    // 읽는 스레드만 만진다
    private final List<T> parts = new ArrayList<>();
    private Optional<Instant> reported = Optional.empty();

    /** @param listener 지금까지 찾은 것과 다 읽었는지 — UI 스레드에서 부른다 */
    ScanRun(InstantSource clock, Duration gap, UiDispatcher ui, BiConsumer<List<T>, Boolean> listener) {
        this.clock = clock;
        this.gap = gap;
        this.ui = ui;
        this.listener = listener;
    }

    @Override
    public void found(T part) {
        if (cancelled) {
            return;
        }
        parts.add(part);
        Instant now = clock.instant();
        if (reported.isEmpty() || !reported.get().plus(gap).isAfter(now)) {
            reported = Optional.of(now);
            report(false);
        }
    }

    /** 아직 보내지 않은 것이 있으면 간격과 상관없이 지금 보낸다 — 오래 걸릴 다음 일 앞에서 부른다. */
    void flush() {
        if (!cancelled && !parts.isEmpty()) {
            reported = Optional.of(clock.instant());
            report(false);
        }
    }

    /** 다 읽었다. */
    void complete() {
        report(true);
    }

    private void report(boolean complete) {
        List<T> found = List.copyOf(parts);
        ui.dispatch(() -> {
            if (!cancelled) {
                listener.accept(found, complete);
            }
        });
    }

    @Override
    public boolean cancelled() {
        return cancelled;
    }

    @Override
    public void cancel() {
        cancelled = true;
    }
}
