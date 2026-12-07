package tanager.application.port.out;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolVersion;

/**
 * {@link ToolVersionSource} 의 수작업 Fake(#392). 스레드 안전. 환경마다 {@link #answer} 로 정한 버전을 돌려주고, 정하지 않은 환경은 모름(empty)이다.
 * 받은 쿼리를 {@link #queries()} 에 기록한다.
 */
public final class ScriptedToolVersionSource implements ToolVersionSource {
    private final ProviderId id;
    private final ToolVersion minimum;
    private final Map<ShellEnvironment, Optional<ToolVersion>> answers = new HashMap<>();
    private final List<ProviderQuery> queries = new ArrayList<>();
    private Set<ShellEnvironment> unsupported = Set.of();
    private Optional<RuntimeException> failure = Optional.empty();

    public ScriptedToolVersionSource(ProviderId id, ToolVersion minimum) {
        this.id = Objects.requireNonNull(id, "id");
        this.minimum = Objects.requireNonNull(minimum, "minimum");
    }

    /** {@code env} 를 물으면 {@code version} 을 돌려준다. */
    public synchronized ScriptedToolVersionSource answer(ShellEnvironment env, Optional<ToolVersion> version) {
        answers.put(Objects.requireNonNull(env, "env"), Objects.requireNonNull(version, "version"));
        return this;
    }

    /** 이 환경들은 다루지 않는다({@link #supports}). */
    public synchronized ScriptedToolVersionSource unsupported(Set<ShellEnvironment> envs) {
        this.unsupported = Set.copyOf(envs);
        return this;
    }

    /** 물으면 이 예외를 던진다(SPI 위반 흉내). */
    public synchronized ScriptedToolVersionSource failWith(RuntimeException e) {
        this.failure = Optional.of(e);
        return this;
    }

    @Override
    public ProviderId id() {
        return id;
    }

    @Override
    public synchronized boolean supports(ShellEnvironment env) {
        return !unsupported.contains(env);
    }

    @Override
    public ToolVersion minimum() {
        return minimum;
    }

    @Override
    public synchronized Optional<ToolVersion> installed(ProviderQuery query, ProgramRunner programs) {
        Objects.requireNonNull(programs, "programs");
        queries.add(Objects.requireNonNull(query, "query"));
        if (failure.isPresent()) {
            throw failure.get();
        }
        return answers.getOrDefault(query.env(), Optional.empty());
    }

    /** 받은 쿼리(받은 순서). */
    public synchronized List<ProviderQuery> queries() {
        return List.copyOf(queries);
    }
}
