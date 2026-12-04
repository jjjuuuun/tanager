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
 *
 * <p>연결(#390): {@link #link} 는 {@link #linkState} 로 정한 상태(없으면 {@link UsageLinkState#NOT_CONNECTED})다. {@link #connect} 는
 * {@link #connectAnswer} 로 정한 결과를 돌려주고(없으면 연결 안 됨일 때만 바꿔 연결하고, 그 밖에는 지금 상태) 부른 환경을 {@link #connected()} 에 남긴다.
 */
public final class ScriptedUsageSource implements UsageSource {
    private final ProviderId id;
    private final Map<ShellEnvironment, Result<ToolUsage, UsageError>> answers = new HashMap<>();
    private final List<ProviderQuery> queries = new ArrayList<>();
    private final Map<ShellEnvironment, UsageLinkState> links = new HashMap<>();
    private final Map<ShellEnvironment, UsageLinkState> connectAnswers = new HashMap<>();
    private final List<ShellEnvironment> connected = new ArrayList<>();

    public ScriptedUsageSource(ProviderId id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    /** {@code env} 를 읽으면 {@code result} 를 돌려준다. */
    public synchronized ScriptedUsageSource answer(ShellEnvironment env, Result<ToolUsage, UsageError> result) {
        answers.put(Objects.requireNonNull(env, "env"), Objects.requireNonNull(result, "result"));
        return this;
    }

    /** {@code env} 의 연결 상태를 {@code state} 로 둔다({@link #link} · {@link #setup}). */
    public synchronized ScriptedUsageSource linkState(ShellEnvironment env, UsageLinkState state) {
        links.put(Objects.requireNonNull(env, "env"), Objects.requireNonNull(state, "state"));
        return this;
    }

    /** {@code env} 를 연결하면 바꾸지 않고 {@code state} 를 돌려준다. */
    public synchronized ScriptedUsageSource connectAnswer(ShellEnvironment env, UsageLinkState state) {
        connectAnswers.put(Objects.requireNonNull(env, "env"), Objects.requireNonNull(state, "state"));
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
    public synchronized List<UsageSetup> setup(ProviderQuery query) {
        return List.of(new UsageSetup(
                query.env(),
                UsageSetup.Shell.BASH,
                "settings",
                "{}",
                "script",
                "echo",
                "echo " + query.home(),
                link(query).state()));
    }

    @Override
    public synchronized UsageLink link(ProviderQuery query) {
        return UsageLink.of(query.env(), links.getOrDefault(query.env(), UsageLinkState.NOT_CONNECTED));
    }

    @Override
    public synchronized UsageLink connect(ProviderQuery query) {
        ShellEnvironment env = query.env();
        connected.add(env);
        UsageLinkState answer = connectAnswers.get(env);
        if (answer != null) {
            return UsageLink.of(env, answer);
        }
        UsageLinkState now = links.getOrDefault(env, UsageLinkState.NOT_CONNECTED);
        if (now != UsageLinkState.NOT_CONNECTED) {
            return UsageLink.of(env, now);
        }
        links.put(env, UsageLinkState.CONNECTED);
        return new UsageLink(env, UsageLinkState.CONNECTED, true);
    }

    /** 받은 쿼리들(받은 순서, 불변 사본). */
    public synchronized List<ProviderQuery> queries() {
        return List.copyOf(queries);
    }

    /** {@link #connect} 를 부른 환경들(부른 순서, 불변 사본). */
    public synchronized List<ShellEnvironment> connected() {
        return List.copyOf(connected);
    }
}
