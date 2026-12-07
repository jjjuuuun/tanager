package tanager.application.service;

import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import tanager.application.port.in.AppEvent;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.AppProcesses;
import tanager.application.port.out.Cancellable;
import tanager.application.port.out.ConversationProcess;
import tanager.application.port.out.ConversationQuery;
import tanager.application.port.out.ConversationSource;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.Scheduler;
import tanager.application.state.AppState;
import tanager.application.state.RunningConversationsChecked;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.RunningTask;
import tanager.domain.history.SessionLeaf;
import tanager.domain.history.SessionStatus;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.session.LiveSession;
import tanager.domain.session.LiveSessions;
import tanager.domain.session.SessionState;
import tanager.domain.shared.PaneId;

/**
 * 가져온 대화 중 지금 이 앱의 창에서 실행 중인 것을 찾아 상태에 알린다(#322 — 사이드바 대화 줄의 초록 점).
 *
 * <ul>
 *   <li>무엇을: 실행 중 세션(셸)이 있고 가져온 대화가 있는 환경만. 창이 없으면 창에서 도는 대화도 없고, 가져온 대화가 없으면 점을 찍을 줄이 없다. 그래서
 *       VM 을 깨우지 않고 홈도 새로 묻지 않는다(대화를 읽을 때 기억한 값을 쓴다 — {@code wsl.exe} 를 더 부르지 않는다, NFR-10).
 *   <li>어떻게: 도구가 적어 둔 프로세스({@link ConversationSource#processes})를 하나씩 {@link AppProcesses#runsInPane} 로 확인한다. 도구가
 *       적은 상태 글자(busy · idle)는 믿지 않는다 — 프로세스가 끝난 뒤에도 남는다.
 *   <li>어느 창: 프로세스가 어느 창의 셸에서 시작됐는지 {@link AppProcesses#paneOf} 로 보고 창별 대화({@code PaneConversations})를 갱신한다
 *       (#386 — 다시 켤 때 그 창에서 이어 연다). 판정하는 창은 그 환경에서 셸이 실행 중인 창이다.
 *   <li>그 대화가 돌리는 일: 실행 중이라고 본 프로세스마다 {@link ConversationSource#tasks} 로 서브에이전트 · 백그라운드 명령을 읽어 바뀌었을 때만
 *       {@link AppEvent.RunningTasksChanged} 로 알린다(#378). 점과 같은 대상 · 같은 주기다 — 실행 중이 아닌 대화는 묻지 않는다. 점을 알린 뒤
 *       따로(한 번에 하나, 밀린 요청은 가장 최근 것만) 읽어 다음 확인을 늦추지 않고, 읽다 실패하면(모름 · 예외) 그 대화의 직전 값을 잠시({@link #KEEP_FAILED_READS} 번까지) 둔다.
 *   <li>언제: 세션이 도는 환경 · 설정 · 대화 목록이 바뀌면 바로, 볼 환경이 있는 동안은 {@link #INTERVAL} 마다. 확인은 한 번에 하나다. 앱을 끝낼 때는
 *       {@link #stop()} 으로 멈춘다 — 셸이 끝나는 중의 확인이 창별 대화를 지우지 않게.
 * </ul>
 *
 * <p>예약 · 진행 중 · 마지막으로 알린 일은 {@link #monitor} 로 지킨다. 출력 포트 일정을 조율하는 가변 상태라 규칙 8 의 예외로 application 에 둔다(ADR-0013 과 같은
 * 근거).
 */
public final class RunningConversationWatcher {
    /** 볼 환경이 있는 동안 다시 확인하는 간격. */
    static final Duration INTERVAL = Duration.ofSeconds(5);

    /** 일을 연달아 이만큼 읽지 못하면(약 1분) 직전 값을 버린다 — 접근 거부가 이어질 때 굳은 줄이 남지 않게. */
    static final int KEEP_FAILED_READS = 12;

    private static final System.Logger LOG = System.getLogger(RunningConversationWatcher.class.getName());

    private final StateActor state;
    private final List<ConversationSource> sources;
    private final HostFiles hostFiles;
    private final AppProcesses processes;
    private final Scheduler scheduler;
    private final Executor io;
    private final Object monitor = new Object();

