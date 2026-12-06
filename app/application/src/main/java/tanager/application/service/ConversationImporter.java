package tanager.application.service;

import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.ConversationReads;
import tanager.application.port.in.ImportConversationsUseCase;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConversationError;
import tanager.application.port.out.ConversationQuery;
import tanager.application.port.out.ConversationScan;
import tanager.application.port.out.ConversationSource;
import tanager.application.port.out.HomeError;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.ShellHome;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.state.AppState;
import tanager.application.state.ConversationsCleared;
import tanager.application.state.ConversationsScanned;
import tanager.application.state.ConversationsUnavailable;
import tanager.application.state.HistoryStore;
import tanager.application.state.StateActor;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.shared.Result;

/**
 * AI 도구의 이전 대화를 백그라운드로 읽어 이력 · 상태에 넣는다(FR-TK-09 · FR-MON-02, #215, ADR-0020).
 *
 * <ul>
 *   <li>언제: 설정을 읽고 이력을 불러온 뒤에만. Windows 는 셸 탐지가 끝나면(환경 순서에 있으면) 한 번, WSL 배포판은 그 배포판에 실행 중
 *       세션이 생기면 한 번 — {@code \\wsl.localhost} 를 읽으면 VM 이 깨기 때문이다(MissingPathScanner 와 같은 원칙). 창 활성화
 *       ({@link #refresh}) 때는 마지막 읽기에서 {@link #STALE_AFTER} 가 지난 origin 을 다시 읽는다(WSL 은 여전히 세션이 있을 때만).
 *   <li>어떻게: 홈({@link HostFiles#home}) → 호스트 경로 → {@link ConversationSource#scan} → {@link ConversationsScanned}. 같은
 *       origin 의 읽기는 한 번에 하나다. 홈을 모르면 읽지 않고 {@link #RETRY_AFTER} 뒤의 다음 계기(세션 · 이력 · 창 활성화)에 다시
 *       해 본다(#387 — 전에는 60초 뒤 창 활성화까지 기다렸다).
 *   <li>끄기: 설정({@code toolkit.importClaudeProjects} · {@code toolkit.providers})이 그 출처를 끄면 읽지 않고 목록을 지운다
 *       ({@link ConversationsCleared}). 다시 켜면 그 설정 변경이 계기가 되어 읽는다.
 *   <li>실패: 형식을 모르거나 읽을 수 없으면 그 origin 을 이번 실행 동안 끄고 한 번 알린다({@link ConversationsUnavailable}). 기록
 *       폴더가 없으면 조용히 빈 목록이다.
 * </ul>
 *
 * <p>처음 읽기(이번 실행에서 아직 결과를 반영하지 못한 origin)는 맡길 때부터 결과를 상태에 반영할 때까지 {@link #watchReads} 로 알린다(#387).
 * 같은 origin 의 다음 읽기는 결과가 상태에 반영된 뒤에야 맡긴다.
 *
 * <p>읽은 시각 · 진행 중 · 꺼진 origin 은 {@link #monitor} 로 지킨다 — 이벤트 콜백(actor 스레드) · 창 활성화(EDT) · 읽기(I/O 스레드)가
 * 함께 만진다. 출력 포트 일정을 조율하는 가변 상태라 규칙 8 의 예외로 application 에 둔다(ADR-0013 과 같은 근거).
 */
public final class ConversationImporter implements ImportConversationsUseCase {
    /** 창 활성화 때 다시 읽을 만큼 지난 시간. */
    static final Duration STALE_AFTER = Duration.ofSeconds(60);

    /** 홈을 몰라 읽지 못한 origin 을 다음 계기에 다시 해 볼 때까지 쉬는 시간(#387). 계기가 몰려도 wsl.exe 를 거듭 띄우지 않게. */
    static final Duration RETRY_AFTER = Duration.ofSeconds(10);

    private static final System.Logger LOG = System.getLogger(ConversationImporter.class.getName());

    private final StateActor state;
    private final List<ConversationSource> sources;
    private final HostFiles hostFiles;
    private final Executor io;
    private final InstantSource clock;
    private final Object monitor = new Object();

    // 아래는 monitor 로 지킨다
    private final Map<ImportOrigin, Instant> readAt = new HashMap<>();
    private final Set<ImportOrigin> inFlight = new HashSet<>();
    private final Set<ImportOrigin> failed = new HashSet<>();
    // 처음 읽는 중인 origin → 맡긴 시각, 이번 실행에서 결과를 반영한 origin(#387)
    private final Map<ImportOrigin, Instant> loading = new HashMap<>();
    private final Set<ImportOrigin> loaded = new HashSet<>();
    // 읽지 못한(홈을 모름 등) origin → 이 시각 전에는 다시 맡기지 않는다
    private final Map<ImportOrigin, Instant> retryAt = new HashMap<>();
    private Optional<ToolkitConfig> lastToolkit = Optional.empty();
    // 바뀐 순서대로 받게 monitor 안에서 부른다
    private final List<Consumer<ConversationReads>> watchers = new CopyOnWriteArrayList<>();

