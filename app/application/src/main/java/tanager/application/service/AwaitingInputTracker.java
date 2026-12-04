package tanager.application.service;

import java.lang.System.Logger.Level;
import java.util.Objects;
import java.util.function.Consumer;
import tanager.application.state.StateActor;
import tanager.domain.session.AwaitingWatch;
import tanager.domain.session.SignalScanner;
import tanager.domain.session.TerminalSignal;
import tanager.domain.shared.PaneId;

/**
 * 세션 하나의 출력 구독자(#375). 창 제목 · 벨({@link SignalScanner})로 Claude Code 가 입력을 기다리는지 판정해({@link AwaitingWatch}) 바뀔 때만
 * 상태에 알린다. 셸 통합과 상관없이 모든 셸에 붙는다 — Claude Code 는 cmd 에서도 돈다.
 *
 * <p>스캐너 · 판정 값은 이 세션의 읽기 스레드에서만 바꾼다(스레드 한정, java-style 8 의 예외 · ADR-0015). 콜백은 예외를 밖으로 던지지 않는다 — 던지면
 * 스트림이 구독을 해제해 판정이 조용히 멈춘다. 출력 내용은 로그에 남기지 않는다.
 */
final class AwaitingInputTracker implements Consumer<byte[]> {
    private static final System.Logger LOG = System.getLogger(AwaitingInputTracker.class.getName());

    private final PaneId pane;
    private final long pid;
    private final StateActor state;

    private SignalScanner scanner = SignalScanner.initial();
    private AwaitingWatch watch = AwaitingWatch.initial();
    private boolean failureLogged;

    /** @param pid 이 창의 셸 — 재시작한 뒤 늦게 온 옛 셸의 신호를 버린다 */
    AwaitingInputTracker(PaneId pane, long pid, StateActor state) {
        this.pane = Objects.requireNonNull(pane, "pane");
        this.pid = pid;
        this.state = Objects.requireNonNull(state, "state");
    }

    @Override
    public void accept(byte[] chunk) {
        try {
            SignalScanner.Scan scan = scanner.feed(chunk);
            scanner = scan.next();
            // 신호가 없는 조각이 대부분이다 — 출력마다 이터레이터를 만들지 않는다
            if (scan.signals().isEmpty()) {
                return;
            }
            for (TerminalSignal signal : scan.signals()) {
                AwaitingWatch.Step step = watch.next(signal);
                watch = step.watch();
                step.change().ifPresent(this::report);
            }
        } catch (RuntimeException e) {
            failed(e);
        }
    }

    private void report(AwaitingWatch.Change change) {
        switch (change) {
            case STARTED -> state.submit(current -> AwaitingInputs.started(current, pane, pid, false));
            case BELL -> state.submit(current -> AwaitingInputs.started(current, pane, pid, true));
            case ENDED -> state.submit(current -> AwaitingInputs.ended(current, pane, pid));
        }
    }

    // 같은 원인이 출력마다 반복돼 로그를 채우지 않게 WARNING 은 한 번만, 이후는 DEBUG 로 남긴다
    private void failed(RuntimeException e) {
        if (failureLogged) {
            LOG.log(Level.DEBUG, "창 " + pane.value() + " 의 입력 기다림 판정 중 예외(반복)", e);
            return;
        }
        failureLogged = true;
        LOG.log(Level.WARNING, "창 " + pane.value() + " 의 입력 기다림 판정 중 예외 — 건너뛰고 계속 본다(이후 같은 예외는 DEBUG 로 남긴다)", e);
    }
}
