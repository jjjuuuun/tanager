package tanager.application.service;

import java.lang.System.Logger.Level;
import java.nio.file.Path;
import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import tanager.application.port.in.QueryToolDataUseCase;
import tanager.application.port.in.ToolDataReport;
import tanager.application.port.in.ToolDataReport.Progress;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolDataSource;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.UiDispatcher;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ToolDataPart;

/** 고른 폴더의 환경에서 공급자들을 차례로 불러 AI 도구 데이터의 크기를 모은다(FR-TK-13, #330 · #353). 결과는 저장하지 않는다. */
public final class ToolDataQueryService implements QueryToolDataUseCase {
    private static final System.Logger LOG = System.getLogger(ToolDataQueryService.class.getName());
    private static final Duration REPORT_GAP = Duration.ofMillis(250);

    private final StateActor state;
    private final List<ToolDataSource> sources;
    private final HostFiles hostFiles;
    private final Executor io;
    private final InstantSource clock;
    private final UiDispatcher ui;

    /** @param io 조회 하나를 돌릴 실행기(블로킹 I/O — 가상 스레드) */
    public ToolDataQueryService(
            StateActor state,
            List<ToolDataSource> sources,
            HostFiles hostFiles,
            Executor io,
            InstantSource clock,
            UiDispatcher ui) {
        this.state = Objects.requireNonNull(state, "state");
        this.sources = List.copyOf(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.io = Objects.requireNonNull(io, "io");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.ui = Objects.requireNonNull(ui, "ui");
    }

    @Override
    public Subscription query(ConversationScope scope, Consumer<ToolDataReport> listener) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(listener, "listener");
        AppState current = state.snapshot();
        boolean readable = BackgroundChecks.readable(current, scope.folder().env());
        Progress last = readable ? Progress.COMPLETE : Progress.ASLEEP;
        ScanRun<ToolDataPart> run = new ScanRun<>(
                clock,
                REPORT_GAP,
                ui,
                (parts, stage) -> listener.accept(
                        new ToolDataReport(scope, parts, stage == ScanRun.Stage.DONE ? last : Progress.READING)));
        if (!readable) {
            run.complete();
            return run;
        }
        try {
            io.execute(() -> read(current, scope, run));
        } catch (RejectedExecutionException e) {
            // 종료 중
            run.complete();
        }
        return run;
    }

    @Override
    public Optional<Path> hostPath(WorkspacePath path) {
        return hostFiles.hostPath(Objects.requireNonNull(path, "path"));
    }

    private void read(AppState current, ConversationScope scope, ScanRun<ToolDataPart> run) {
        ToolkitConfig toolkit =
                current.settings().map(settings -> settings.toolkit()).orElse(ToolkitConfig.defaults());
        ShellEnvironment env = scope.folder().env();
        for (ToolDataSource source : sources) {
            if (run.cancelled()) {
                return;
            }
            if (!ProviderQueries.chosen(toolkit, source.id()) || !source.supports(env)) {
                continue;
            }
            try {
                Optional<ProviderQuery> query =
                        ProviderQueries.of(hostFiles, toolkit, source.id(), env, source.variables());
                query.ifPresent(q -> source.scan(q, scope, run));
            } catch (RuntimeException e) {
                // 예외 메시지는 남기지 않는다 — 읽던 내용이 들어 있을 수 있다
                LOG.log(
                        Level.ERROR,
                        "데이터 공급자 {0} 가 예외를 던졌다(SPI 위반): {1}",
                        source.id().value(),
                        e.getClass().getName());
            }
        }
        run.complete();
    }
}
