package tanager.application.port.out;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.ProviderId;

/**
 * {@link ArtifactSource} 의 수작업 Fake(#330). {@link #onScan} · {@link #onChange}(#374) 로 정한 일을 하고 받은 쿼리 · 물은 파일을 기록한다. 스레드
 * 안전.
 */
public final class ScriptedArtifactSource implements ArtifactSource {
    private final ProviderId id;
    private final List<ProviderQuery> queries = new ArrayList<>();
    private final List<ChangedFile> asked = new ArrayList<>();
    private BiConsumer<ConversationScope, ScanSink<ArtifactPart>> script = (scope, sink) -> {};
    private Function<ChangedFile, FileChange> changes = file -> new FileChange.NoSnapshot();

    public ScriptedArtifactSource(ProviderId id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    /** scan 이 할 일. */
    public synchronized ScriptedArtifactSource onScan(BiConsumer<ConversationScope, ScanSink<ArtifactPart>> next) {
        script = Objects.requireNonNull(next, "next");
        return this;
    }

    /** change(summary) 가 돌려줄 것. */
    public synchronized ScriptedArtifactSource onChange(Function<ChangedFile, FileChange> next) {
        changes = Objects.requireNonNull(next, "next");
        return this;
    }

    @Override
    public ProviderId id() {
        return id;
    }

    @Override
    public boolean supports(ShellEnvironment env) {
        return true;
    }

    @Override
    public Set<String> variables() {
        return Set.of("TOOL_DIR");
    }

    @Override
    public void scan(ProviderQuery query, ConversationScope scope, ScanSink<ArtifactPart> sink) {
        BiConsumer<ConversationScope, ScanSink<ArtifactPart>> now;
        synchronized (this) {
            queries.add(query);
            now = script;
        }
        now.accept(scope, sink);
    }

    /** 받은 쿼리들(받은 순서, 불변 사본). */
    public synchronized List<ProviderQuery> queries() {
        return List.copyOf(queries);
    }

    @Override
    public FileChange change(ProviderQuery query, ChangedFile file) {
        Function<ChangedFile, FileChange> now;
        synchronized (this) {
            queries.add(query);
            asked.add(file);
            now = changes;
        }
        return now.apply(file);
    }

    /** 바뀐 내용을 물은 파일들(물은 순서, 불변 사본). 요약도 여기로 온다. */
    public synchronized List<ChangedFile> asked() {
        return List.copyOf(asked);
    }
}
