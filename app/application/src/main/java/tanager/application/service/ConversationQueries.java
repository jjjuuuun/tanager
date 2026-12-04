package tanager.application.service;

import java.util.Optional;
import tanager.application.port.out.ConversationQuery;
import tanager.application.port.out.ConversationSource;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ShellHome;
import tanager.application.port.out.ToolkitConfig;
import tanager.domain.history.ShellEnvironment;

/** 대화 공급자에게 줄 {@link ConversationQuery} 만들기(#322 · #386). */
final class ConversationQueries {
    private ConversationQueries() {}

    /**
     * 그 환경의 홈을 물어(블로킹 — 한 번 물은 홈은 {@link HostFiles} 가 기억한다) 쿼리를 만든다. 홈을 모르면 empty. 위치 지정은 그 출처 · 환경의
     * 설정이다.
     */
    static Optional<ConversationQuery> of(
            HostFiles hostFiles, ConversationSource source, ShellEnvironment env, ToolkitConfig toolkit) {
        Optional<ShellHome> home = hostFiles.home(env, source.variables()).value();
        return home.map(h -> new ConversationQuery(
                env, h.home(), h.variables(), toolkit.pathsFor(source.source(), env), hostFiles::hostPath));
    }
}
