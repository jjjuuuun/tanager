package tanager.application.port.out;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.ConversationId;
import tanager.domain.history.RunningTask;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.session.ShellLine;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ContextUsage;

/**
 * {@link ConversationSource} 의 수작업 Fake(#215). 스레드 안전. 환경마다 {@link #answer} 로 정한 결과를 돌려주고, 정하지 않은 환경은
 * {@link ConversationError.NoHistory} 다. 받은 호출을 {@link #scans()} · {@link #queries()} 에 기록한다.
 */
public final class ScriptedConversationSource implements ConversationSource {
    private final VisitSource source;
    private final Map<ShellEnvironment, Result<ConversationScan, ConversationError>> answers = new HashMap<>();
    private final List<Scan> scans = new ArrayList<>();
    private final List<ConversationQuery> queries = new ArrayList<>();
    private Set<String> variables = Set.of();
    private final Map<ShellEnvironment, List<ConversationProcess>> processes = new HashMap<>();
    private final List<ConversationQuery> processQueries = new ArrayList<>();
    private Optional<RuntimeException> processesFailure = Optional.empty();
    private final Set<ConversationId> missing = new HashSet<>();
    private final List<ConversationId> recordChecks = new ArrayList<>();
    private Optional<RuntimeException> recordFailure = Optional.empty();
    private final Map<ShellEnvironment, Map<ConversationId, ContextUsage>> contexts = new HashMap<>();
    private final List<ConversationId> contextReads = new ArrayList<>();
    private Optional<RuntimeException> contextFailure = Optional.empty();
    private final Map<ConversationId, List<RunningTask>> tasks = new HashMap<>();
    private final List<ConversationProcess> taskQueries = new ArrayList<>();
    private Optional<RuntimeException> tasksFailure = Optional.empty();
    private Runnable beforeTasks = () -> {};
    private boolean tasksUnknown;

    /** 받은 호출 하나 — 환경과 그 홈의 호스트 경로. */
    public record Scan(ShellEnvironment env, Path hostHome) {}

