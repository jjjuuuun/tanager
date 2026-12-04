package tanager.application.service;

import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.UnaryOperator;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.StartNotice.StartupCommandSkipped.Reason;
import tanager.application.port.out.AppProcesses;
import tanager.application.port.out.ConversationProcess;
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
 *   <li>미리 확인: 달 때 I/O 실행기에서 기록이 남았는지({@link ConversationSource#hasRecord}) · 그 대화가 이미 다른 곳에서 도는지({@link
 *       ConversationSource#processes} + {@link AppProcesses#isAlive})를 본다. 쓸 때는 그 결과만 쓴다 — 느린 파일시스템(\\wsl.localhost)을 훑는
 *       동안 사용자가 친 글자와 명령이 섞이지 않게. 결과가 {@link #VERDICT_WAIT} 안에 나오지 않으면 그냥 쓴다(claude 가 알린다).
 *   <li>쓰지 않는 경우: 기록이 없거나({@code CONVERSATION_MISSING}) 이미 돌거나({@code CONVERSATION_RUNNING}), 경로가 사라져 다른 곳에서 떴으면
 *       ({@code PATH_MISMATCH}) 쓰지 않고 알리며 그 창의 대화를 지운다. 셸이 제때 알리지 않았거나({@code TIMED_OUT} — 재부팅 직후 WSL 콜드
 *       부트) 먼저 끝났으면({@code SHELL_EXITED}) 알리고 기다림만 푼다 — 곧바로 닫으면 대화가 남아 다음 시작 때 다시 이어
 *       열고, 계속 쓰면 실행 중 확인이 연달아 두 번 못 볼 때 지워 매 시작 같은 알림이 반복되지 않는다.
 *   <li>창별 대화: 이어 열 창에 그 대화를 기다림으로 심는다 — claude 가 뜨기 전에 앱을 닫아도 다음에 다시 이어 연다. 썼으면 {@link #SETTLE} 뒤
 *       기다림을 풀어 실행 중 확인이 정하게 한다(이어 열기가 실패해 claude 가 끝났으면 지워진다).
 * </ul>
 *
 * <p>다른 인스턴스가 저장소를 쥐고 있으면(읽기 전용) 부르지 않는다 — 조립 루트가 정한다.
 */
public final class ConversationRestorer {
    /** 명령을 쓴 뒤 실행 중 확인에 맡기기까지 기다리는 시간 — claude 가 뜨고 세션 기록을 쓸 넉넉한 시간. */
    static final Duration SETTLE = Duration.ofSeconds(30);
    /** 쓸 때 미리 확인 결과를 기다리는 최대 시간. */
    static final Duration VERDICT_WAIT = Duration.ofSeconds(5);

    private static final System.Logger LOG = System.getLogger(ConversationRestorer.class.getName());

    private final StateActor state;
    private final List<ConversationSource> sources;
    private final HostFiles hostFiles;
    private final AppProcesses processes;
    private final StartupCommands commands;
    private final Scheduler scheduler;
    private final Executor io;

    /**
     * @param processes 그 대화를 하는 프로세스가 살아 있는지
     * @param scheduler 기다림을 푸는 예약
     * @param io 미리 확인(블로킹 파일 I/O)을 돌릴 실행기
     */
    public ConversationRestorer(
            StateActor state,
            List<ConversationSource> sources,
            HostFiles hostFiles,
            AppProcesses processes,
            StartupCommands commands,
            Scheduler scheduler,
            Executor io) {
        this.state = Objects.requireNonNull(state, "state");
        this.sources = List.copyOf(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.processes = Objects.requireNonNull(processes, "processes");
        this.commands = Objects.requireNonNull(commands, "commands");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.io = Objects.requireNonNull(io, "io");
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
            Guard guard = new Guard(resume.pane(), resume.folder().env(), source.get(), id, toolkit);
            commands.attach(resume.pane(), resume.folder(), source.get().resume(id), guard);
            io.execute(guard::inspect);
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

    /** 이어 열 창 하나의 미리 확인과 결과. */
    private final class Guard implements StartupCommands.Guard {
        private final PaneId pane;
        private final ShellEnvironment env;
        private final ConversationSource source;
        private final ConversationId id;
        private final ToolkitConfig toolkit;
        private final CompletableFuture<Optional<Reason>> verdict = new CompletableFuture<>();

        Guard(PaneId pane, ShellEnvironment env, ConversationSource source, ConversationId id, ToolkitConfig toolkit) {
            this.pane = pane;
            this.env = env;
            this.source = source;
            this.id = id;
            this.toolkit = toolkit;
        }

        // I/O 실행기. 확인할 수 없으면 이어서 해 본다 — 도구가 알린다
        void inspect() {
            Optional<Reason> found = Optional.empty();
            try {
                Optional<ConversationQuery> query = ConversationQueries.of(hostFiles, source, env, toolkit);
                if (query.isPresent()) {
                    found = veto(query.get());
                }
            } catch (RuntimeException e) {
                LOG.log(
                        Level.WARNING,
                        "이어 열 대화를 미리 확인하다 예외가 났다(이어서 해 본다): {0}",
                        e.getClass().getName());
            }
            verdict.complete(found);
        }

        private Optional<Reason> veto(ConversationQuery query) {
            if (!source.hasRecord(query, id)) {
                return Optional.of(Reason.CONVERSATION_MISSING);
            }
            for (ConversationProcess process : source.processes(query)) {
                if (process.id().equals(id) && processes.isAlive(env, process.pid(), process.started())) {
                    return Optional.of(Reason.CONVERSATION_RUNNING);
                }
            }
            return Optional.empty();
        }

        // 쓰기 직전(I/O 스레드). 미리 확인한 결과만 쓴다
        @Override
        public Optional<Reason> check() {
            try {
                return verdict.get(VERDICT_WAIT.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                LOG.log(Level.INFO, "이어 열 대화의 미리 확인이 늦어 확인 없이 쓴다");
                return Optional.empty();
            } catch (ExecutionException e) {
                return Optional.empty();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            }
        }

        @Override
        public void written() {
            scheduler.schedule(SETTLE, () -> change(current -> current.settle(pane)));
        }

        // 셸 쪽 사정(늦음 · 끝남)이면 지우지 않고 기다림만 풀어 실행 중 확인에 맡긴다 — 곧바로 닫으면 남아 다음 시작 때 다시 이어 열고,
        // 계속 쓰면 연달아 두 번 안 보일 때(5초 주기라 10초 넘게 뒤) 지워져 원인이 그대로여도 매 시작 알림이 반복되지 않는다
        @Override
        public void skipped(Reason reason) {
            switch (reason) {
                case TIMED_OUT, SHELL_EXITED -> change(current -> current.settle(pane));
                case PATH_MISMATCH, CONVERSATION_MISSING, CONVERSATION_RUNNING -> change(current -> current.drop(pane));
            }
        }
    }
}
