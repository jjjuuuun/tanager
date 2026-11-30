package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.ConfigWarning.IgnoredReason;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.PathSetting.Shape;
import tanager.application.port.out.ProviderPaths;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.session.ProfileId;
import tanager.domain.toolkit.ProviderId;

/** config.json 의 {@code toolkit.paths}(#251, SDD §9.3). 키는 공급자가 정한다 — 저장소는 받은 키 목록으로만 검사한다. */
class JsonConfigToolkitPathsTest {
    private static final ProviderId CLAUDE = new ProviderId("claude-code");
    private static final ProviderId CODEX = new ProviderId("codex");
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu-24.04");
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final Map<ProviderId, Map<String, Shape>> KEYS = Map.of(
            CLAUDE,
            Map.of(
                    "userDir", Shape.PATH,
                    "managedDir", Shape.PATH,
                    "projectDirName", Shape.NAME,
                    "extraProjectDirs", Shape.PATHS));

    @TempDir
    Path dir;

    private Path file() {
        return dir.resolve("config.json");
    }

    private LoadedConfig load(String text) throws IOException {
        Files.writeString(file(), text, StandardCharsets.UTF_8);
        return new JsonConfigRepository(file(), KEYS).load().value().orElseThrow();
    }

    private static ConfigWarning ignored(String key, IgnoredReason reason) {
        return new ConfigWarning.IgnoredValue(key, reason);
    }

    private static PathSetting one(String raw) {
        return new PathSetting.Single(raw);
    }

