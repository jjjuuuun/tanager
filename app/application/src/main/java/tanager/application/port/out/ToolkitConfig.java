package tanager.application.port.out;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.toolkit.ProviderId;

/**
 * 도구함 설정(config {@code toolkit}, SDD §9.3). providers 가 비면 "등록된 공급자 모두"다 — 빈 배열을 적어도 도구함이 꺼지지는 않는다.
 * 불변식: providers 원소 중복 없음(순서 유지). 원소는 공급자 id 원문이다 — 형식 검사는 저장소가 읽을 때 하고, 아직 설치되지 않은 공급자
 * id 도 담을 수 있다.
 *
 * @param providers 도구함에 쓸 공급자 id(파일 순서)
 * @param importClaudeProjects Claude Code 작업 이력 · 대화 목록을 가져오는가(FR-TK-09)
 * @param paths 공급자별 위치 지정({@code toolkit.paths}, #251). 없는 공급자는 기본 위치를 쓴다
 * @param resumeOnRestore 앱을 다시 켜면 창에서 돌던 대화를 이어 여는가({@code toolkit.resumeOnRestore}, #386)
 * @param autoConnectUsage 도구의 사용률을 자동으로 연결하는가({@code toolkit.autoConnectUsage}, FR-TK-11 개정, #390 — 도구의 상태줄 설정 ·
 *     스크립트를 고친다, ADR-0025)
 */
public record ToolkitConfig(
        List<String> providers,
        boolean importClaudeProjects,
        Map<ProviderId, ProviderPaths> paths,
        boolean resumeOnRestore,
        boolean autoConnectUsage) {
    private static final ToolkitConfig DEFAULTS = new ToolkitConfig(List.of(), true);

    /** 위치 지정이 없고 이어 열기 · 사용률 자동 연결이 켜진 설정. */
    public ToolkitConfig(List<String> providers, boolean importClaudeProjects) {
        this(providers, importClaudeProjects, Map.of());
    }

    /** 이어 열기 · 사용률 자동 연결이 켜진 설정. */
    public ToolkitConfig(List<String> providers, boolean importClaudeProjects, Map<ProviderId, ProviderPaths> paths) {
        this(providers, importClaudeProjects, paths, true);
    }

    /** 사용률 자동 연결이 켜진 설정. */
    public ToolkitConfig(
            List<String> providers,
            boolean importClaudeProjects,
            Map<ProviderId, ProviderPaths> paths,
            boolean resumeOnRestore) {
        this(providers, importClaudeProjects, paths, resumeOnRestore, true);
    }

    public ToolkitConfig {
        providers = List.copyOf(providers);
        paths = Map.copyOf(paths);
        if (new HashSet<>(providers).size() != providers.size()) {
            throw new IllegalArgumentException("providers 에 같은 공급자가 두 번 있다: " + providers);
        }
    }

    /**
     * 그 출처의 이전 대화를 가져오는가(FR-TK-09, #215). providers 가 비지 않았으면 출처 id 가 들어 있어야 하고, Claude Code 출처는
     * {@code importClaudeProjects} 도 켜져 있어야 한다.
     */
    public boolean importsConversations(VisitSource source) {
        Objects.requireNonNull(source, "source");
        boolean chosen = providers.isEmpty() || providers.contains(source.id());
        return chosen && (importClaudeProjects || !source.equals(VisitSource.CLAUDE_CODE));
    }

    /**
     * 다시 켤 때 그 출처의 대화를 이어 여는가(#386). 그 출처의 대화를 가져와야 하고({@link #importsConversations}) — 실행 중 대화를 같은 기록으로
     * 찾는다 — {@code resumeOnRestore} 가 켜져 있어야 한다.
     */
    public boolean resumesConversations(VisitSource source) {
        return resumeOnRestore && importsConversations(source);
    }

    /** 그 공급자가 그 환경에서 쓸 위치 지정(환경별이 이긴다). 없으면 빈 맵 — 공급자의 기본 위치다. */
    public Map<String, PathSetting> pathsFor(ProviderId provider, ShellEnvironment env) {
        return paths.getOrDefault(Objects.requireNonNull(provider, "provider"), ProviderPaths.none())
                .forEnvironment(env);
    }

    /** 그 대화 출처의 위치 지정 — 출처 id 는 같은 도구의 공급자 id 다(예 {@code claude-code}). */
    public Map<String, PathSetting> pathsFor(VisitSource source, ShellEnvironment env) {
        Objects.requireNonNull(source, "source");
        for (Map.Entry<ProviderId, ProviderPaths> entry : paths.entrySet()) {
            if (entry.getKey().value().equals(source.id())) {
                return entry.getValue().forEnvironment(env);
            }
        }
        return Map.of();
    }

    /** SDD §9.3 의 기본값: 등록된 공급자 모두, 대화 가져오기 켬, 위치 지정 없음, 이어 열기 켬, 사용률 자동 연결 켬. */
    public static ToolkitConfig defaults() {
        return DEFAULTS;
    }
}
