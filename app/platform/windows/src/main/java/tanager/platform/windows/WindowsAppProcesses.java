package tanager.platform.windows;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.AppProcesses;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.PaneId;

/**
 * 프로세스가 이 앱의 창에서 도는지 본다(#322). {@code wsl.exe} 같은 외부 명령을 부르지 않는다.
 *
 * <ul>
 *   <li>Windows 셸(PowerShell · cmd · Git Bash): 조상에 이 앱(JVM) 프로세스가 있는가 — ConPTY 의 셸은 JVM 이 직접 띄운다.
 *   <li>WSL: 리눅스 프로세스는 Windows 프로세스의 자손이 아니다. 대신 {@code \\wsl.localhost\<배포판>\proc\<pid>\environ} 에 Tanager 가 WSL
 *       셸을 띄울 때만 넣는 {@code TANAGER_RC}(ADR-0014)가 있는지 본다. 다른 터미널에서 연 WSL 셸에는 없다. 환경 변수에는 비밀값이 있을 수 있어 그 표시가 있는지만 바이트로 본다({@link EntryScan}).
 * </ul>
 *
 * <p>어느 창(#386, {@link #paneOf}): Windows 셸은 부모 사슬에서 처음 만나는 창 셸(ConPTY 가 띄운 프로세스)이 그 창이다. WSL 은 Tanager 가 창마다
 * 넣는 {@code TANAGER_PANE=<앱 pid>:<창 ID>}({@link #paneToken}, {@code WSLENV} 의 {@code /u})가 environ 에 정확히 있는 창이다 — 앱 pid 를 넣어
 * 다른 Tanager 인스턴스 · 이전 실행의 창과 섞이지 않는다.
 *
 * <p>한계: 셸 통합 설치에 실패한 WSL 창은 변수가 없어 false 다. Tanager 창에서 띄운 tmux 서버 · 편집기처럼 그 환경을 물려받은 다른 화면 안의 프로세스는
 * true 다.
 */
final class WindowsAppProcesses implements AppProcesses {
    private static final String MARKER = "TANAGER_RC=";
    /** WSL 셸 안 프로세스가 어느 창의 것인지 알리는 환경 변수(#386). */
    static final String PANE_VARIABLE = "TANAGER_PANE";
    // 부모 사슬의 최대 깊이 — 셸 안의 셸이 몇 겹이어도 넉넉하고, pid 재사용으로 고리가 생겨도 끝난다
    private static final int MAX_DEPTH = 64;
    // FILETIME(1601-01-01 부터 100ns) → 유닉스 시각
    private static final long FILETIME_EPOCH = 116_444_736_000_000_000L;
    private static final long TICKS_PER_MILLI = 10_000L;
    // ProcessHandle 의 시작 시각은 ms 로 잘린다. pid 가 같은 시각 안에 다시 쓰일 일은 없으므로 넉넉히 본다
    private static final Duration SAME_START = Duration.ofSeconds(1);
    // /proc/<pid>/stat 에서 이름(괄호) 뒤 첫 값은 3번째(상태)다 — 22번째(시작 틱)의 자리
    private static final int START_AFTER_NAME = 22 - 3;

    private final WindowsFiles files;
    private final ProcessTable table;
    private final long self;

    /** @param self 이 앱의 pid */
    WindowsAppProcesses(WindowsFiles files, ProcessTable table, long self) {
        this.files = Objects.requireNonNull(files, "files");
        this.table = Objects.requireNonNull(table, "table");
        this.self = self;
    }

    /** 실제 파일 · 프로세스를 본다. */
    static WindowsAppProcesses system() {
        return new WindowsAppProcesses(
                new NioWindowsFiles(),
                ProcessTable.system(),
                ProcessHandle.current().pid());
    }

    /** 앱 {@code self} 의 창 {@code pane} 표시 값 — WSL 셸 환경 변수 {@link #PANE_VARIABLE} 의 값. */
    static String paneToken(long self, PaneId pane) {
        return self + ":" + pane.value();
    }

    @Override
    public Optional<PaneId> paneOf(ShellEnvironment env, long pid, String started, Map<PaneId, Long> shells) {
        Objects.requireNonNull(started, "started");
        Objects.requireNonNull(shells, "shells");
        if (shells.isEmpty()) {
            return Optional.empty();
        }
        return switch (env) {
            case ShellEnvironment.Windows _ -> paneOfAncestor(pid, started, shells);
            case ShellEnvironment.Wsl(String distro) -> paneOfMarker(distro, pid, started, shells);
        };
    }

