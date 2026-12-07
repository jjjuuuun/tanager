package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.WorkHistory;
import tanager.domain.shared.PaneId;

/**
 * 큰 출력(50MB) 중 입력 기다림 판정(#375)의 비용(NFR-01). 판정기는 셸 통합과 상관없이 모든 창의 PTY 읽기 스레드에 붙으므로 cwd 추적과 같은 기준을
 * 둔다({@link CwdTrackerThroughputTest} 와 같은 틀 — 같은 실행에서 잰 ESC 찾기 기준선 대비 비율로 판정, #164).
 *
 * <p>출력은 색이 섞인 줄(줄마다 ESC 가 여러 번)이고 1MB 마다 Claude Code 의 제목(OSC 0 — ◐ · ✳ 번갈아)이 한 번 들어 있다. 판정이 상태에 알리는
 * 것은 없는 창이라 버려진다 — 재는 것은 읽기 스레드의 몫뿐이다.
 */
@Tag("perf")
class AwaitingInputTrackerThroughputTest {
    private static final int MB = 1024 * 1024;
    private static final int TOTAL = 50 * MB;
    private static final int CHUNK = 16 * 1024;
    private static final byte ESC = 0x1B;

    /**
     * 판정기 처리량 ÷ 기준선 처리량의 하한. 이 PC(WSL, 다른 에이전트 빌드와 겹침, 2026-12-07)에서 잰 값: 조각마다 신호 목록을 만들고 ESC 다음 글자를 한
     * 바퀴 더 돌아 보던 판 0.42(720MB/s), 목록을 신호가 나올 때만 만들고 ESC 다음 글자를 바로 보는 지금 판 0.53(1,542MB/s). 한 바이트씩 상태 기계로
     * 퇴행하면 0.1 남짓이다({@link CwdTrackerThroughputTest} 의 옛 스캐너 값) — cwd 추적과 같은 0.30 을 둔다.
     */
    private static final double MIN_RATIO = 0.30;

    private static final int ROUNDS = 5;

    /** 색 · 굵게가 섞인 출력. 1MB 마다 Claude 제목이 한 번(◐ · ✳ 번갈아) 들어 있다. */
    private static List<byte[]> output() {
        String line = "\u001b[32m-rw-r--r--\u001b[0m 1 me me  4096 Nov 27 10:00 \u001b[1;34m파일-이름.txt\u001b[0m\r\n";
        byte[] lineBytes = line.getBytes(StandardCharsets.UTF_8);
        byte[] working = "\u001b]0;◐ 작업 정리\u0007".getBytes(StandardCharsets.UTF_8);
        byte[] resting = "\u001b]0;✳ 작업 정리\u0007".getBytes(StandardCharsets.UTF_8);
        byte[] all = new byte[TOTAL];
        int at = 0;
        while (at < TOTAL) {
            byte[] title = (at / MB) % 2 == 0 ? working : resting;
            byte[] next = at % MB < lineBytes.length ? title : lineBytes;
            int n = Math.min(next.length, TOTAL - at);
            System.arraycopy(next, 0, all, at, n);
            at += n;
        }
        List<byte[]> chunks = new ArrayList<>();
        for (int offset = 0; offset < TOTAL; offset += CHUNK) {
            byte[] chunk = new byte[Math.min(CHUNK, TOTAL - offset)];
            System.arraycopy(all, offset, chunk, 0, chunk.length);
            chunks.add(chunk);
        }
        return chunks;
    }

    /** 걸린 시간과, JIT 가 루프를 없애지 못하게 쓰는 결과(찾은 ESC 수). */
    private record Timing(long nanos, long escapes) {}

    /** 기준선: 같은 조각들에서 ESC 만 찾으며 훑는 가장 단순한 루프. */
    private static Timing baseline(List<byte[]> chunks) {
        long start = System.nanoTime();
        long escapes = 0;
        for (byte[] chunk : chunks) {
            int i = indexOfEsc(chunk, 0);
            while (i >= 0) {
                escapes++;
                i = indexOfEsc(chunk, i + 1);
            }
        }
        return new Timing(System.nanoTime() - start, escapes);
    }

    private static int indexOfEsc(byte[] chunk, int from) {
        for (int i = from; i < chunk.length; i++) {
            if (chunk[i] == ESC) {
                return i;
            }
        }
        return -1;
    }

    private static long trackerNanos(List<byte[]> chunks) {
        StateActor state = new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), Runnable::run);
        AwaitingInputTracker tracker = new AwaitingInputTracker(new PaneId("p1"), 1000, state);
        long start = System.nanoTime();
        for (byte[] chunk : chunks) {
            tracker.accept(chunk);
        }
        return System.nanoTime() - start;
    }

    private static double mbPerSecond(long nanos) {
        return (TOTAL / (double) MB) / (nanos / 1e9);
    }

    @Test
    @DisplayName("50MB 색 출력을 같은 실행의 ESC 찾기 기준선 대비 일정 비율 이상으로 훑는다 — 모든 창에 붙어도 읽기 스레드를 늦추지 않는다")
    void scansLargeOutputFastRelativeToBaseline() {
        // given
        List<byte[]> chunks = output();
        long escapes = baseline(chunks).escapes(); // JIT 예열
        trackerNanos(chunks);

        // when: 번갈아 다섯 번씩, 각자 가장 빠른 값
        long bestBaseline = Long.MAX_VALUE;
        long bestTracker = Long.MAX_VALUE;
        for (int round = 0; round < ROUNDS; round++) {
            Timing timing = baseline(chunks);
            escapes += timing.escapes();
            bestBaseline = Math.min(bestBaseline, timing.nanos());
            bestTracker = Math.min(bestTracker, trackerNanos(chunks));
        }

        // then
        double baselineMbps = mbPerSecond(bestBaseline);
        double trackerMbps = mbPerSecond(bestTracker);
        double ratio = trackerMbps / baselineMbps;
        System.out.printf(
                "AwaitingInputTracker 처리량: %.0f MB/s · 기준선 %.0f MB/s · 비율 %.2f (하한 %.2f, 50MB, %d B 조각)%n",
                trackerMbps, baselineMbps, ratio, MIN_RATIO, CHUNK);
        assertThat(escapes).isPositive();
        assertThat(ratio).isGreaterThanOrEqualTo(MIN_RATIO);
    }
}
