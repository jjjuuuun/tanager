package tanager.application.port.out;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.PaneId;

/** {@link AppProcesses} 의 수작업 Fake(#322). {@link #running} 으로 정한 프로세스만 이 앱의 창에서 돈다. 받은 물음을 기록한다. 스레드 안전. */
public final class FakeAppProcesses implements AppProcesses {
    private final Set<Asked> running = new HashSet<>();
    private final List<Asked> asked = new ArrayList<>();
    private final Map<Asked, PaneId> panes = new HashMap<>();
    private final Set<Asked> alive = new HashSet<>();

    /** 받은 물음 하나. */
    public record Asked(ShellEnvironment env, long pid, String started) {
        public Asked {
            Objects.requireNonNull(env, "env");
            Objects.requireNonNull(started, "started");
        }
    }

    /** 이 프로세스가 이 앱의 창에서 돌고 있다. */
    public synchronized FakeAppProcesses running(ShellEnvironment env, long pid, String started) {
        running.add(new Asked(env, pid, started));
        return this;
    }

    /** 이 프로세스가 창 {@code pane} 의 셸에서 돈다(#386). {@link #paneOf} 는 그 창의 셸이 실행 중일 때만 그 창을 준다. */
    public synchronized FakeAppProcesses inPane(ShellEnvironment env, long pid, String started, PaneId pane) {
        Asked process = new Asked(env, pid, started);
        running.add(process);
        panes.put(process, Objects.requireNonNull(pane, "pane"));
        return this;
    }

    /** 이 프로세스가 (다른 앱 · 다른 터미널에서라도) 살아 있다(#386). 창에서 도는 프로세스도 살아 있다. */
    public synchronized FakeAppProcesses alive(ShellEnvironment env, long pid, String started) {
        alive.add(new Asked(env, pid, started));
        return this;
    }

    @Override
    public synchronized boolean isAlive(ShellEnvironment env, long pid, String started) {
        Asked process = new Asked(env, pid, started);
        return alive.contains(process) || running.contains(process);
    }

    /** 모든 프로세스가 끝났다. */
    public synchronized void allExited() {
        running.clear();
        panes.clear();
        alive.clear();
    }

    @Override
    public synchronized Optional<PaneId> paneOf(
            ShellEnvironment env, long pid, String started, Map<PaneId, Long> shells) {
        Objects.requireNonNull(shells, "shells");
        return Optional.ofNullable(panes.get(new Asked(env, pid, started))).filter(shells::containsKey);
    }

    @Override
    public synchronized boolean runsInPane(ShellEnvironment env, long pid, String started) {
        Asked question = new Asked(env, pid, started);
        asked.add(question);
        return running.contains(question);
    }

    /** 받은 물음들(받은 순서, 불변 사본). */
    public synchronized List<Asked> asked() {
        return List.copyOf(asked);
    }
}
