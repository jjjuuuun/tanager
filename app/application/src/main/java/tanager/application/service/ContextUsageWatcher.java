package tanager.application.service;

import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.WatchContextUseCase;
import tanager.application.port.out.Cancellable;
import tanager.application.port.out.ConversationQuery;
import tanager.application.port.out.ConversationSource;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.Scheduler;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.UiDispatcher;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.session.LiveSession;
import tanager.domain.session.SessionState;
import tanager.domain.shared.PaneId;
import tanager.domain.toolkit.ContextUsage;
import tanager.domain.workspace.PaneConversations;

/**
 * 창 머리줄의 컨텍스트 사용률(#376, FR-TK-11 확장)을 창마다 읽어 UI 로 보낸다.
 *
 * <ul>
 *   <li>어느 창: 초록 점(#322)과 창별 대화(#386)가 이 창에서 지금 돈다고 본 대화가 있는 창 — 그 창의 셸이 실행 중이고, 대화가 실행 중 집합에 있고, 복원
 *       때 심어 이어 열기를 기다리는 중이 아니다. 대화는 세션 ID 로 가리키고, 사용자의 상태줄 스크립트가 남긴 그 대화의 파일만 읽는다({@link
 *       ConversationSource#context}). 셸이 도는 환경만 보므로 WSL 은 창이 열린 배포판만이다.
 *   <li>언제 지우나: 대화가 끝나 실행 중 집합에서 빠지거나 창 · 셸이 사라지면 이벤트를 받는 즉시, 파일을 다시 읽기 전에 그 창의 값을 지운다. 시각으로 오래됐는지
 *       따지지 않는다 — 대화가 도는 동안의 값은 다음 답까지 그대로 맞다.
 *   <li>언제 읽나: 구독이 있고 볼 창이 있는 동안 {@link #INTERVAL} 마다, 그리고 대화 · 창 · 설정이 바뀌면 바로. 한 번에 하나만 읽는다. 값이 바뀔 때만
 *       보낸다.
 * </ul>
 *
 * <p>예약 · 진행 중 · 보낸 값은 {@link #monitor} 로 지킨다. 출력 포트 일정을 조율하는 가변 상태라 규칙 8 의 예외로 application 에 둔다(ADR-0013 과
 * 같은 근거). 저장하지 않는 일시 값이라 StateActor 를 거치지 않는다(monitor 컨텍스트와 같다).
 */
public final class ContextUsageWatcher implements WatchContextUseCase {
    /** 볼 창이 있는 동안 다시 읽는 간격 — 초록 점 확인(5초)과 같다. 파일 하나가 수백 바이트라 싸다. */
    static final Duration INTERVAL = Duration.ofSeconds(5);

    private static final System.Logger LOG = System.getLogger(ContextUsageWatcher.class.getName());

    private final StateActor state;
    private final List<ConversationSource> sources;
    private final HostFiles hostFiles;
    private final Scheduler scheduler;
    private final Executor io;
    private final UiDispatcher ui;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object monitor = new Object();

    // 아래는 monitor 로 지킨다
    private Optional<Cancellable> timer = Optional.empty();
    private boolean checking;
    private boolean again;
    // 창 → 보낸 값과 그 값을 읽은 대화. 창의 대화가 바뀌면 다시 읽기 전에 지우려고 대화를 같이 둔다
    private Map<PaneId, Reading> shown = Map.of();

    /** 같은 구독자를 두 번 등록해도 따로 끊을 수 있게 감싼다. */
    private static final class Listener {
        private final Consumer<Map<PaneId, ContextUsage>> callback;

        Listener(Consumer<Map<PaneId, ContextUsage>> callback) {
            this.callback = callback;
        }
    }