    @Test
    @DisplayName("전체 지정 · 환경별 지정 · 경로 목록 · 폴더 이름을 읽고 경고가 없다")
    void readsAllForms() throws IOException {
        // when
        LoadedConfig loaded = load("""
                { "toolkit": { "paths": { "claude-code": {
                    "userDir": "D:\\\\cfg\\\\claude",
                    "wsl:Ubuntu-24.04": { "userDir": "/data/claude" },
                    "windows": { "managedDir": "${home}\\\\policy" },
                    "projectDirName": ".claude-team",
                    "extraProjectDirs": ["/shared/team-claude", "${home}/more"]
                } } } }
                """);

        // then
        assertThat(loaded.warnings()).isEmpty();
        ProviderPaths paths = loaded.config().toolkit().paths().get(CLAUDE);
        assertThat(paths.all())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "userDir",
                        one("D:\\cfg\\claude"),
                        "projectDirName",
                        one(".claude-team"),
                        "extraProjectDirs",
                        new PathSetting.Multiple(List.of("/shared/team-claude", "${home}/more"))));
        assertThat(paths.byEnvironment())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        UBUNTU, Map.of("userDir", one("/data/claude")),
                        WINDOWS, Map.of("managedDir", one("${home}\\policy"))));
        assertThat(loaded.config().toolkit().pathsFor(CLAUDE, UBUNTU)).containsEntry("userDir", one("/data/claude"));
    }

    @Test
    @DisplayName("toolkit.paths 가 없으면 위치 지정이 없고 경고가 없다")
    void absentPaths() throws IOException {
        // when
        LoadedConfig loaded = load("{ \"toolkit\": { \"providers\": [] } }");

        // then
        assertThat(loaded.config().toolkit().paths()).isEmpty();
        assertThat(loaded.warnings()).isEmpty();
    }

    @Test
    @DisplayName("공급자가 모르는 키는 그 키만 빼고 경고 하나를 낸다")
    void unknownKey() throws IOException {
        // when
        LoadedConfig loaded = load(
                "{ \"toolkit\": { \"paths\": { \"claude-code\": { \"userdir\": \"/a\", \"userDir\": \"/b\" } } } }");

        // then
        assertThat(loaded.warnings())
                .containsExactly(ignored("toolkit.paths.claude-code.userdir", IgnoredReason.UNKNOWN_KEY));
        assertThat(loaded.config().toolkit().paths().get(CLAUDE).all()).containsOnlyKeys("userDir");
    }

    @Test
    @DisplayName("절대 경로가 아닌 값은 그 키만 빼고 경고한다 — 환경별 값은 그 환경의 규칙으로, 변수가 든 값은 통과한다")
    void notAbsolute() throws IOException {
        // when
        LoadedConfig loaded = load("""
                { "toolkit": { "paths": { "claude-code": {
                    "userDir": "relative/claude",
                    "managedDir": "${home}/policy",
                    "wsl:Ubuntu-24.04": { "userDir": "D:\\\\cfg" },
                    "extraProjectDirs": ["/ok", "nope", 3]
                } } } }
                """);

        // then
        assertThat(loaded.warnings())
                .containsExactlyInAnyOrder(
                        ignored("toolkit.paths.claude-code.userDir", IgnoredReason.NOT_ABSOLUTE_PATH),
                        ignored("toolkit.paths.claude-code.wsl:Ubuntu-24.04.userDir", IgnoredReason.NOT_ABSOLUTE_PATH),
                        ignored("toolkit.paths.claude-code.extraProjectDirs[1]", IgnoredReason.NOT_ABSOLUTE_PATH),
                        ignored("toolkit.paths.claude-code.extraProjectDirs[2]", IgnoredReason.NOT_NON_EMPTY_STRING));
        ProviderPaths paths = loaded.config().toolkit().paths().get(CLAUDE);
        assertThat(paths.all())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "managedDir",
                        one("${home}/policy"),
                        "extraProjectDirs",
                        new PathSetting.Multiple(List.of("/ok"))));
        assertThat(paths.byEnvironment()).isEmpty();
    }

    @Test
    @DisplayName("환경 id 가 아닌 객체 키 · 폴더 이름이 아닌 projectDirName · 모양이 틀린 값은 경고 하나씩이다")
    void otherShapes() throws IOException {
        // when
        LoadedConfig loaded = load("""
                { "toolkit": { "paths": { "claude-code": {
                    "mac:x": { "userDir": "/a" },
                    "wsl:": { "userDir": "/a" },
                    "projectDirName": "a/b",
                    "extraProjectDirs": "/single",
                    "userDir": ["/a"]
                } } } }
                """);

        // then
        assertThat(loaded.warnings())
                .containsExactlyInAnyOrder(
                        ignored("toolkit.paths.claude-code.mac:x", IgnoredReason.UNKNOWN_ENVIRONMENT),
                        ignored("toolkit.paths.claude-code.wsl:", IgnoredReason.UNKNOWN_ENVIRONMENT),
                        ignored("toolkit.paths.claude-code.projectDirName", IgnoredReason.INVALID_NAME),
                        ignored("toolkit.paths.claude-code.extraProjectDirs", IgnoredReason.NOT_ARRAY),
                        ignored("toolkit.paths.claude-code.userDir", IgnoredReason.NOT_NON_EMPTY_STRING));
        assertThat(loaded.config().toolkit().paths()).isEmpty();
    }

    @Test
    @DisplayName("공급자 id 형식이 틀리거나 객체가 아니면 경고하고 그 공급자만 뺀다")
    void providerEntries() throws IOException {
        // when
        LoadedConfig loaded = load("""
                { "toolkit": { "paths": {
                    "Claude Code": { "userDir": "/a" },
                    "codex": "nope",
                    "claude-code": { "userDir": "/b" }
                } } }
                """);

        // then
        assertThat(loaded.warnings())
                .containsExactlyInAnyOrder(
                        ignored("toolkit.paths.Claude Code", IgnoredReason.INVALID_PROVIDER_ID),
                        ignored("toolkit.paths.codex", IgnoredReason.NOT_OBJECT));
        assertThat(loaded.config().toolkit().paths()).containsOnlyKeys(CLAUDE);
    }

    @Test
    @DisplayName("toolkit.paths 가 객체가 아니면 경고하고 위치 지정이 없다")
    void pathsNotObject() throws IOException {
        // when
        LoadedConfig loaded = load("{ \"toolkit\": { \"paths\": [] } }");

        // then
        assertThat(loaded.warnings()).containsExactly(ignored("toolkit.paths", IgnoredReason.NOT_OBJECT));
        assertThat(loaded.config().toolkit().paths()).isEmpty();
    }

    @Test
    @DisplayName("키 목록이 없는 공급자(아직 설치 안 됨)는 키를 검사하지 않고 문자열 · 문자열 배열을 그대로 담는다")
    void providerWithoutKeys() throws IOException {
        // when
        LoadedConfig loaded = load(
                "{ \"toolkit\": { \"paths\": { \"codex\": { \"home\": \"/x\", \"extra\": [\"/y\"], \"bad\": 3 } } } }");

        // then
        assertThat(loaded.warnings())
                .containsExactly(ignored("toolkit.paths.codex.bad", IgnoredReason.NOT_NON_EMPTY_STRING));
        assertThat(loaded.config().toolkit().paths().get(CODEX).all())
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of("home", one("/x"), "extra", new PathSetting.Multiple(List.of("/y"))));
    }

    @Test
    @DisplayName("키 목록 없이 만든 저장소도 위치 지정을 읽는다 — 키를 검사하지 않을 뿐이다")
    void repositoryWithoutKeys() throws IOException {
        // given
        Files.writeString(file(), "{ \"toolkit\": { \"paths\": { \"claude-code\": { \"anything\": \"/a\" } } } }");

        // when
        LoadedConfig loaded = new JsonConfigRepository(file()).load().value().orElseThrow();

        // then
        assertThat(loaded.warnings()).isEmpty();
        assertThat(loaded.config().toolkit().paths().get(CLAUDE).all()).containsEntry("anything", one("/a"));
    }

    @Test
    @DisplayName("기본 프로파일을 저장해도 toolkit.paths 는 파일에 그대로 남는다")
    void savePreservesPaths() throws IOException {
        // given
        LoadedConfig loaded = load("{ \"toolkit\": { \"paths\": { \"claude-code\": { \"userDir\": \"/b\" } } } }");
        JsonConfigRepository repository = new JsonConfigRepository(file(), KEYS);
        AppConfig changed = loaded.config().withDefaultProfile(new ProfileId("cmd"));

        // when
        repository.save(changed);

        // then
        LoadedConfig reread = repository.load().value().orElseThrow();
        assertThat(reread.config().toolkit().paths().get(CLAUDE).all()).containsEntry("userDir", one("/b"));
        assertThat(reread.config().defaultProfile()).contains(new ProfileId("cmd"));
    }
}
