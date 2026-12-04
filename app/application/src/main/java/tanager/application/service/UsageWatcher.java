package tanager.application.service;

import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.UsageReport;
import tanager.application.port.in.WatchUsageUseCase;
import tanager.application.port.out.Cancellable;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.Scheduler;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.UiDispatcher;
import tanager.application.port.out.UsageError;
import tanager.application.port.out.UsageLink;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.application.port.out.UsageSource;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolUsage;

/**
 * 도구가 남긴 사용률 파일을 {@link #INTERVAL} 마다 다시 읽어 UI 로 보낸다(FR-TK-11, #326). 파일 감시 이벤트를 쓰지 않는 까닭: {@code
 * \\wsl.localhost} 에서는 변경 알림이 오지 않는다. 파일 하나의 크기가 수 KB 라 주기마다 읽어도 싸다.
 *
 * <ul>
 *   <li>환경: 탐지된 Windows 는 늘, WSL 배포판은 실행 중 세션이 있을 때만(VM 을 깨우지 않는다, FR-MON-02). 세션이 끝난 배포판은 마지막 값을 둔다.
 *   <li>여럿이면 <b>가장 최근에 남긴 값</b>을 보인다 — 사용률은 계정에 걸리고 같은 계정을 여러 환경에서 쓰는 것이 보통이라, 최근 값이 지금에 가장
 *       가깝다. 어느 환경의 언제 값인지는 화면이 같이 보인다.
 *   <li>사용률이 빠진 채 덮어쓴 파일(대화의 첫 응답 전) · 쓰는 중인 파일이면 앞 값을 둔다. 파일이 사라지면 지운다.
 *   <li>자동 연결(#390, ADR-0025): 설정 {@code toolkit.autoConnectUsage} 가 켜져 있으면 읽기 전에 환경마다 공급자의
 *       {@link UsageSource#connect} 를 부른다 — 읽어도 되는 환경만이라 WSL 배포판은 그 배포판의 창이 처음 열릴 때다. 연결됨 · 쓰기 실패는 앱 실행
 *       동안 다시 하지 않는다. 안내만 한 상태(깨진 설정 · 인라인 명령 등)는 {@link #LINK_RETRY} 마다, 그리고 연결 방법 창을 열 때 다시 본다 — 사용자가
 *       고쳤으면 그때 연결한다. 다른 프로그램이 쓰는 중이라 못 했으면({@link UsageLinkState#BUSY}) 다음 주기에 다시 한다. 방금 연결함 · 깨진 설정 ·
 *       쓰기 실패는 그 보고에 실어 알리되, 한 환경의 같은 상태는 한 번만 알린다.
 * </ul>
 *
 * <p>상태는 {@link #monitor} 로 지킨다 — 출력 포트의 일정을 조율하는 가변 상태라 규칙 8 의 예외다(ADR-0013).
 */
public final class UsageWatcher implements WatchUsageUseCase {
    /** 다시 읽는 간격. Claude Code 는 응답마다 값을 남기므로 이보다 잦아도 사람이 볼 차이가 없다. */
    static final Duration INTERVAL = Duration.ofSeconds(15);
    /** 홈을 묻다 실패한 환경을 다시 물을 때까지의 시간 — 물을 때마다 외부 명령을 띄울 수 있다. */
    static final Duration HOME_RETRY = Duration.ofSeconds(60);
    /** 안내만 한 연결(깨진 설정 · 인라인 명령 등)을 다시 판정할 때까지의 시간 — 사용자가 고쳤으면 그때 연결한다(#390). */
    static final Duration LINK_RETRY = Duration.ofMinutes(5);

    private static final System.Logger LOG = System.getLogger(UsageWatcher.class.getName());

    private final StateActor state;
    private final List<UsageSource> sources;
    private final HostFiles hostFiles;
    private final Scheduler scheduler;
    private final Executor io;
    private final InstantSource clock;
    private final UiDispatcher ui;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object monitor = new Object();

