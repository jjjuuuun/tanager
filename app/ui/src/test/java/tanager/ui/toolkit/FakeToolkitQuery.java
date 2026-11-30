package tanager.ui.toolkit;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import tanager.application.port.in.QueryToolkitUseCase;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitView;

/** {@link QueryToolkitUseCase} 의 수작업 Fake. 조회마다 미완료 future 를 주고 테스트가 {@link #complete} 로 끝낸다. 한 스레드에서 쓴다. */
final class FakeToolkitQuery implements QueryToolkitUseCase {
    record Call(WorkspacePath path, Freshness freshness) {}

    private final List<Call> calls = new ArrayList<>();
    private final Map<WorkspacePath, CompletableFuture<ToolkitView>> pending = new HashMap<>();
    // 돌려준 future 전부(약한 참조) — 끝난 조회가 콜백과 함께 수거되는지 본다
    private final List<WeakReference<CompletableFuture<ToolkitView>>> issued = new ArrayList<>();
    private final Map<SourceRef, Instant> modified = new HashMap<>();
    private final Map<SourceRef, Path> hosts = new HashMap<>();

    @Override
    public CompletionStage<ToolkitView> query(WorkspacePath path, Freshness freshness) {
        calls.add(new Call(path, freshness));
        CompletableFuture<ToolkitView> future = new CompletableFuture<>();
        pending.put(path, future);
        issued.add(new WeakReference<>(future));
        return future;
    }

    @Override
    public List<ProviderId> providers(ShellEnvironment env) {
        return List.of();
    }

    @Override
    public Optional<Path> hostFile(SourceRef source) {
        return Optional.ofNullable(hosts.get(source));
    }

    @Override
    public Optional<ToolkitItem> winnerOf(ToolkitView view, ToolkitItem shadowed) {
        return view.winnerOf(shadowed);
    }

    @Override
    public Optional<Instant> modified(WorkspacePath path, SourceRef source) {
        return Optional.ofNullable(modified.get(source));
    }

    FakeToolkitQuery withModified(SourceRef source, Instant at) {
        modified.put(source, at);
        return this;
    }

    FakeToolkitQuery withHost(SourceRef source, Path host) {
        hosts.put(source, host);
        return this;
    }

    /** {@code path} 의 마지막 조회를 {@code view} 로 끝낸다. */
    void complete(WorkspacePath path, ToolkitView view) {
        pending.remove(path).complete(view);
    }

    /** {@code path} 의 마지막 조회를 예외로 끝낸다. */
    void fail(WorkspacePath path) {
        pending.remove(path).completeExceptionally(new IllegalStateException("종료 중"));
    }

    List<Call> calls() {
        return List.copyOf(calls);
    }

    /** 아직 끝내지 않은 조회 수. */
    int pendingCount() {
        return pending.size();
    }

    /** 지금까지 돌려준 future(약한 참조). */
    List<WeakReference<CompletableFuture<ToolkitView>>> issued() {
        return List.copyOf(issued);
    }
}
