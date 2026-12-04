package tanager.application.service;

import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.StartNotice.StartupCommandSkipped.Reason;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConversationQuery;
import tanager.application.port.out.ConversationSource;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.Scheduler;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.PaneId;
import tanager.domain.workspace.PaneConversations;
import tanager.domain.workspace.WorkspaceSnapshot;

/**
 * 앱을 다시 켤 때 창에서 돌던 대화를 그 창에서 이어 연다(#386, FR-RES-02 확장). 트리의 "이어서 하기"(FR-TK-09)와 같은 {@link StartupCommands}
 * 경로다 — 창의 첫 셸이 저장한 경로에서 뜨면 {@link ConversationSource#resume} 명령을 입력한다. 명령은 출처의 공급자가 정한다(application 은
 * {@code claude} 를 모른다).
 *
 * <ul>
 *   <li>무엇을: 저장한 스냅샷의 {@link WorkspaceSnapshot#resumes()} — 경로가 있는 창, 같은 대화는 한 창만.
 *   <li>끄기: 설정 {@code toolkit.resumeOnRestore} 가 꺼졌거나 그 출처의 대화를 가져오지 않으면({@link ToolkitConfig#resumesConversations})
 *       셸만 연다.
 *   <li>기록이 없어졌으면: 쓰기 직전에 {@link ConversationSource#hasRecord} 로 보고, 없으면 쓰지 않고 알린다(상태줄). 경로가 사라져 다른 곳에서
 *       떴거나 셸이 제때 준비되지 않아도 {@link StartupCommands} 가 알리고 쓰지 않는다.
 *   <li>창별 대화: 이어 열 창에 그 대화를 기다림으로 심는다 — claude 가 뜨기 전에 앱을 닫아도 다음에 다시 이어 연다. 쓰지 않기로 하면 지우고, 썼으면
 *       {@link #SETTLE} 뒤 기다림을 풀어 실행 중 확인이 정하게 한다(이어 열기가 실패해 claude 가 끝났으면 지워진다).
 * </ul>
 */
public final class ConversationRestorer {
    /** 명령을 쓴 뒤 실행 중 확인에 맡기기까지 기다리는 시간 — claude 가 뜨고 세션 기록을 쓸 넉넉한 시간. */
    static final Duration SETTLE = Duration.ofSeconds(30);

    private static final System.Logger LOG = System.getLogger(ConversationRestorer.class.getName());

    private final StateActor state;
    private final List<ConversationSource> sources;
    private final HostFiles hostFiles;
    private final StartupCommands commands;
    private final Scheduler scheduler;

    /**
     * @param scheduler 기다림을 푸는 예약
     */
    public ConversationRestorer(
            StateActor state,
            List<ConversationSource> sources,
            HostFiles hostFiles,
            StartupCommands commands,
            Scheduler scheduler) {
        this.state = Objects.requireNonNull(state, "state");
        this.sources = List.copyOf(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.commands = Objects.requireNonNull(commands, "commands");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

    /**
     * 복원한 스냅샷의 창별 대화를 이어 열게 단다. UI 가 창의 셸을 띄우기 <b>전에</b> 한 번 부른다 — 시작 명령은 창의 첫 셸에만 달린다.
     *
     * @param toolkit 시작 때 읽은 설정(이어 열기 · 가져오기 켬 여부)
     * @return 이어 열기로 단 창 수
     */
    public int resume(Optional<WorkspaceSnapshot> snapshot, ToolkitConfig toolkit) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(toolkit, "toolkit");
        if (snapshot.isEmpty()) {
            return 0;
        }
        int attached = 0;
        PaneConversations seeded = PaneConversations.empty();
        for (WorkspaceSnapshot.Resume resume : snapshot.get().resumes()) {
            Optional<ConversationSource> source = sourceOf(resume);
            if (source.isEmpty() || !toolkit.resumesConversations(source.get().source())) {
                continue;
            }
            ConversationId id = resume.conversation().id();
            seeded = seeded.seed(resume.pane(), resume.conversation());
            commands.attach(
                    resume.pane(),
                    resume.folder(),
                    source.get().resume(id),
                    new Guard(resume.pane(), resume.folder().env(), source.get(), id, toolkit));
            attached++;
        }
        if (attached > 0) {
            PaneConversations planted = seeded;
            change(current -> {
                PaneConversations next = current;
                for (var entry : planted.byPane().entrySet()) {
                    next = next.seed(entry.getKey(), entry.getValue());
                }
                return next;
            });
        }
        return attached;
    }

    private Optional<ConversationSource> sourceOf(WorkspaceSnapshot.Resume resume) {
        for (ConversationSource source : sources) {
            if (source.source().equals(resume.conversation().source())) {
                return Optional.of(source);
            }
        }
        return Optional.empty();
    }

    private void change(UnaryOperator<PaneConversations> how) {
        state.submit(current -> {
            PaneConversations before = current.paneConversations();
            PaneConversations after = how.apply(before);
            if (after.equals(before)) {
                return new Transition<>(current, List.of(), false);
            }
            List<AppEvent> events = after.byPane().equals(before.byPane())
                    ? List.of()
                    : List.of(new AppEvent.PaneConversationsChanged(after.byPane()));
            return new Transition<>(current.withPaneConversations(after), events, true);
        });
    }

    /** 이어 열 창 하나의 쓰기 직전 확인과 결과. */
    private final class Guard implements StartupCommands.Guard {
        private final PaneId pane;
        private final ShellEnvironment env;
        private final ConversationSource source;
        private final ConversationId id;
        private final ToolkitConfig started;

        Guard(PaneId pane, ShellEnvironment env, ConversationSource source, ConversationId id, ToolkitConfig started) {
            this.pane = pane;
            this.env = env;
            this.source = source;
            this.id = id;
            this.started = started;
        }

        // I/O 스레드. 확인할 수 없으면 이어서 해 본다 — 도구가 알린다
        @Override
        public Optional<Reason> check() {
            try {
                ToolkitConfig toolkit =
                        state.snapshot().settings().map(AppConfig::toolkit).orElse(started);
                Optional<ConversationQuery> query = ConversationQueries.of(hostFiles, source, env, toolkit);
                if (query.isPresent() && !source.hasRecord(query.get(), id)) {
                    return Optional.of(Reason.CONVERSATION_MISSING);
                }
            } catch (RuntimeException e) {
                LOG.log(
                        Level.WARNING,
                        "이어 열 대화의 기록을 확인하다 예외가 났다: {0}",
                        e.getClass().getName());
            }
            return Optional.empty();
        }

        @Override
        public void written() {
            scheduler.schedule(SETTLE, () -> change(current -> current.settle(pane)));
        }

        @Override
        public void skipped(Reason reason) {
            change(current -> current.drop(pane));
        }
    }
}
