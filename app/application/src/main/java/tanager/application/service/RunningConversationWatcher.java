package tanager.application.service;

import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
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
import tanager.application.port.out.ShellHome;
import tanager.application.state.AppState;
import tanager.application.state.RunningConversationsChecked;
import tanager.application.state.StateActor;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.SessionLeaf;
import tanager.domain.history.SessionStatus;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.session.LiveSessions;

/**
 * 가져온 대화 중 지금 이 앱의 창에서 실행 중인 것을 찾아 상태에 알린다(#322 — 사이드바 대화 줄의 초록 점).
 *
 * <ul>
 *   <li>무엇을: 실행 중 세션(셸)이 있고 가져온 대화가 있는 환경만. 창이 없으면 창에서 도는 대화도 없고, 가져온 대화가 없으면 점을 찍을 줄이 없다. 그래서
 *       VM 을 깨우지 않고 홈도 새로 묻지 않는다(대화를 읽을 때 기억한 값을 쓴다 — {@code wsl.exe} 를 더 부르지 않는다, NFR-10).
 *   <li>어떻게: 도구가 적어 둔 프로세스({@link ConversationSource#processes})를 하나씩 {@link AppProcesses#runsInPane} 로 확인한다. 도구가
 *       적은 상태 글자(busy · idle)는 믿지 않는다 — 프로세스가 끝난 뒤에도 남는다.
 *   <li>언제: 세션이 도는 환경 · 설정 · 대화 목록이 바뀌면 바로, 볼 환경이 있는 동안은 {@link #INTERVAL} 마다. 확인은 한 번에 하나다.
 * </ul>
 *
 * <p>예약 · 진행 중은 {@link #monitor} 로 지킨다. 출력 포트 일정을 조율하는 가변 상태라 규칙 8 의 예외로 application 에 둔다(ADR-0013 과 같은
 * 근거).
 */
public final class RunningConversationWatcher {
    /** 볼 환경이 있는 동안 다시 확인하는 간격. */
    static final Duration INTERVAL = Duration.ofSeconds(5);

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

    private void request() {
        synchronized (monitor) {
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
            Set<ConversationRef> running = new HashSet<>();
            for (Target target : targets) {
                running.addAll(running(target));
            }
            if (!running.equals(current.running())) {
                state.submit(new RunningConversationsChecked(running));
            }
        } catch (RuntimeException e) {
            // 공급자 · 플랫폼 구현의 버그 — 이번 확인만 버리고 다음 주기에 다시 해 본다
            LOG.log(Level.WARNING, "실행 중 대화를 확인하다 예외가 났다: {0}", e.getClass().getName());
        } finally {
            finished(watching);
        }
    }

    private void finished(boolean watching) {
        boolean repeat;
        synchronized (monitor) {
            repeat = again;
            again = false;
            checking = repeat;
            if (!repeat && watching) {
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

    private Set<ConversationRef> running(Target target) {
        ShellEnvironment env = target.env();
        ConversationSource source = target.source();
        Optional<ShellHome> home = hostFiles.home(env, source.variables()).value();
        if (home.isEmpty()) {
            return Set.of();
        }
        ConversationQuery query = new ConversationQuery(
                env,
                home.get().home(),
                home.get().variables(),
                target.config().toolkit().pathsFor(source.source(), env),
                hostFiles::hostPath);
        Set<ConversationRef> running = new HashSet<>();
        for (ConversationProcess process : source.processes(query)) {
            if (processes.runsInPane(env, process.pid(), process.started())) {
                running.add(new ConversationRef(source.source(), process.id()));
            }
        }
        return running;
    }
}
