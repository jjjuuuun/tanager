package tanager.application.port.out;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolUsage;

/**
 * {@link UsageSource} 의 수작업 Fake(#326). 스레드 안전. 환경마다 {@link #answer} 로 정한 결과를 돌려주고, 정하지 않은 환경은 {@link
 * UsageError#NOT_CONNECTED} 다. 받은 쿼리를 {@link #queries()} 에 기록한다.
 */
public final class ScriptedUsageSource implements UsageSource {
    private final ProviderId id;
    private final Map<ShellEnvironment, Result<ToolUsage, UsageError>> answers = new HashMap<>();
    private final List<ProviderQuery> queries = new ArrayList<>();

    public ScriptedUsageSource(ProviderId id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    /** {@code env} 를 읽으면 {@code result} 를 돌려준다. */
    public synchronized ScriptedUsageSource answer(ShellEnvironment env, Result<ToolUsage, UsageError> result) {
        answers.put(Objects.requireNonNull(env, "env"), Objects.requireNonNull(result, "result"));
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
        return Set.of("USAGE_DIR");
    }

    @Override
    public synchronized Result<ToolUsage, UsageError> read(ProviderQuery query) {
        queries.add(query);
        return answers.getOrDefault(query.env(), Result.err(UsageError.NOT_CONNECTED));
    }

    @Override
    public List<UsageSetup> setup(ProviderQuery query) {
        return List.of(new UsageSetup(
                query.env(), UsageSetup.Shell.BASH, "settings", "{}", "script", "echo", "echo " + query.home()));
    }

    /** 받은 쿼리들(받은 순서, 불변 사본). */
    public synchronized List<ProviderQuery> queries() {
        return List.copyOf(queries);
    }
}
