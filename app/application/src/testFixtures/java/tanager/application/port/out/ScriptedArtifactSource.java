package tanager.application.port.out;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ProviderId;

/** {@link ArtifactSource} 의 수작업 Fake(#330). {@link #onScan} 으로 정한 일을 하고 받은 쿼리를 기록한다. 스레드 안전. */
public final class ScriptedArtifactSource implements ArtifactSource {
    private final ProviderId id;
    private final List<ProviderQuery> queries = new ArrayList<>();
    private BiConsumer<ConversationScope, ScanSink<ArtifactPart>> script = (scope, sink) -> {};

    public ScriptedArtifactSource(ProviderId id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    /** scan 이 할 일. */
    public synchronized ScriptedArtifactSource onScan(BiConsumer<ConversationScope, ScanSink<ArtifactPart>> next) {
        script = Objects.requireNonNull(next, "next");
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
}