    /**
     * 만들면서 {@code state} 의 이벤트를 구독한다.
     *
     * @param io 읽기 한 번을 돌릴 실행기. 블로킹이라 운영은 가상 스레드
     */
    public ContextUsageWatcher(
            StateActor state,
            List<ConversationSource> sources,
            HostFiles hostFiles,
            Scheduler scheduler,
            Executor io,
            UiDispatcher ui) {
        this.state = Objects.requireNonNull(state, "state");
        this.sources = List.copyOf(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.io = Objects.requireNonNull(io, "io");
        this.ui = Objects.requireNonNull(ui, "ui");
        state.subscribe(this::onEvent);
    }

    @Override
    public Subscription subscribe(Consumer<Map<PaneId, ContextUsage>> listener) {
        Listener registration = new Listener(Objects.requireNonNull(listener, "listener"));
        listeners.add(registration);
        // 화면 스레드에서 돌 때의 최신 값을 보낸다 — 그사이 바뀐 값보다 옛 값이 늦게 닿지 않게
        ui.dispatch(() -> registration.callback.accept(current()));
        request();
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

    // actor 스레드. 볼 창이 줄었으면 읽기 전에 바로 지운다
    private void onEvent(AppEvent event) {
        boolean relevant = event instanceof AppEvent.RunningConversationsChanged
                || event instanceof AppEvent.PaneConversationsChanged
                || event instanceof AppEvent.SessionsChanged
                || event instanceof AppEvent.SettingsChanged;
        if (!relevant || listeners.isEmpty()) {
            return;
        }
        Map<PaneId, Reading> now;
        synchronized (monitor) {
            now = shown;
        }
        deliver(only(now, targets(state.snapshot())));
        request();
    }

    private void request() {
        if (listeners.isEmpty()) {
            return;
        }
        synchronized (monitor) {
            if (checking) {
                again = true;
                return;
            }
            checking = true;
            timer.ifPresent(Cancellable::cancel);
            timer = Optional.empty();
        }
        execute();
    }

    private void execute() {
        try {
            io.execute(this::check);
        } catch (RejectedExecutionException e) {
            // 종료 중이다
            synchronized (monitor) {
                checking = false;
            }
        }
    }

    // I/O 스레드
    private void check() {
        boolean watching = false;
        try {
            List<Target> targets = targets(state.snapshot());
            watching = !targets.isEmpty();
            Map<PaneId, Reading> found = new HashMap<>();
            Map<Place, Optional<ConversationQuery>> queries = new HashMap<>();
            for (Target target : targets) {
                Optional<ConversationQuery> query = queries.computeIfAbsent(
                        new Place(target.source(), target.env()), place -> query(place, target.toolkit()));
                if (query.isPresent()) {
                    read(target, query.get())
                            .ifPresent(usage -> found.put(target.pane(), new Reading(target.conversation(), usage)));
                }
            }
            // 읽는 사이 끝난 대화의 값은 보내지 않는다
            deliver(only(found, targets(state.snapshot())));
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "컨텍스트 사용률을 읽다 예외가 났다: {0}", e.getClass().getName());
        } finally {
            finished(watching);
        }
    }

    private void finished(boolean watching) {
        boolean repeat;
        synchronized (monitor) {
            repeat = again && !listeners.isEmpty();
            again = false;
            checking = repeat;
            if (!repeat && watching && !listeners.isEmpty()) {
                timer = Optional.of(scheduler.schedule(INTERVAL, this::request));
            }
        }
        if (repeat) {
            execute();
        }
    }

    private Optional<ConversationQuery> query(Place place, ToolkitConfig toolkit) {
        return ConversationQueries.of(hostFiles, place.source(), place.env(), toolkit);
    }

    // 예외 메시지는 남기지 않는다 — 읽던 내용이 들어 있을 수 있다
    private static Optional<ContextUsage> read(Target target, ConversationQuery query) {
        try {
            return target.source().context(query, target.conversation());
        } catch (RuntimeException e) {
            LOG.log(
                    Level.ERROR,
                    "대화 공급자 {0} 가 예외를 던졌다(SPI 위반): {1}",
                    target.source().source().id(),
                    e.getClass().getName());
            return Optional.empty();
        }
    }

    /**
     * 보낸 값과 다르면 보낸다. 두 스레드(actor 의 지우기 · I/O 의 읽기)가 부르므로, 화면 스레드에서 돌 때 그때의 최신 값을 읽어 보낸다 — 먼저 정한 옛 값이
     * 나중에 닿아 끝난 대화의 표시가 남는 일이 없다(같은 값을 두 번 받을 수는 있다).
     */
    private void deliver(Map<PaneId, Reading> next) {
        synchronized (monitor) {
            if (next.equals(shown)) {
                return;
            }
            shown = Map.copyOf(next);
        }
        ui.dispatch(() -> {
            Map<PaneId, ContextUsage> latest = current();
            for (Listener listener : listeners) {
                listener.callback.accept(latest);
            }
        });
    }

    // 지금 보낸 값(창 → 사용률)
    private Map<PaneId, ContextUsage> current() {
        Map<PaneId, Reading> now;
        synchronized (monitor) {
            now = shown;
        }
        Map<PaneId, ContextUsage> values = new HashMap<>();
        now.forEach((pane, reading) -> values.put(pane, reading.usage()));
        return Map.copyOf(values);
    }

    // 지금 볼 창에서 같은 대화로 읽은 값만 남긴다
    private static Map<PaneId, Reading> only(Map<PaneId, Reading> values, List<Target> targets) {
        Map<PaneId, Reading> kept = new HashMap<>();
        for (Target target : targets) {
            Reading reading = values.get(target.pane());
            if (reading != null && reading.conversation().equals(target.conversation())) {
                kept.put(target.pane(), reading);
            }
        }
        return Map.copyOf(kept);
    }

    private record Reading(ConversationId conversation, ContextUsage usage) {}

    private record Place(ConversationSource source, ShellEnvironment env) {}

    private record Target(
            PaneId pane,
            ConversationId conversation,
            ConversationSource source,
            ShellEnvironment env,
            ToolkitConfig toolkit) {}

    /** 볼 창: 셸이 실행 중이고, 그 창에서 도는 대화가 실행 중 집합에 있고, 이어 열기를 기다리지 않는다. 그 대화를 가져오는 공급자가 있어야 한다. */
    private List<Target> targets(AppState current) {
        List<Target> targets = new ArrayList<>();
        if (current.settings().isEmpty()) {
            return targets;
        }
        ToolkitConfig toolkit = current.settings().get().toolkit();
        PaneConversations panes = current.paneConversations();
        Map<PaneId, LiveSession> sessions = current.sessions().byPane();
        for (Map.Entry<PaneId, ConversationRef> entry : panes.byPane().entrySet()) {
            PaneId pane = entry.getKey();
            ConversationRef ref = entry.getValue();
            LiveSession live = sessions.get(pane);
            if (panes.waiting(pane)
                    || !current.running().contains(ref)
                    || live == null
                    || !(live.session().state() instanceof SessionState.Running)) {
                continue;
            }
            for (ConversationSource source : sources) {
                if (source.source().equals(ref.source()) && toolkit.importsConversations(source.source())) {
                    targets.add(new Target(
                            pane, ref.id(), source, live.session().profile().env(), toolkit));
                    break;
                }
            }
        }
        return targets;
    }
}