    public ScriptedConversationSource(VisitSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    /** {@code env} 를 읽으면 {@code result} 를 돌려준다. */
    public synchronized ScriptedConversationSource answer(
            ShellEnvironment env, Result<ConversationScan, ConversationError> result) {
        answers.put(Objects.requireNonNull(env, "env"), Objects.requireNonNull(result, "result"));
        return this;
    }

    /** {@link #variables()} 가 돌려줄 환경 변수 이름. */
    public synchronized ScriptedConversationSource withVariables(Set<String> names) {
        this.variables = Set.copyOf(names);
        return this;
    }

    @Override
    public synchronized Set<String> variables() {
        return variables;
    }

    @Override
    public VisitSource source() {
        return source;
    }

    @Override
    public boolean supports(ShellEnvironment env) {
        return true;
    }

    @Override
    public synchronized Result<ConversationScan, ConversationError> scan(ConversationQuery query) {
        Objects.requireNonNull(query, "query");
        queries.add(query);
        Path hostHome = query.host()
                .apply(query.home())
                .orElseThrow(() -> new IllegalStateException("홈을 열 수 없는데 읽기를 맡겼다: " + query.home()));
        scans.add(new Scan(query.env(), hostHome));
        return answers.getOrDefault(query.env(), Result.err(new ConversationError.NoHistory()));
    }

    /** {@code env} 의 실행 중 프로세스 기록으로 {@code found} 를 돌려준다(#322). */
    public synchronized ScriptedConversationSource processes(ShellEnvironment env, List<ConversationProcess> found) {
        processes.put(Objects.requireNonNull(env, "env"), List.copyOf(found));
        return this;
    }

    /** {@link #processes(ConversationQuery)} 가 이 예외를 던진다(공급자 버그 흉내). 빈 값이면 다시 정상이다. */
    public synchronized void failProcessesWith(Optional<RuntimeException> failure) {
        this.processesFailure = Objects.requireNonNull(failure, "failure");
    }

    @Override
    public synchronized List<ConversationProcess> processes(ConversationQuery query) {
        processQueries.add(Objects.requireNonNull(query, "query"));
        if (processesFailure.isPresent()) {
            throw processesFailure.get();
        }
        return processes.getOrDefault(query.env(), List.of());
    }

    /** {@link #processes(ConversationQuery)} 가 받은 쿼리들(받은 순서, 불변 사본). */
    public synchronized List<ConversationQuery> processQueries() {
        return List.copyOf(processQueries);
    }

    /** 대화 {@code id} 의 프로세스가 지금 돌리는 일로 {@code running} 을 돌려준다(#378). 빈 목록이면 끝났다. */
    public synchronized ScriptedConversationSource tasks(ConversationId id, List<RunningTask> running) {
        tasks.put(Objects.requireNonNull(id, "id"), List.copyOf(running));
        return this;
    }

    /** {@link #tasks(ConversationQuery, ConversationProcess)} 가 이 예외를 던진다(공급자 버그 흉내). 빈 값이면 다시 정상이다. */
    public synchronized void failTasksWith(Optional<RuntimeException> failure) {
        this.tasksFailure = Objects.requireNonNull(failure, "failure");
    }

    /** {@link #tasks(ConversationQuery, ConversationProcess)} 가 "모름"(일시적으로 읽지 못함)을 돌려준다. false 면 다시 정상이다. */
    public synchronized void tasksUnknown(boolean unknown) {
        this.tasksUnknown = unknown;
    }

    /** {@link #tasks(ConversationQuery, ConversationProcess)} 가 답하기 전에 {@code hook} 을 부른다(부르는 순서를 보는 테스트용). */
    public synchronized void beforeTasks(Runnable hook) {
        this.beforeTasks = Objects.requireNonNull(hook, "hook");
    }

    @Override
    public synchronized Optional<List<RunningTask>> tasks(ConversationQuery query, ConversationProcess process) {
        Objects.requireNonNull(query, "query");
        beforeTasks.run();
        taskQueries.add(Objects.requireNonNull(process, "process"));
        if (tasksFailure.isPresent()) {
            throw tasksFailure.get();
        }
        if (tasksUnknown) {
            return Optional.empty();
        }
        return Optional.of(tasks.getOrDefault(process.id(), List.of()));
    }

    /** {@link #tasks(ConversationQuery, ConversationProcess)} 가 받은 프로세스들(받은 순서, 불변 사본). */
    public synchronized List<ConversationProcess> taskQueries() {
        return List.copyOf(taskQueries);
    }

    /** 이 대화의 기록이 없어졌다 — {@link #hasRecord} 가 false 다(#386). */
    public synchronized ScriptedConversationSource missing(ConversationId id) {
        missing.add(Objects.requireNonNull(id, "id"));
        return this;
    }

    /** {@link #hasRecord} 가 이 예외를 던진다(공급자 버그 흉내, #386). */
    public synchronized ScriptedConversationSource recordFailure(RuntimeException failure) {
        this.recordFailure = Optional.of(Objects.requireNonNull(failure, "failure"));
        return this;
    }

    @Override
    public synchronized boolean hasRecord(ConversationQuery query, ConversationId id) {
        recordChecks.add(Objects.requireNonNull(id, "id"));
        Objects.requireNonNull(query, "query");
        if (recordFailure.isPresent()) {
            throw recordFailure.get();
        }
        return !missing.contains(id);
    }

    /** {@link #hasRecord} 가 받은 대화들(받은 순서, 불변 사본). */
    public synchronized List<ConversationId> recordChecks() {
        return List.copyOf(recordChecks);
    }

    /** {@code env} 의 대화 {@code id} 의 컨텍스트 사용률을 {@code usage} 로 둔다(#376). */
    public synchronized ScriptedConversationSource context(
            ShellEnvironment env, ConversationId id, ContextUsage usage) {
        contexts.computeIfAbsent(Objects.requireNonNull(env, "env"), e -> new HashMap<>())
                .put(Objects.requireNonNull(id, "id"), Objects.requireNonNull(usage, "usage"));
        return this;
    }

    /** {@link #context(ConversationQuery, ConversationId)} 가 이 예외를 던진다(공급자 버그 흉내). 빈 값이면 다시 정상이다. */
    public synchronized ScriptedConversationSource failContextWith(Optional<RuntimeException> failure) {
        this.contextFailure = Objects.requireNonNull(failure, "failure");
        return this;
    }

    @Override
    public synchronized Optional<ContextUsage> context(ConversationQuery query, ConversationId id) {
        Objects.requireNonNull(query, "query");
        contextReads.add(Objects.requireNonNull(id, "id"));
        if (contextFailure.isPresent()) {
            throw contextFailure.get();
        }
        return Optional.ofNullable(contexts.getOrDefault(query.env(), Map.of()).get(id));
    }

    /** {@link #context(ConversationQuery, ConversationId)} 가 받은 대화들(받은 순서, 불변 사본). */
    public synchronized List<ConversationId> contextReads() {
        return List.copyOf(contextReads);
    }

    @Override
    public ShellLine resume(ConversationId id) {
        return new ShellLine("resume " + id.value());
    }

    @Override
    public ShellLine continueLatest() {
        return new ShellLine("continue");
    }

    /** 받은 호출들(받은 순서, 불변 사본). */
    public synchronized List<Scan> scans() {
        return List.copyOf(scans);
    }

    /** 받은 쿼리들(받은 순서, 불변 사본). */
    public synchronized List<ConversationQuery> queries() {
        return List.copyOf(queries);
    }
}
