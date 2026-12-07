package tanager.application.service;

import java.lang.System.Logger.Level;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.in.QueryArtifactsUseCase;
import tanager.application.port.out.ArtifactSource;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ScanSink;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.port.out.UiDispatcher;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ChangeSummary;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.TouchedFile;

/**
 * 공급자들을 차례로 불러 한 폴더 또는 대화 하나의 산출물을 모은다(FR-TK-12, #330). 결과는 저장하지 않는다 — 기록을 다시 읽지 않는 캐시는 공급자가 가진다.
 *
 * <p>만든 · 고친 파일을 다 찾은 뒤(임시 파일 · 작업 폴더까지) 찾은 대화 순서대로 파일마다 바뀐 줄을 세어 대화별로 {@link ArtifactPart.Changes} 를
 * 알린다(#374). 파일 내용을 읽는 일이라 목록을 먼저 다 읽었다고({@link ArtifactReport#counting} 세는 중) 보이고 뒤에 센다. 세는 것도 화면이
 * 보이는 동안의 같은 조회라 대상이 바뀌면 멈춘다. 한 조회에서 {@link #MAX_COUNTED} 개 · {@link #COUNT_BUDGET} 까지만 센다 — 못 센 파일은 수
 * 없이 남는다.
 */
public final class ArtifactQueryService implements QueryArtifactsUseCase {
    /** 부분 보고 사이의 최소 간격. */
    static final Duration REPORT_GAP = Duration.ofMillis(250);

    /** 한 조회에서 바뀐 줄을 셀 파일 수의 상한. */
    static final int MAX_COUNTED = 500;

    /** 한 조회에서 바뀐 줄을 세는 시간의 상한. */
    static final Duration COUNT_BUDGET = Duration.ofSeconds(30);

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
                (parts, stage) -> listener.accept(
                        new ArtifactReport(scope, parts, stage != ScanRun.Stage.READING, stage == ScanRun.Stage.MORE)));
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

    @Override
    public Subscription change(ChangedFile file, Consumer<FileChange> listener) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(listener, "listener");
        AtomicBoolean cancelled = new AtomicBoolean();
        try {
            io.execute(() -> {
                if (cancelled.get()) {
                    return;
                }
                FileChange change = readChange(file);
                ui.dispatch(() -> {
                    if (!cancelled.get()) {
                        listener.accept(change);
                    }
                });
            });
        } catch (RejectedExecutionException e) {
            // 종료 중 — 보낼 곳도 곧 없다
        }
        return () -> cancelled.set(true);
    }

    private FileChange readChange(ChangedFile file) {
        try {
            ToolkitConfig toolkit = config.get();
            ShellEnvironment env = file.file().file().env();
            for (ArtifactSource source : sources) {
                if (source.id().equals(file.provider())
                        && ProviderQueries.chosen(toolkit, source.id())
                        && source.supports(env)) {
                    return changeOf(source, toolkit, env, file);
                }
            }
        } catch (RuntimeException e) {
            // 창이 읽는 중으로 남지 않게 늘 답한다. 메시지는 남기지 않는다
            LOG.log(Level.ERROR, "바뀐 내용을 읽지 못했다: {0}", e.getClass().getName());
        }
        return new FileChange.NoSnapshot();
    }

    private FileChange changeOf(ArtifactSource source, ToolkitConfig toolkit, ShellEnvironment env, ChangedFile file) {
        try {
            Optional<ProviderQuery> query =
                    ProviderQueries.of(hostFiles, toolkit, source.id(), env, source.variables());
            if (query.isPresent()) {
                return source.change(query.get(), file);
            }
        } catch (RuntimeException e) {
            failed(source, e);
        }
        return new FileChange.NoSnapshot();
    }

    /** 바뀐 줄을 셀 대화 — 찾은 공급자와 그 쿼리로 묻는다. */
    private record Found(ArtifactSource source, ProviderQuery query, ConversationFiles files) {}

    private void read(ConversationScope scope, ScanRun<ArtifactPart> run) {
        ToolkitConfig toolkit = config.get();
        ShellEnvironment env = scope.folder().env();
        List<Found> found = new ArrayList<>();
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
                query.ifPresent(q -> source.scan(q, scope, new Recording(run, source, q, found)));
            } catch (RuntimeException e) {
                failed(source, e);
            }
        }
        if (!found.isEmpty()) {
            // 간격 때문에 아직 보내지 않은 대화도 세기 전에 보이고, 준비 중 글자를 내린다
            run.listed();
        }
        Budget budget = new Budget(MAX_COUNTED, clock.instant().plus(COUNT_BUDGET));
        for (Found conversation : found) {
            if (run.cancelled()) {
                return;
            }
            count(conversation, run, budget);
        }
        run.complete();
    }

    /** 한 조회에서 남은 셀 파일 수와 그칠 시각. 읽는 스레드 하나만 쓴다. */
    private static final class Budget {
        private int files;
        private final Instant until;

        Budget(int files, Instant until) {
            this.files = files;
            this.until = until;
        }

        boolean take(InstantSource clock) {
            if (files <= 0 || !clock.instant().isBefore(until)) {
                return false;
            }
            files--;
            return true;
        }
    }

    private void count(Found conversation, ScanRun<ArtifactPart> run, Budget budget) {
        ConversationFiles files = conversation.files();
        Map<WorkspacePath, ChangeSummary> summaries = new LinkedHashMap<>();
        try {
            for (TouchedFile file : files.files()) {
                if (run.cancelled()) {
                    return;
                }
                if (!budget.take(clock)) {
                    break;
                }
                summaries.put(
                        file.file(),
                        conversation
                                .source()
                                .summary(conversation.query(), new ChangedFile(files.provider(), files.id(), file)));
            }
        } catch (RuntimeException e) {
            failed(conversation.source(), e);
            return;
        }
        if (!summaries.isEmpty()) {
            run.found(new ArtifactPart.Changes(files.id(), summaries));
        }
    }

    private static void failed(ArtifactSource source, RuntimeException e) {
        // 예외 메시지는 남기지 않는다 — 읽던 내용이 들어 있을 수 있다
        LOG.log(
                Level.ERROR,
                "산출물 공급자 {0} 가 예외를 던졌다(SPI 위반): {1}",
                source.id().value(),
                e.getClass().getName());
    }

    /** 찾은 것을 그대로 넘기며 만든 · 고친 파일을 적어 둔다. 읽는 스레드 하나만 쓴다. */
    private static final class Recording implements ScanSink<ArtifactPart> {
        private final ScanRun<ArtifactPart> run;
        private final ArtifactSource source;
        private final ProviderQuery query;
        private final List<Found> found;

        Recording(ScanRun<ArtifactPart> run, ArtifactSource source, ProviderQuery query, List<Found> found) {
            this.run = run;
            this.source = source;
            this.query = query;
            this.found = found;
        }

        @Override
        public void found(ArtifactPart part) {
            if (run.cancelled()) {
                return;
            }
            run.found(part);
            if (part instanceof ArtifactPart.Files(ConversationFiles files)) {
                found.add(new Found(source, query, files));
            }
        }

        @Override
        public boolean cancelled() {
            return run.cancelled();
        }
    }
}