    /**
     * 만들면서 {@code state} 의 이벤트를 구독한다. 셸 탐지 · 설정 · 이력 불러오기보다 먼저 만들어야 첫 계기를 놓치지 않는다.
     *
     * @param sources 찾은 공급자(등록 순). 같은 출처가 또 나오면 앞의 것만 쓴다
     * @param io 읽기 하나를 돌릴 실행기. 블로킹이라 운영은 가상 스레드
     */
    public ConversationImporter(
            StateActor state, List<ConversationSource> sources, HostFiles hostFiles, Executor io, InstantSource clock) {
        this.state = Objects.requireNonNull(state, "state");
        this.sources = distinct(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.io = Objects.requireNonNull(io, "io");
        this.clock = Objects.requireNonNull(clock, "clock");
        state.subscribe(this::onEvent);
    }

    private static List<ConversationSource> distinct(List<ConversationSource> sources) {
        Map<VisitSource, ConversationSource> bySource = new LinkedHashMap<>();
        for (ConversationSource source : sources) {
            if (bySource.putIfAbsent(source.source(), source) != null) {
                LOG.log(
                        Level.WARNING,
                        "같은 출처의 대화 공급자가 또 있어 뺀다: {0}",
                        source.source().id());
            }
        }
        return List.copyOf(bySource.values());
    }

    @Override
    public void refresh() {
        scan(Optional.of(STALE_AFTER));
    }

    @Override
    public Subscription watchReads(Consumer<ConversationReads> listener) {
        Objects.requireNonNull(listener, "listener");
        // 같은 콜백을 두 번 붙여도 따로 끊기게 감싼다
        Consumer<ConversationReads> watcher = listener::accept;
        synchronized (monitor) {
            watchers.add(watcher);
            tell(watcher, new ConversationReads(loading));
        }
        return () -> watchers.remove(watcher);
    }

    // monitor 안에서 부른다
    private void publishReads() {
        ConversationReads now = new ConversationReads(loading);
        for (Consumer<ConversationReads> watcher : watchers) {
            tell(watcher, now);
        }
    }

    private static void tell(Consumer<ConversationReads> watcher, ConversationReads reads) {
        try {
            watcher.accept(reads);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "읽는 중 구독자가 예외를 던졌다 — 다른 구독자는 계속 받는다", e);
        }
    }

    // actor 스레드. 콜백 시점의 snapshot 이 이 이벤트를 낸 전이의 결과다
    private void onEvent(AppEvent event) {
        if (event instanceof AppEvent.SettingsChanged(AppConfig config)) {
            clearTurnedOff(config);
            scan(Optional.empty());
        } else if (event instanceof AppEvent.EnvironmentsChanged
                || event instanceof AppEvent.SessionsChanged
                // 이력 불러오기(시작 뒤 한 번)를 기다린 읽기를 놓치지 않게. 읽은 origin 은 건너뛰므로 싸다
                || event instanceof AppEvent.HistoryChanged) {
            scan(Optional.empty());
        }
    }

    // 꺼진 출처의 목록을 지우고 읽은 시각을 잊는다 — 다시 켜면 그 설정 변경에 바로 읽게. 위치 지정이 바뀐 origin 도 잊어 새 위치로 곧 읽는다(#251)
    private void clearTurnedOff(AppConfig config) {
        ToolkitConfig toolkit = config.toolkit();
        synchronized (monitor) {
            Optional<ToolkitConfig> before = lastToolkit;
            for (var it = readAt.keySet().iterator(); it.hasNext(); ) {
                ImportOrigin origin = it.next();
                if (!toolkit.importsConversations(origin.source())
                        || before.map(old -> moved(old, toolkit, origin)).orElse(false)) {
                    it.remove();
                    // 목록을 지우거나 새 위치로 다시 읽는다 — 다음 읽기는 처음 읽기다
                    loaded.remove(origin);
                }
            }
            lastToolkit = Optional.of(toolkit);
        }
        for (ImportOrigin origin : state.snapshot().conversations().keySet()) {
            if (!config.toolkit().importsConversations(origin.source())) {
                state.submit(new ConversationsCleared(Optional.of(origin)));
            }
        }
    }

    private static boolean moved(ToolkitConfig before, ToolkitConfig after, ImportOrigin origin) {
        return !before.pathsFor(origin.source(), origin.env()).equals(after.pathsFor(origin.source(), origin.env()));
    }