    // 아래는 monitor 로 지킨다
    private final Map<Place, ToolUsage> latest = new HashMap<>();
    private final Map<ShellEnvironment, Instant> homeFailed = new HashMap<>();
    private Optional<CompletableFuture<Void>> reading = Optional.empty();
    private boolean again;
    private Optional<Cancellable> timer = Optional.empty();
    private Optional<ToolkitConfig> lastToolkit = Optional.empty();
    private List<ShellEnvironment> lastReadable = List.of();
    private final Map<Place, Attempt> linked = new HashMap<>();
    private final Map<Place, UsageLinkState> announced = new HashMap<>();
    private final List<UsageLink> announce = new ArrayList<>();

    /** 같은 구독자를 두 번 등록해도 따로 끊을 수 있게 감싼다. */
    private static final class Listener {
        private final Consumer<UsageReport> callback;

        Listener(Consumer<UsageReport> callback) {
            this.callback = callback;
        }
    }

    private record Place(ProviderId provider, ShellEnvironment env) {}

    /** 이번 실행에서 해 본 연결과 그 시각. */
    private record Attempt(UsageLink link, Instant at) {
        /** 다시 하지 않는다 — 연결됨, 또는 쓰다 실패함(실패를 되풀이하지 않게). */
        boolean settled() {
            return link.state() == UsageLinkState.CONNECTED || link.state() == UsageLinkState.FAILED;
        }
    }

