package tanager.adapter.toolkit.claude;

import static tanager.adapter.toolkit.claude.StreamingJson.enterArray;
import static tanager.adapter.toolkit.claude.StreamingJson.enterObject;
import static tanager.adapter.toolkit.claude.StreamingJson.nextElement;
import static tanager.adapter.toolkit.claude.StreamingJson.string;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.shared.Result;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;

/**
 * 플러그인의 길잡이 JSON 세 가지(#389) — 설정의 {@code enabledPlugins} · 동기화 키, {@code installed_plugins.json}, 플러그인
 * {@code .claude-plugin/plugin.json}. 스트리밍으로 필요한 키만 보고 나머지(설정의 {@code env} 등 비밀값)는 값을 만들지 않고 건너뛴다. Claude
 * Code 문서 plugins/loading · plugins-reference · settings-reference(2026-12-05 확인).
 */
final class PluginJson {

    private PluginJson() {}

    /**
     * 설정 파일 하나의 플러그인 관련 키.
     *
     * @param enabled {@code enabledPlugins} — 플러그인 식별자({@code 이름@마켓}) → 켜짐(불 값만, 파일 순서)
     * @param syncSkills {@code syncClaudeAiSkills}
     * @param syncPlugins {@code syncClaudeAiPlugins}
     */
    record Settings(Map<String, Boolean> enabled, Optional<Boolean> syncSkills, Optional<Boolean> syncPlugins) {
        Settings {
            enabled = Collections.unmodifiableMap(new LinkedHashMap<>(enabled));
            Objects.requireNonNull(syncSkills, "syncSkills");
            Objects.requireNonNull(syncPlugins, "syncPlugins");
        }
    }

    /**
     * {@code installed_plugins.json} 의 설치 기록 하나. 버전 2 는 식별자마다 기록 배열, 버전 1 은 객체 하나다.
     *
     * @param id 플러그인 식별자({@code 이름@마켓})
     * @param scope {@code user} · {@code project} · {@code local} · {@code managed}
     * @param installPath 설치 폴더(그 환경의 경로)
     * @param projectPath 프로젝트 · 로컬 범위로 설치한 폴더
     */
    record Install(
            String id,
            Optional<String> scope,
            Optional<String> installPath,
            Optional<String> version,
            Optional<String> projectPath) {
        Install {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(installPath, "installPath");
            Objects.requireNonNull(version, "version");
            Objects.requireNonNull(projectPath, "projectPath");
        }
    }

    /** 플러그인 매니페스트에서 쓰는 키 — 이름(구성 요소의 이름 공간)과 기본 켜짐. */
    record Manifest(Optional<String> name, Optional<Boolean> defaultEnabled) {
        static final Manifest EMPTY = new Manifest(Optional.empty(), Optional.empty());

        Manifest {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(defaultEnabled, "defaultEnabled");
        }
    }

    /** 설정 파일. @throws IOException 읽기 실패(형식 오류가 아니다) */
    static Result<Settings, FormatError> settings(InputStream in) throws IOException {
        return StreamingJson.object(in, p -> {
            Map<String, Boolean> enabled = new LinkedHashMap<>();
            Optional<Boolean> syncSkills = Optional.empty();
            Optional<Boolean> syncPlugins = Optional.empty();
            for (String name = p.nextName(); name != null; name = p.nextName()) {
                p.nextToken();
                switch (name) {
                    case "enabledPlugins" -> enabled.putAll(flags(p));
                    case "syncClaudeAiSkills" -> syncSkills = bool(p);
                    case "syncClaudeAiPlugins" -> syncPlugins = bool(p);
                    default -> p.skipChildren();
                }
            }
            return new Settings(enabled, syncSkills, syncPlugins);
        });
    }

    /** {@code installed_plugins.json}. @throws IOException 읽기 실패(형식 오류가 아니다) */
    static Result<List<Install>, FormatError> installed(InputStream in) throws IOException {
        return StreamingJson.object(in, p -> {
            List<Install> installs = new ArrayList<>();
            for (String name = p.nextName(); name != null; name = p.nextName()) {
                p.nextToken();
                if (!name.equals("plugins") || !enterObject(p)) {
                    p.skipChildren();
                    continue;
                }
                for (String id = p.nextName(); id != null; id = p.nextName()) {
                    JsonToken token = p.nextToken();
                    if (token == JsonToken.START_OBJECT) {
                        installs.add(install(id, p));
                    } else if (enterArray(p)) {
                        while (nextElement(p).isPresent()) {
                            if (enterObject(p)) {
                                installs.add(install(id, p));
                            }
                        }
                    }
                }
            }
            return List.copyOf(installs);
        });
    }

    /** {@code .claude-plugin/plugin.json}. @throws IOException 읽기 실패(형식 오류가 아니다) */
    static Result<Manifest, FormatError> manifest(InputStream in) throws IOException {
        return StreamingJson.object(in, p -> {
            Optional<String> name = Optional.empty();
            Optional<Boolean> defaultEnabled = Optional.empty();
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                switch (key) {
                    case "name" -> name = string(p);
                    case "defaultEnabled" -> defaultEnabled = bool(p);
                    default -> p.skipChildren();
                }
            }
            return new Manifest(name, defaultEnabled);
        });
    }

    private static Install install(String id, JsonParser p) {
        Optional<String> scope = Optional.empty();
        Optional<String> installPath = Optional.empty();
        Optional<String> version = Optional.empty();
        Optional<String> projectPath = Optional.empty();
        for (String field = p.nextName(); field != null; field = p.nextName()) {
            p.nextToken();
            switch (field) {
                case "scope" -> scope = string(p);
                case "installPath" -> installPath = string(p);
                case "version" -> version = string(p);
                case "projectPath" -> projectPath = string(p);
                default -> p.skipChildren();
            }
        }
        return new Install(id, scope, installPath, version, projectPath);
    }

    private static Map<String, Boolean> flags(JsonParser p) {
        Map<String, Boolean> flags = new LinkedHashMap<>();
        if (enterObject(p)) {
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                String id = key;
                bool(p).ifPresent(value -> flags.put(id, value));
            }
        }
        return flags;
    }

    // 불 값만. 다른 값은 건너뛴다
    private static Optional<Boolean> bool(JsonParser p) {
        JsonToken token = p.currentToken();
        if (token == JsonToken.VALUE_TRUE || token == JsonToken.VALUE_FALSE) {
            return Optional.of(token == JsonToken.VALUE_TRUE);
        }
        p.skipChildren();
        return Optional.empty();
    }
}
