package tanager.application.service;

import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import tanager.application.port.in.CheckToolVersionsUseCase;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ProgramRunner;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ToolVersionSource;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.domain.history.SessionLeaf;
import tanager.domain.history.SessionStatus;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.OutdatedTool;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolVersion;

/**
 * 창이 열린 환경의 AI 도구 버전을 한 번 읽어 최소 버전과 비교한다(#392).
 *
 * <ul>
 *   <li>읽는 환경: 실행 중인 창(세션)이 있는 환경만 — Windows 도 WSL 도. 창이 없는 WSL 배포판에 {@code wsl.exe} 를 부르면 VM 이 깬다(FR-MON-02).
 *       창이 없어 읽지 않은 것은 기억하지 않는다 — 창이 열린 뒤에 물으면 그때 읽는다.
 *   <li>한 (공급자, 환경)은 앱 실행 동안 한 번 읽고 결과(모름 포함)를 기억한다 — 프로그램을 띄우는 일이 수백 ms 라 도구함을 열 때마다 하지 않는다.
 *       업데이트하면 앱을 다시 켤 때 반영된다. 홈을 몰라 읽지 못했으면 기억하지 않는다(깨어나는 VM 의 시간 초과일 수 있다).
 *   <li>읽는 중에 또 물으면 그 읽기를 같이 기다린다.
 * </ul>
 *
 * <p>상태는 {@link #monitor} 로 지킨다 — 출력 포트의 일정을 조율하는 가변 상태라 규칙 8 의 예외다(ADR-0013).
 */
public final class ToolVersionChecker implements CheckToolVersionsUseCase {
    private static final System.Logger LOG = System.getLogger(ToolVersionChecker.class.getName());

    private final StateActor state;
    private final List<ToolVersionSource> sources;
    private final HostFiles hostFiles;
    private final ProgramRunner programs;
    private final Executor io;
    private final Object monitor = new Object();

    // monitor 로 지킨다
    private final Map<Place, CompletableFuture<Optional<ToolVersion>>> known = new HashMap<>();

    private record Place(ProviderId provider, ShellEnvironment env) {}

    public ToolVersionChecker(
            StateActor state,
            List<ToolVersionSource> sources,
            HostFiles hostFiles,
            ProgramRunner programs,
            Executor io) {
        this.state = Objects.requireNonNull(state, "state");
        this.sources = List.copyOf(sources);
        this.hostFiles = Objects.requireNonNull(hostFiles, "hostFiles");
        this.programs = Objects.requireNonNull(programs, "programs");
        this.io = Objects.requireNonNull(io, "io");
    }

    @Override
    public CompletionStage<List<OutdatedTool>> outdated(ShellEnvironment env) {
        Objects.requireNonNull(env, "env");
        AppState current = state.snapshot();
        if (current.settings().isEmpty() || !hasWindow(current, env)) {
            return CompletableFuture.completedFuture(List.of());
        }
        ToolkitConfig toolkit = current.settings().get().toolkit();
        List<ToolVersionSource> due = new ArrayList<>();
        List<CompletableFuture<Optional<ToolVersion>>> reads = new ArrayList<>();
        for (ToolVersionSource source : sources) {
            if (ProviderQueries.chosen(toolkit, source.id()) && source.supports(env)) {
                due.add(source);
                reads.add(read(source, env, toolkit));
            }
        }
        return CompletableFuture.allOf(reads.toArray(CompletableFuture[]::new)).thenApply(ignored -> {
            List<OutdatedTool> outdated = new ArrayList<>();
            for (int i = 0; i < due.size(); i++) {
                ToolVersionSource source = due.get(i);
                OutdatedTool.check(
                                source.id(), env, source.minimum(), reads.get(i).join())
                        .ifPresent(outdated::add);
            }
            return List.copyOf(outdated);
        });
    }

    // 실행 중인 창이 있는 환경인가
    private static boolean hasWindow(AppState current, ShellEnvironment env) {
        for (SessionLeaf leaf : current.sessions().leaves()) {
            if (leaf.env().equals(env) && leaf.status() instanceof SessionStatus.Running) {
                return true;
            }
        }
        return false;
    }

    private CompletableFuture<Optional<ToolVersion>> read(
            ToolVersionSource source, ShellEnvironment env, ToolkitConfig toolkit) {
        Place place = new Place(source.id(), env);
        CompletableFuture<Optional<ToolVersion>> mine;
        synchronized (monitor) {
            CompletableFuture<Optional<ToolVersion>> earlier = known.get(place);
            if (earlier != null) {
                return earlier;
            }
            mine = new CompletableFuture<>();
            known.put(place, mine);
        }
        try {
            io.execute(() -> {
                try {
                    mine.complete(readNow(source, env, toolkit, place, mine));
                } catch (RuntimeException e) {
                    // 포트 · 구현의 버그 — 기억하지 않고 빈 답으로 끝내야 같은 환경을 다시 물을 수 있다
                    LOG.log(Level.ERROR, "버전 확인 중 예외: {0}", e.getClass().getName());
                    forget(place, mine);
                    mine.complete(Optional.empty());
                } catch (Error e) {
                    forget(place, mine);
                    mine.complete(Optional.empty());
                    throw e;
                }
            });
        } catch (RejectedExecutionException e) {
            // 앱이 끝나는 중 — 기억하지 않는다
            forget(place, mine);
            mine.complete(Optional.empty());
        }
        return mine;
    }

    // I/O 스레드
    private Optional<ToolVersion> readNow(
            ToolVersionSource source,
            ShellEnvironment env,
            ToolkitConfig toolkit,
            Place place,
            CompletableFuture<Optional<ToolVersion>> mine) {
        Optional<ProviderQuery> query = ProviderQueries.of(hostFiles, toolkit, source.id(), env, Set.of());
        if (query.isEmpty()) {
            forget(place, mine);
            return Optional.empty();
        }
        try {
            return source.installed(query.get(), programs);
        } catch (RuntimeException e) {
            // 예외 메시지는 남기지 않는다 — 프로그램 출력이 들어 있을 수 있다
            LOG.log(
                    Level.ERROR,
                    "버전 공급자 {0} 가 예외를 던졌다(SPI 위반): {1}",
                    source.id().value(),
                    e.getClass().getName());
            return Optional.empty();
        }
    }

    private void forget(Place place, CompletableFuture<Optional<ToolVersion>> read) {
        synchronized (monitor) {
            known.remove(place, read);
        }
    }
}