    // 아래는 monitor 로 지킨다
    private Optional<Cancellable> timer = Optional.empty();
    private boolean checking;
    private boolean again;
    private Set<ShellEnvironment> lastOpen = Set.of();
    // 마지막으로 알린 일(#378) — 상태에 두지 않는 표시용 값이라 바뀜만 여기서 가린다
    private Map<ConversationRef, List<RunningTask>> lastTasks = Map.of();
    // 일 읽기(#378)는 점 확인과 따로 돈다 — 한 번에 하나, 도는 중에 온 요청은 가장 최근 것만 남긴다
    private boolean readingTasks;
    private Optional<List<Ask>> waitingAsks = Optional.empty();
    // 마지막으로 WARNING 을 남긴 일 읽기 실패의 원인 — 같은 원인이면 DEBUG 로 낮춘다
    private Optional<String> tasksFailureLogged = Optional.empty();
    // 대화마다 연달아 읽지 못한 횟수(일 읽기 스레드만 쓴다 — 한 번에 하나)
    private final Map<ConversationRef, Integer> failedReads = new HashMap<>();
    private boolean stopped;

    /**
     * 만들면서 {@code state} 의 이벤트를 구독한다.
     *
     * @param io 확인 한 번을 돌릴 실행기. 블로킹이라 운영은 가상 스레드
     */
    public RunningConversationWatcher(
            StateActor state,
            List<ConversationSource> sources,
            HostFiles hostFiles,
            AppProcesses processes,
            Scheduler scheduler,
            Executor io) {
        this.state = Objects.requireNonNull(state, "state");
        this.sources = List.copyOf(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.processes = Objects.requireNonNull(processes, "processes");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.io = Objects.requireNonNull(io, "io");
        state.subscribe(this::onEvent);
    }

    // actor 스레드
    private void onEvent(AppEvent event) {
        if (event instanceof AppEvent.SettingsChanged
                || event instanceof AppEvent.ConversationsChanged
                || (event instanceof AppEvent.SessionsChanged(var sessions) && environmentsChanged(sessions))) {
            request();
        }
    }

    // 같은 환경의 창이 하나 끝난 것은 주기에 맡긴다 — 배포판이 닫히는 중이면 나머지 창이 아직 실행 중으로 보여, 바로 읽으면 다시 깨울 수 있다(#360)
    private boolean environmentsChanged(LiveSessions sessions) {
        Set<ShellEnvironment> now = openEnvironments(sessions.leaves());
        synchronized (monitor) {
            boolean changed = !now.equals(lastOpen);
            lastOpen = now;
            return changed;
        }
    }

    /**
     * 더는 확인하지 않는다(앱 종료, #386). 예약을 거두고, 진행 중인 확인의 결과는 버린다. 셸을 끝내기 전에 불러야 끝나는 셸의 대화를 "끝남"으로 보지 않는다.
     */
    public void stop() {
        synchronized (monitor) {
            stopped = true;
            again = false;
            timer.ifPresent(Cancellable::cancel);
            timer = Optional.empty();
        }
    }

    /** {@link #stop} 을 불렀는가. */
    public boolean isStopped() {
        synchronized (monitor) {
            return stopped;
        }
    }

    private void request() {
        synchronized (monitor) {
            if (stopped) {
                return;
            }
            if (checking) {
                again = true;
                return;
            }
            checking = true;
            timer.ifPresent(Cancellable::cancel);
            timer = Optional.empty();
        }
        io.execute(this::check);
    }

    // I/O 스레드
    private void check() {
        boolean watching = false;
        try {
            AppState current = state.snapshot();
            List<Target> targets = targets(current);
            watching = !targets.isEmpty();
            Found found = new Found();
            for (Target target : targets) {
                look(target, shells(current.sessions(), target.env()), found);
            }
            boolean changed = !found.running.equals(current.running()) || !found.judged.isEmpty();
            if (changed && !stopped()) {
                state.submit(new RunningConversationsChecked(found.running, found.judged, found.seen));
            }
            // 일은 점을 알린 뒤 따로 읽는다 — 일 읽기가 느려도 초록 점 · 창별 대화 · 다음 확인이 밀리지 않게
            askTasks(found.asks);
        } catch (RuntimeException e) {
            // 공급자 · 플랫폼 구현의 버그 — 이번 확인만 버리고 다음 주기에 다시 해 본다
            LOG.log(Level.WARNING, "실행 중 대화를 확인하다 예외가 났다: {0}", e.getClass().getName());
        } finally {
            finished(watching);
        }
    }

    private void askTasks(List<Ask> asks) {
        synchronized (monitor) {
            if (stopped) {
                return;
            }
            waitingAsks = Optional.of(List.copyOf(asks));
            if (readingTasks) {
                return;
            }
            readingTasks = true;
        }
        boolean started = false;
        try {
            io.execute(this::readTasks);
            started = true;
        } finally {
            if (!started) {
                // 실행기가 거절했다 — 다음 요청이 다시 시작할 수 있게
                synchronized (monitor) {
                    readingTasks = false;
                }
            }
        }
    }

    // I/O 스레드. 기다리는 요청이 없을 때까지 가장 최근 요청만 읽는다
    private void readTasks() {
        boolean finished = false;
        try {
            readLatest();
            finished = true;
        } finally {
            if (!finished) {
                // Error 등으로 빠져나왔다 — 다음 요청이 다시 시작할 수 있게
                synchronized (monitor) {
                    readingTasks = false;
                }
            }
        }
    }

    private void readLatest() {
        while (true) {
            List<Ask> asks;
            Map<ConversationRef, List<RunningTask>> previous;
            synchronized (monitor) {
                if (waitingAsks.isEmpty() || stopped) {
                    waitingAsks = Optional.empty();
                    readingTasks = false;
                    return;
                }
                asks = waitingAsks.get();
                waitingAsks = Optional.empty();
                previous = lastTasks;
            }
            Map<ConversationRef, List<RunningTask>> found = new HashMap<>();
            try {
                Set<ConversationRef> asked = new HashSet<>();
                for (Ask ask : asks) {
                    asked.add(ask.ref());
                    tasks(ask, previous, found);
                }
                failedReads.keySet().retainAll(asked);
                publishTasks(found);
            } catch (RuntimeException e) {
                // 여기까지 오면 버그 — 이번 읽기만 버리고 다음 요청을 받는다
                LOG.log(
                        Level.WARNING,
                        "대화가 돌리는 일을 알리다 예외가 났다: {0}",
                        e.getClass().getName());
            }
        }
    }

    // 바뀌었을 때만 알린다. 멈춘 뒤에는 알리지 않는다
    private void publishTasks(Map<ConversationRef, List<RunningTask>> found) {
        AppEvent.RunningTasksChanged event = new AppEvent.RunningTasksChanged(found);
        synchronized (monitor) {
            if (stopped || event.tasks().equals(lastTasks)) {
                return;
            }
            lastTasks = event.tasks();
        }
        state.submit(current -> new Transition<>(current, List.<AppEvent>of(event), true));
    }

    private boolean stopped() {
        synchronized (monitor) {
            return stopped;
        }
    }

    private void finished(boolean watching) {
        boolean repeat;
        synchronized (monitor) {
            repeat = again && !stopped;
            again = false;
            checking = repeat;
            if (!repeat && watching && !stopped) {
                timer = Optional.of(scheduler.schedule(INTERVAL, this::request));
            }
        }
        if (repeat) {
            io.execute(this::check);
        }
    }

    private record Target(ConversationSource source, ShellEnvironment env, AppConfig config) {}

    // 켜진 출처 × 실행 중 세션이 있는 환경 중 가져온 대화가 있는 것
    private List<Target> targets(AppState current) {
        List<Target> targets = new ArrayList<>();
        if (current.settings().isEmpty()) {
            return targets;
        }
        AppConfig config = current.settings().get();
        for (ShellEnvironment env : openEnvironments(current.sessions().leaves())) {
            for (ConversationSource source : sources) {
                if (config.toolkit().importsConversations(source.source())
                        && current.conversations().containsKey(new ImportOrigin(source.source(), env))) {
                    targets.add(new Target(source, env, config));
                }
            }
        }
        return targets;
    }

    private static Set<ShellEnvironment> openEnvironments(List<SessionLeaf> sessions) {
        Set<ShellEnvironment> open = new LinkedHashSet<>();
        for (SessionLeaf session : sessions) {
            if (session.status() instanceof SessionStatus.Running) {
                open.add(session.env());
            }
        }
        return open;
    }

    /** 확인 한 번에 찾은 것. 확인 스레드 안에서만 쓴다. */
    private static final class Found {
        final Set<ConversationRef> running = new HashSet<>();
        final Set<PaneId> judged = new HashSet<>();
        final Map<PaneId, ConversationRef> seen = new HashMap<>();
        final List<Ask> asks = new ArrayList<>();
    }

    /** 실행 중이라고 본 프로세스 — 그 대화가 돌리는 일을 물을 것. */
    private record Ask(
            ConversationSource source, ConversationQuery query, ConversationProcess process, ConversationRef ref) {}

    // 그 환경에서 셸이 실행 중인 창 → 셸 pid
    private static Map<PaneId, Long> shells(LiveSessions sessions, ShellEnvironment env) {
        Map<PaneId, Long> shells = new HashMap<>();
        for (LiveSession live : sessions.byPane().values()) {
            if (live.session().profile().env().equals(env)
                    && live.session().state() instanceof SessionState.Running(long pid, var cwd)) {
                shells.put(live.pane(), pid);
            }
        }
        return shells;
    }

    private void look(Target target, Map<PaneId, Long> shells, Found found) {
        ShellEnvironment env = target.env();
        ConversationSource source = target.source();
        Optional<ConversationQuery> query =
                ConversationQueries.of(hostFiles, source, env, target.config().toolkit());
        if (query.isEmpty()) {
            return;
        }
        List<ConversationProcess> recorded = source.processes(query.get());
        // 기록을 읽은 뒤에야 그 환경의 창을 판정한 것이다 — 홈을 모르면 판정하지 않는다
        found.judged.addAll(shells.keySet());
        for (ConversationProcess process : recorded) {
            ConversationRef ref = new ConversationRef(source.source(), process.id());
            Optional<PaneId> pane = processes.paneOf(env, process.pid(), process.started(), shells);
            if (pane.isPresent()) {
                found.running.add(ref);
                found.seen.put(pane.get(), ref);
                found.asks.add(new Ask(source, query.get(), process, ref));
            } else if (processes.runsInPane(env, process.pid(), process.started())) {
                found.running.add(ref);
                found.asks.add(new Ask(source, query.get(), process, ref));
            }
        }
    }

    // 일을 읽다 난 실패(공급자 버그 · 일시적인 I/O)는 그 대화의 직전 값을 그대로 둔다 — 줄이 깜박이지 않게, 초록 점 판정과도 무관하게.
    // 같은 원인이 주기마다 반복되므로 WARNING 은 원인이 바뀔 때만
    private void tasks(
            Ask ask, Map<ConversationRef, List<RunningTask>> previous, Map<ConversationRef, List<RunningTask>> found) {
        ConversationRef ref = ask.ref();
        Optional<List<RunningTask>> read;
        try {
            read = ask.source().tasks(ask.query(), ask.process());
        } catch (RuntimeException e) {
            String cause = e.getClass().getName();
            boolean first;
            synchronized (monitor) {
                first = !tasksFailureLogged.equals(Optional.of(cause));
                tasksFailureLogged = Optional.of(cause);
            }
            LOG.log(first ? Level.WARNING : Level.DEBUG, "대화가 돌리는 일을 읽다 예외가 났다: {0}", cause);
            read = Optional.empty();
        }
        List<RunningTask> running;
        if (read.isPresent()) {
            failedReads.remove(ref);
            running = read.get();
        } else {
            int failed = failedReads.merge(ref, 1, Integer::sum);
            running = failed <= KEEP_FAILED_READS ? previous.getOrDefault(ref, List.of()) : List.of();
        }
        if (running.isEmpty()) {
            return;
        }
        // 한 대화를 두 프로세스가 하면(드묾) 합친다 — 같은 (종류, ID) 는 한 번만
        Map<String, RunningTask> byKey = new LinkedHashMap<>();
        for (RunningTask task : found.getOrDefault(ref, List.of())) {
            byKey.put(task.kind() + ":" + task.id(), task);
        }
        for (RunningTask task : running) {
            byKey.putIfAbsent(task.kind() + ":" + task.id(), task);
        }
        List<RunningTask> merged = new ArrayList<>(byKey.values());
        merged.sort(RunningTask.ORDER);
        found.put(ref, List.copyOf(merged));
    }
}