    // 부모 사슬에서 처음 만나는 창 셸. 이 앱까지 올라가도 없으면 모른다
    private Optional<PaneId> paneOfAncestor(long pid, String started, Map<PaneId, Long> shells) {
        Optional<ProcessTable.Entry> entry = sameProcess(pid, started);
        Optional<Long> parent = entry.flatMap(ProcessTable.Entry::parent);
        for (int depth = 0; depth < MAX_DEPTH && parent.isPresent() && parent.get() != self; depth++) {
            long ancestor = parent.get();
            for (Map.Entry<PaneId, Long> shell : shells.entrySet()) {
                if (shell.getValue() == ancestor) {
                    return Optional.of(shell.getKey());
                }
            }
            parent = table.find(ancestor).flatMap(ProcessTable.Entry::parent);
        }
        return Optional.empty();
    }

    // 창 순서와 상관없이 같은 답이 나오게 창 ID 순으로 본다
    private Optional<PaneId> paneOfMarker(String distro, long pid, String started, Map<PaneId, Long> shells) {
        String proc = procOf(distro, pid);
        if (!sameLinuxProcess(proc, started)) {
            return Optional.empty();
        }
        List<PaneId> panes = new ArrayList<>(shells.keySet());
        panes.sort(Comparator.comparing(PaneId::value));
        for (PaneId pane : panes) {
            if (files.hasWholeEntry(proc + "\\environ", PANE_VARIABLE + "=" + paneToken(self, pane))) {
                return Optional.of(pane);
            }
        }
        return Optional.empty();
    }

    /** 살아 있고 기록한 시각에 시작한 바로 그 프로세스인가(#386) — 어느 앱에서 띄웠든. Windows 는 프로세스 표, WSL 은 {@code /proc/<pid>/stat}. */
    @Override
    public boolean isAlive(ShellEnvironment env, long pid, String started) {
        Objects.requireNonNull(started, "started");
        return switch (env) {
            case ShellEnvironment.Windows _ -> sameProcess(pid, started).isPresent();
            case ShellEnvironment.Wsl(String distro) -> sameLinuxProcess(procOf(distro, pid), started);
        };
    }

    @Override
    public boolean runsInPane(ShellEnvironment env, long pid, String started) {
        Objects.requireNonNull(started, "started");
        return switch (env) {
            case ShellEnvironment.Windows _ -> isOurDescendant(pid, started);
            case ShellEnvironment.Wsl(String distro) -> hasMarker(distro, pid, started);
        };
    }

    // 살아 있고 기록한 시각에 시작한 바로 그 프로세스면 그 항목
    private Optional<ProcessTable.Entry> sameProcess(long pid, String started) {
        Optional<ProcessTable.Entry> entry = table.find(pid);
        boolean same = entry.flatMap(ProcessTable.Entry::started)
                .flatMap(actual -> fileTime(started)
                        .map(recorded ->
                                Duration.between(recorded, actual).abs().compareTo(SAME_START) <= 0))
                .orElse(false);
        return same ? entry : Optional.empty();
    }

    private boolean isOurDescendant(long pid, String started) {
        Optional<ProcessTable.Entry> entry = sameProcess(pid, started);
        if (entry.isEmpty()) {
            return false;
        }
        Optional<Long> parent = entry.flatMap(ProcessTable.Entry::parent);
        for (int depth = 0; depth < MAX_DEPTH && parent.isPresent(); depth++) {
            if (parent.get() == self) {
                return true;
            }
            parent = table.find(parent.get()).flatMap(ProcessTable.Entry::parent);
        }
        return false;
    }

    private static Optional<Instant> fileTime(String raw) {
        if (!raw.matches("[0-9]{1,18}")) {
            return Optional.empty();
        }
        return Optional.of(Instant.ofEpochMilli((Long.parseLong(raw) - FILETIME_EPOCH) / TICKS_PER_MILLI));
    }

    // 프로세스가 끝났으면 /proc 파일이 없어 빈 글자다
    private boolean hasMarker(String distro, long pid, String started) {
        String proc = procOf(distro, pid);
        return sameLinuxProcess(proc, started) && files.hasEntry(proc + "\\environ", MARKER);
    }

    private static String procOf(String distro, long pid) {
        return WindowsHostPaths.wslRoot(distro) + "\\proc\\" + pid;
    }

    private boolean sameLinuxProcess(String proc, String started) {
        return files.readText(proc + "\\stat")
                .flatMap(WindowsAppProcesses::startTicks)
                .filter(started::equals)
                .isPresent();
    }

    // "pid (이름) 상태 …" — 이름에는 공백 · 괄호가 있을 수 있어 마지막 ')' 뒤에서 센다
    private static Optional<String> startTicks(String stat) {
        int name = stat.lastIndexOf(')');
        if (name < 0) {
            return Optional.empty();
        }
        String[] values = stat.substring(name + 1).strip().split("\\s+");
        return values.length > START_AFTER_NAME ? Optional.of(values[START_AFTER_NAME]) : Optional.empty();
    }
}
