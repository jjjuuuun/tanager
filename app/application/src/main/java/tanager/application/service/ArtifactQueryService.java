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
import java.util.function.Supplier;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.in.QueryArtifactsUseCase;
import tanager.application.port.out.ArtifactSource;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.UiDispatcher;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ConversationScope;

/** 공급자들을 차례로 불러 한 폴더 또는 대화 하나의 산출물을 모은다(FR-TK-12, #330). 결과는 저장하지 않는다 — 기록을 다시 읽지 않는 캐시는 공급자가 가진다. */
public final class ArtifactQueryService implements QueryArtifactsUseCase {
    /** 부분 보고 사이의 최소 간격. */
    static final Duration REPORT_GAP = Duration.ofMillis(250);

    private static final System.Logger LOG = System.getLogger(ArtifactQueryService.class.getName());

    private final List<ArtifactSource> sources;
    private final HostFiles hostFiles;
    private final Supplier<ToolkitConfig> config;
    private final Executor io;
    private final InstantSource clock;
    private final UiDispatcher ui;

    /** @param io 조회 하나를 돌릴 실행기(블로킹 I/O — 가상 스레드) */
    public ArtifactQueryService(
            List<ArtifactSource> sources,
            HostFiles hostFiles,
            Supplier<ToolkitConfig> config,
            Executor io,
            InstantSource clock,
            UiDispatcher ui) {
        this.sources = List.copyOf(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.config = Objects.requireNonNull(config, "config");
        this.io = Objects.requireNonNull(io, "io");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.ui = Objects.requireNonNull(ui, "ui");
    }

    @Override
    public Subscription query(ConversationScope scope, Consumer<ArtifactReport> listener) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(listener, "listener");
        ScanRun<ArtifactPart> run = new ScanRun<>(
                clock,
                REPORT_GAP,
                ui,
                (parts, complete) -> listener.accept(new ArtifactReport(scope, parts, complete)));
        try {
            io.execute(() -> read(scope, run));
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

    private void read(ConversationScope scope, ScanRun<ArtifactPart> run) {
        ToolkitConfig toolkit = config.get();
        ShellEnvironment env = scope.folder().env();
        for (ArtifactSource source : sources) {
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
                        "산출물 공급자 {0} 가 예외를 던졌다(SPI 위반): {1}",
                        source.id().value(),
                        e.getClass().getName());
            }
        }
        run.complete();
    }
}