    /** 만들면서 {@code state} 의 이벤트를 구독한다. */
    public UsageWatcher(
            StateActor state,
            List<UsageSource> sources,
            HostFiles hostFiles,
            Scheduler scheduler,
            Executor io,
            InstantSource clock,
            UiDispatcher ui) {
        this.state = Objects.requireNonNull(state, "state");
        this.sources = distinct(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.io = Objects.requireNonNull(io, "io");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.ui = Objects.requireNonNull(ui, "ui");
        state.subscribe(this::onEvent);
    }

    private static List<UsageSource> distinct(List<UsageSource> sources) {
        Map<ProviderId, UsageSource> byId = new LinkedHashMap<>();
        for (UsageSource source : sources) {
            byId.putIfAbsent(source.id(), source);
        }
        return List.copyOf(byId.values());
    }

    @Override
    public Subscription subscribe(Consumer<UsageReport> listener) {
        Listener registration = new Listener(Objects.requireNonNull(listener, "listener"));
        listeners.add(registration);
        read(false);
        return () -> {
            listeners.remove(registration);
            if (listeners.isEmpty()) {
                synchronized (monitor) {
                    timer.ifPresent(Cancellable::cancel);
                    timer = Optional.empty();
                }
            }
        };
    }

    @Override
    public CompletionStage<Void> refresh() {
        synchronized (monitor) {
            homeFailed.clear();
        }
        return read(true);
    }

    @Override
    public CompletionStage<List<UsageSetup>> setups() {
        CompletableFuture<List<UsageSetup>> setups = new CompletableFuture<>();
        synchronized (monitor) {
            // 창을 연 사용자는 고쳤을 수 있다 — 안내 상태는 지금 다시 보고, 다음 주기에 다시 연결해 본다
            linked.values().removeIf(attempt -> !attempt.settled());
        }
        execute(
                () -> {
                    List<UsageSetup> all = new ArrayList<>();
                    for (Read each : due()) {
                        query(each).ifPresent(query -> {
                            for (UsageSetup setup : setupOf(each.source(), query)) {
                                all.add(withLinkState(setup, each));
                            }
                        });
                    }
                    setups.complete(List.copyOf(all));
                },
                () -> setups.complete(List.of()));
        return setups;
    }

    private static List<UsageSetup> setupOf(UsageSource source, ProviderQuery query) {
        try {
            return source.setup(query);
        } catch (RuntimeException e) {
            broken(source, e);
            return List.of();
        }
    }

    // actor 스레드. 읽을 환경이나 위치가 바뀌었을 때만 주기를 기다리지 않는다
    private void onEvent(AppEvent event) {
        boolean relevant = event instanceof AppEvent.SettingsChanged
                || event instanceof AppEvent.EnvironmentsChanged
                || event instanceof AppEvent.SessionsChanged;
        if (!relevant) {
            return;
        }
        AppState current = state.snapshot();
        Optional<ToolkitConfig> toolkit = current.settings().map(settings -> settings.toolkit());
        List<ShellEnvironment> readable = BackgroundChecks.readable(current);
        synchronized (monitor) {
            if (toolkit.equals(lastToolkit) && readable.equals(lastReadable)) {
                return;
            }
            if (!toolkit.equals(lastToolkit)) {
                // 위치 · 쓸 도구가 바뀌었다 — 옛 위치의 값을 보이지 않고, 새 위치에 다시 연결한다
                latest.clear();
                linked.clear();
                announced.clear();
            }
            lastToolkit = toolkit;
            lastReadable = readable;
        }
        if (!listeners.isEmpty()) {
            read(true);
        }
    }

    /** @param fresh 읽는 중이면 그 읽기가 놓쳤을 변경을 위해 한 번 더 읽는가 */
    private CompletionStage<Void> read(boolean fresh) {
        CompletableFuture<Void> done;
        synchronized (monitor) {
            if (reading.isPresent()) {
                again |= fresh;
                return reading.get().copy();
            }
            done = new CompletableFuture<>();
            reading = Optional.of(done);
            timer.ifPresent(Cancellable::cancel);
            timer = Optional.empty();
        }
        execute(() -> readAll(done), () -> finish(done));
        return done.copy();
    }

    // I/O 스레드
    private void readAll(CompletableFuture<Void> done) {
        try {
            boolean more;
            do {
                synchronized (monitor) {
                    again = false;
                }
                for (Read each : due()) {
                    query(each).ifPresent(query -> {
                        connect(each, query);
                        remember(each, readOne(each.source(), query));
                    });
                }
                synchronized (monitor) {
                    more = again;
                }
            } while (more);
            deliver();
        } finally {
            finish(done);
        }
    }

    // 다음 주기를 예약하고 기다리던 쪽을 끝낸다
    private void finish(CompletableFuture<Void> done) {
        synchronized (monitor) {
            reading = Optional.empty();
            if (!listeners.isEmpty()) {
                timer = Optional.of(scheduler.schedule(INTERVAL, () -> read(false)));
            }
        }
        done.complete(null);
    }

    private record Read(UsageSource source, ShellEnvironment env, ToolkitConfig toolkit) {}

    // 설정이 고른 도구 × 지금 읽어도 되는 환경. 설정을 아직 안 읽었으면 없다
    private List<Read> due() {
        AppState current = state.snapshot();
        if (current.settings().isEmpty()) {
            return List.of();
        }
        ToolkitConfig toolkit = current.settings().get().toolkit();
        List<Read> due = new ArrayList<>();
        for (UsageSource source : sources) {
            if (!ProviderQueries.chosen(toolkit, source.id())) {
                continue;
            }
            for (ShellEnvironment env : BackgroundChecks.readable(current)) {
                if (source.supports(env)) {
                    due.add(new Read(source, env, toolkit));
                }
            }
        }
        return due;
    }

    private Optional<ProviderQuery> query(Read read) {
        ShellEnvironment env = read.env();
        Instant now = clock.instant();
        synchronized (monitor) {
            Instant failed = homeFailed.get(env);
            if (failed != null && failed.plus(HOME_RETRY).isAfter(now)) {
                return Optional.empty();
            }
        }
        Optional<ProviderQuery> query = ProviderQueries.of(
                hostFiles,
                read.toolkit(),
                read.source().id(),
                env,
                read.source().variables());
        synchronized (monitor) {
            if (query.isEmpty()) {
                homeFailed.put(env, now);
            } else {
                homeFailed.remove(env);
            }
        }
        return query;
    }

    // 켜져 있으면 연결한다. 연결됨 · 실패는 이번 실행에서 다시 하지 않고, 안내 상태는 LINK_RETRY 마다 다시 본다. BUSY 는 기록하지 않아 다음 주기에 다시
    // 한다. 같은 상태를 두 번 알리지 않는다
    private void connect(Read read, ProviderQuery query) {
        Place place = new Place(read.source().id(), read.env());
        Instant now = clock.instant();
        synchronized (monitor) {
            Attempt tried = linked.get(place);
            if (!read.toolkit().autoConnectUsage()
                    || (tried != null
                            && (tried.settled() || tried.at().plus(LINK_RETRY).isAfter(now)))) {
                return;
            }
        }
        UsageLink link;
        try {
            link = read.source().connect(query);
        } catch (RuntimeException e) {
            broken(read.source(), e);
            link = UsageLink.of(read.env(), UsageLinkState.FAILED);
        }
        synchronized (monitor) {
            if (link.state() == UsageLinkState.BUSY) {
                return;
            }
            linked.put(place, new Attempt(link, now));
            if (worthAnnouncing(link) && announced.get(place) != link.state()) {
                announce.add(link);
                announced.put(place, link.state());
            }
        }
    }

    // 알 일: 방금 연결함 · 깨진 설정 · 쓰기 실패. 안내만 할 경우는 연결 방법 창이 보인다
    private static boolean worthAnnouncing(UsageLink link) {
        return link.changed()
                || link.state() == UsageLinkState.BROKEN_SETTINGS
                || link.state() == UsageLinkState.FAILED;
    }

    // 연결 방법 창이 보일 상태: 연결할 수 있는데 안 됐으면 꺼져 있어서인지, 앞서 해 본 결과(쓰기 실패 등)인지
    private UsageSetup withLinkState(UsageSetup setup, Read read) {
        if (setup.link() != UsageLinkState.NOT_CONNECTED) {
            return setup;
        }
        if (!read.toolkit().autoConnectUsage()) {
            return setup.withLink(UsageLinkState.OFF);
        }
        Attempt tried;
        synchronized (monitor) {
            tried = linked.get(new Place(read.source().id(), read.env()));
        }
        return tried == null ? setup : setup.withLink(tried.link().state());
    }

    private static Result<ToolUsage, UsageError> readOne(UsageSource source, ProviderQuery query) {
        try {
            return source.read(query);
        } catch (RuntimeException e) {
            broken(source, e);
            return Result.err(UsageError.UNREADABLE);
        }
    }

    // 예외 메시지는 남기지 않는다 — 읽던 내용이 들어 있을 수 있다
    private static void broken(UsageSource source, RuntimeException e) {
        LOG.log(
                Level.ERROR,
                "사용률 공급자 {0} 가 예외를 던졌다(SPI 위반): {1}",
                source.id().value(),
                e.getClass().getName());
    }

    private void remember(Read read, Result<ToolUsage, UsageError> result) {
        Place place = new Place(read.source().id(), read.env());
        synchronized (monitor) {
            switch (result) {
                case Result.Ok<ToolUsage, UsageError>(ToolUsage usage) -> latest.put(place, usage);
                case Result.Err<ToolUsage, UsageError>(UsageError error) -> {
                    if (error == UsageError.NOT_CONNECTED) {
                        latest.remove(place);
                    }
                }
            }
        }
    }

    private void deliver() {
        UsageReport report;
        synchronized (monitor) {
            report = new UsageReport(newest(latest.values()), announce);
            announce.clear();
        }
        ui.dispatch(() -> {
            for (Listener listener : listeners) {
                listener.callback.accept(report);
            }
        });
    }

    private static Optional<ToolUsage> newest(Iterable<ToolUsage> all) {
        Optional<ToolUsage> newest = Optional.empty();
        for (ToolUsage usage : all) {
            if (newest.isEmpty() || usage.at().isAfter(newest.get().at())) {
                newest = Optional.of(usage);
            }
        }
        return newest;
    }

    // 종료 중이라 실행기가 거절하면 기다리는 쪽이 멈추지 않게 대신 끝낸다
    private void execute(Runnable task, Runnable rejected) {
        try {
            io.execute(task);
        } catch (RejectedExecutionException e) {
            rejected.run();
        }
    }
}