    // 읽은 적 없는 origin, staleAfter 가 있으면 그만큼 지난 origin 도 맡긴다
    private void scan(Optional<Duration> staleAfter) {
        AppState current = state.snapshot();
        if (current.settings().isEmpty() || current.store() instanceof HistoryStore.Loading) {
            return;
        }
        AppConfig config = current.settings().get();
        List<ShellEnvironment> watched = BackgroundChecks.readable(current);
        Instant now = clock.instant();
        List<Read> due = new ArrayList<>();
        synchronized (monitor) {
            boolean first = false;
            for (ConversationSource source : sources) {
                if (!config.toolkit().importsConversations(source.source())) {
                    continue;
                }
                for (ShellEnvironment env : watched) {
                    ImportOrigin origin = new ImportOrigin(source.source(), env);
                    if (source.supports(env)
                            && !failed.contains(origin)
                            && !inFlight.contains(origin)
                            && !Optional.ofNullable(retryAt.get(origin))
                                    .map(at -> at.isAfter(now))
                                    .orElse(false)
                            && BackgroundChecks.due(Optional.ofNullable(readAt.get(origin)), staleAfter, now)) {
                        inFlight.add(origin);
                        readAt.put(origin, now);
                        if (!loaded.contains(origin)) {
                            loading.put(origin, now);
                            first = true;
                        }
                        due.add(new Read(source, origin, now, config.toolkit().pathsFor(source.source(), env)));
                    }
                }
            }
            if (first) {
                publishReads();
            }
        }
        for (Read read : due) {
            io.execute(() -> read(read));
        }
    }

    private record Read(ConversationSource source, ImportOrigin origin, Instant at, Map<String, PathSetting> paths) {}

    // I/O 스레드. 결과를 상태에 반영한 뒤(읽지 못했으면 바로) 이 origin 의 읽기를 끝낸다
    private void read(Read read) {
        CompletionStage<?> applied = CompletableFuture.completedFuture(null);
        boolean answered = false;
        try {
            ShellEnvironment env = read.origin().env();
            Optional<ShellHome> home = home(env, read.source().variables());
            if (home.isEmpty()) {
                return;
            }
            ConversationQuery query = new ConversationQuery(
                    env, home.get().home(), home.get().variables(), read.paths(), hostFiles::hostPath);
            Result<ConversationScan, ConversationError> result;
            try {
                result = read.source().scan(query);
            } catch (RuntimeException e) {
                LOG.log(
                        Level.ERROR,
                        "대화 공급자가 예외를 던졌다 — 읽을 수 없음으로 본다: {0}",
                        e.getClass().getName());
                result = Result.err(new ConversationError.Unreadable());
            }
            applied = switch (result) {
                case Result.Ok<ConversationScan, ConversationError>(ConversationScan scan) ->
                    state.submit(new ConversationsScanned(read.origin(), read.at(), scan));
                case Result.Err<ConversationScan, ConversationError>(ConversationError error) -> failed(read, error);
            };
            answered = true;
        } finally {
            boolean done = answered;
            // 반영하지 못했으면(actor 가 거부 · 명령 예외) 다음에 다시 처음 읽기다. 실행기가 일을 버리면(종료) 진행 중으로 남는다 — 종료 때만이다
            applied.whenComplete((_, failure) -> settled(read.origin(), done && failure == null));
        }
    }

    // 읽기 하나가 끝났다. answered 면 이번 실행에서 결과를 반영한 origin 이다. 아니면 읽은 시각을 잊어 RETRY_AFTER 뒤의 다음 계기에 다시 읽는다
    private void settled(ImportOrigin origin, boolean answered) {
        Instant now = clock.instant();
        synchronized (monitor) {
            inFlight.remove(origin);
            if (answered) {
                loaded.add(origin);
                retryAt.remove(origin);
            } else {
                readAt.remove(origin);
                retryAt.put(origin, now.plus(RETRY_AFTER));
            }
            if (loading.remove(origin) != null) {
                publishReads();
            }
        }
    }

    // 홈(그 환경의 경로)과 원한 환경 변수. 홈을 모르거나 이 앱이 열 수 없으면 empty — RETRY_AFTER 뒤의 다음 계기에 다시 해 본다
    private Optional<ShellHome> home(ShellEnvironment env, Set<String> variables) {
        Result<ShellHome, HomeError> home;
        try {
            home = hostFiles.home(env, variables);
        } catch (RuntimeException e) {
            LOG.log(
                    Level.WARNING,
                    "홈을 묻다 예외가 났다 — 다음에 다시 해 본다: {0}",
                    e.getClass().getName());
            return Optional.empty();
        }
        Optional<ShellHome> known =
                home.value().filter(h -> hostFiles.hostPath(h.home()).isPresent());
        if (known.isEmpty()) {
            LOG.log(Level.INFO, "{0} 의 홈을 몰라 대화를 읽지 않는다 — 다음에 다시 해 본다", env);
        }
        return known;
    }

    private CompletionStage<?> failed(Read read, ConversationError error) {
        ImportOrigin origin = read.origin();
        return switch (error) {
            case ConversationError.NoHistory() ->
                state.submit(new ConversationsScanned(origin, read.at(), new ConversationScan(List.of(), 0)));
            case ConversationError.UnknownFormat() -> disable(origin, new AppEvent.ImportProblem.UnknownFormat(origin));
            case ConversationError.Unreadable() -> disable(origin, new AppEvent.ImportProblem.Unreadable(origin));
        };
    }

    private CompletionStage<?> disable(ImportOrigin origin, AppEvent.ImportProblem problem) {
        LOG.log(Level.WARNING, "이번 실행 동안 대화를 가져오지 않는다: {0}", problem.describe());
        synchronized (monitor) {
            failed.add(origin);
        }
        return state.submit(new ConversationsUnavailable(problem));
    }
}
