package tanager.application.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ShellHome;
import tanager.application.port.out.ToolkitConfig;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ProviderId;

/** 공급자에게 줄 {@link ProviderQuery} 만들기(#326). */
final class ProviderQueries {
    private ProviderQueries() {}

    /** 설정 {@code toolkit.providers}(비면 모두)가 그 공급자를 골랐는가. */
    static boolean chosen(ToolkitConfig toolkit, ProviderId id) {
        return toolkit.providers().isEmpty() || toolkit.providers().contains(id.value());
    }

    /** 홈을 물어 쿼리를 만든다(블로킹). 홈을 모르거나 이 앱이 열 수 없으면 empty. 공급자는 자기가 원한 환경 변수만 받는다. */
    static Optional<ProviderQuery> of(
            HostFiles hostFiles, ToolkitConfig toolkit, ProviderId id, ShellEnvironment env, Set<String> variables) {
        Optional<ShellHome> home = hostFiles
                .home(env, variables)
                .value()
                .filter(h -> hostFiles.hostPath(h.home()).isPresent());
        return home.map(h -> {
            Map<String, String> wanted = new HashMap<>(h.variables());
            wanted.keySet().retainAll(variables);
            return new ProviderQuery(
                    env,
                    h.home(),
                    wanted,
                    toolkit.pathsFor(id, env),
                    hostFiles::hostPath,
                    hostFiles.modeKeepingReplace());
        });
    }
}
