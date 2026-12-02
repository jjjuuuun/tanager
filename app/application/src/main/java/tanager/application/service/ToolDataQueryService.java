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
import tanager.application.port.in.ToolDataReport.Entry;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ScanSink;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolDataSource;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.UiDispatcher;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ToolDataPart;

/** 환경마다 공급자를 불러 AI 도구 데이터의 크기를 모은다(FR-TK-13, #330). 결과는 저장하지 않는다. */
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
    public Subscription query(Consumer<ToolDataReport> listener) {
        Objects.requireNonNull(listener, "listener");
        ScanRun<Entry> run = new ScanRun<>(
                clock, REPORT_GAP, ui, (entries, complete) -> listener.accept(new ToolDataReport(entries, complete)));
        try {
            io.execute(() -> read(run));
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

    private void read(ScanRun<Entry> run) {
        AppState current = state.snapshot();
        ToolkitConfig toolkit =
                current.settings().map(settings -> settings.toolkit()).orElse(ToolkitConfig.defaults());
        for (ShellEnvironment env : BackgroundChecks.readable(current)) {
            for (ToolDataSource source : sources) {
                if (run.cancelled()) {
                    return;
                }
                if (ProviderQueries.chosen(toolkit, source.id()) && source.supports(env)) {
                    read(source, env, toolkit, run);
                }
            }
        }
        run.complete();
    }

    private void read(ToolDataSource source, ShellEnvironment env, ToolkitConfig toolkit, ScanRun<Entry> run) {
        try {
            Optional<ProviderQuery> query =
                    ProviderQueries.of(hostFiles, toolkit, source.id(), env, source.variables());
            query.ifPresent(q -> source.scan(q, new ScanSink<>() {
                @Override
                public void found(ToolDataPart part) {
                    run.found(new Entry(env, part));
                }

                @Override
                public boolean cancelled() {
                    return run.cancelled();
                }
            }));
        } catch (RuntimeException e) {
            // 예외 메시지는 남기지 않는다 — 읽던 내용이 들어 있을 수 있다
            LOG.log(
                    Level.ERROR,
                    "데이터 공급자 {0} 가 예외를 던졌다(SPI 위반): {1}",
                    source.id().value(),
                    e.getClass().getName());
        }
    }
}
