package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tanager.application.port.out.PathSetting;
import tanager.domain.history.OsFamily;

/** 위치 표({@code claude-locations.properties})와 순수 해석기(#251). 파일시스템을 보지 않는다. */
class ClaudePathsTest {
    private static final Map<String, String> WIN_HOME = Map.of("home", "C:\\Users\\me");
    private static final Map<String, String> LINUX_HOME = Map.of("home", "/home/me");
    private static final Map<String, String> MAC_HOME = Map.of("home", "/Users/u");

    private static PathSetting one(String raw) {
        return new PathSetting.Single(raw);
    }

    private static Optional<String> value(ClaudePaths paths, String key) {
        return paths.value(key);
    }

    /** 설정 · CLAUDE_CONFIG_DIR 이 없을 때의 기본 위치 — 지금(#251 이전)과 글자 하나까지 같아야 한다(사용자 확인 2026-11-30). */
    static Stream<Arguments> defaults() {
        return Stream.of(
                Arguments.of(OsFamily.WINDOWS, WIN_HOME, ClaudePaths.MANAGED_DIR, "C:\\Program Files\\ClaudeCode"),
                Arguments.of(OsFamily.WINDOWS, WIN_HOME, ClaudePaths.USER_DIR, "C:\\Users\\me\\.claude"),
                Arguments.of(OsFamily.WINDOWS, WIN_HOME, ClaudePaths.USER_CONFIG_FILE, "C:\\Users\\me\\.claude.json"),
                Arguments.of(OsFamily.WINDOWS, WIN_HOME, ClaudePaths.PROJECTS_DIR, "C:\\Users\\me\\.claude\\projects"),
                Arguments.of(OsFamily.WINDOWS, WIN_HOME, ClaudePaths.PROJECT_DIR_NAME, ".claude"),
                Arguments.of(OsFamily.LINUX, LINUX_HOME, ClaudePaths.MANAGED_DIR, "/etc/claude-code"),
                Arguments.of(OsFamily.LINUX, LINUX_HOME, ClaudePaths.USER_DIR, "/home/me/.claude"),
                Arguments.of(OsFamily.LINUX, LINUX_HOME, ClaudePaths.USER_CONFIG_FILE, "/home/me/.claude.json"),
                Arguments.of(OsFamily.LINUX, LINUX_HOME, ClaudePaths.PROJECTS_DIR, "/home/me/.claude/projects"),
                Arguments.of(OsFamily.LINUX, LINUX_HOME, ClaudePaths.PROJECT_DIR_NAME, ".claude"),
                Arguments.of(
                        OsFamily.MACOS, MAC_HOME, ClaudePaths.MANAGED_DIR, "/Library/Application Support/ClaudeCode"),
                Arguments.of(OsFamily.MACOS, MAC_HOME, ClaudePaths.USER_DIR, "/Users/u/.claude"),
                Arguments.of(OsFamily.MACOS, MAC_HOME, ClaudePaths.USER_CONFIG_FILE, "/Users/u/.claude.json"),
                Arguments.of(OsFamily.MACOS, MAC_HOME, ClaudePaths.PROJECTS_DIR, "/Users/u/.claude/projects"),
                Arguments.of(OsFamily.MACOS, MAC_HOME, ClaudePaths.PROJECT_DIR_NAME, ".claude"));
    }

    @ParameterizedTest(name = "{0} {2} = {3}")
    @MethodSource("defaults")
    @DisplayName("설정이 없으면 위치 표만으로 OS 계열마다 기본 위치가 나온다 — Windows · Linux 는 지금과 같고 macOS 는 표 한 줄씩이다")
    void defaultLocationsFromResourceOnly(OsFamily family, Map<String, String> vars, String key, String expected) {
        // when
        ClaudePaths paths = ClaudePaths.resolve(family, vars, Map.of());

        // then
        assertThat(value(paths, key)).contains(expected);
        assertThat(paths.extraProjectDirs()).isEmpty();
        assertThat(paths.ignored()).isEmpty();
        assertThat(paths.overridesOf(key)).isEmpty();
    }

    @Test
    @DisplayName("홈을 모르면 사용자 위치는 없고 관리형 폴더는 그대로다")
    void unknownHome() {
        // when
        ClaudePaths paths = ClaudePaths.resolve(OsFamily.LINUX, Map.of(), Map.of());

        // then
        assertThat(paths.value(ClaudePaths.USER_DIR)).isEmpty();
        assertThat(paths.value(ClaudePaths.USER_CONFIG_FILE)).isEmpty();
        assertThat(paths.value(ClaudePaths.PROJECTS_DIR)).isEmpty();
        assertThat(paths.value(ClaudePaths.MANAGED_DIR)).contains("/etc/claude-code");
    }

    @Test
    @DisplayName("그 환경에 CLAUDE_CONFIG_DIR=/x 가 있으면 사용자 폴더 · .claude.json · projects 가 모두 /x 아래다")
    void claudeConfigDirMovesUserFiles() {
        // given
        Map<String, String> vars = Map.of("home", "/home/me", "env:CLAUDE_CONFIG_DIR", "/x");

        // when
        ClaudePaths paths = ClaudePaths.resolve(OsFamily.LINUX, vars, Map.of());

        // then
        assertThat(paths.value(ClaudePaths.USER_DIR)).contains("/x");
        assertThat(paths.value(ClaudePaths.USER_CONFIG_FILE)).contains("/x/.claude.json");
        assertThat(paths.value(ClaudePaths.PROJECTS_DIR)).contains("/x/projects");
        assertThat(paths.value(ClaudePaths.MANAGED_DIR)).contains("/etc/claude-code");
        assertThat(paths.overridesOf(ClaudePaths.USER_DIR)).isEmpty();
    }

    @Test
    @DisplayName("설정 userDir 이 CLAUDE_CONFIG_DIR 을 이기고 .claude.json · projects 도 따라간다")
    void configUserDirBeatsEnvironment() {
        // given
        Map<String, String> vars = Map.of("home", "C:\\Users\\me", "env:CLAUDE_CONFIG_DIR", "C:\\env");

        // when
        ClaudePaths paths =
                ClaudePaths.resolve(OsFamily.WINDOWS, vars, Map.of(ClaudePaths.USER_DIR, one("D:\\cfg\\claude")));

        // then
        assertThat(paths.value(ClaudePaths.USER_DIR)).contains("D:\\cfg\\claude");
        assertThat(paths.value(ClaudePaths.USER_CONFIG_FILE)).contains("D:\\cfg\\claude\\.claude.json");
        assertThat(paths.value(ClaudePaths.PROJECTS_DIR)).contains("D:\\cfg\\claude\\projects");
        assertThat(paths.overridesOf(ClaudePaths.USER_DIR)).containsExactly(ClaudePaths.USER_DIR);
        assertThat(paths.overridesOf(ClaudePaths.PROJECTS_DIR)).containsExactly(ClaudePaths.USER_DIR);
    }

    @Test
    @DisplayName("설정 값에도 변수를 쓸 수 있고, 키마다 따로 지정하면 그 키만 바뀐다")
    void overridesWithVariables() {
        // given
        Map<String, PathSetting> overrides = Map.of(
                ClaudePaths.USER_CONFIG_FILE, one("${home}/cfg/claude.json"),
                ClaudePaths.MANAGED_DIR, one("/opt/policy"),
                ClaudePaths.PROJECTS_DIR, one("/data/transcripts"),
                ClaudePaths.PROJECT_DIR_NAME, one(".claude-team"));

        // when
        ClaudePaths paths = ClaudePaths.resolve(OsFamily.LINUX, LINUX_HOME, overrides);

        // then
        assertThat(paths.value(ClaudePaths.USER_DIR)).contains("/home/me/.claude");
        assertThat(paths.value(ClaudePaths.USER_CONFIG_FILE)).contains("/home/me/cfg/claude.json");
        assertThat(paths.value(ClaudePaths.MANAGED_DIR)).contains("/opt/policy");
        assertThat(paths.value(ClaudePaths.PROJECTS_DIR)).contains("/data/transcripts");
        assertThat(paths.value(ClaudePaths.PROJECT_DIR_NAME)).contains(".claude-team");
        assertThat(paths.overridesOf(ClaudePaths.MANAGED_DIR)).containsExactly(ClaudePaths.MANAGED_DIR);
    }

    @Test
    @DisplayName("풀 수 없는 변수를 쓴 설정은 무시하고 기본 위치를 쓰며 그 키를 알린다")
    void unresolvableOverrideFallsBack() {
        // when
        ClaudePaths paths = ClaudePaths.resolve(
                OsFamily.LINUX,
                LINUX_HOME,
                Map.of(ClaudePaths.USER_DIR, one("${env:NOPE}/claude"), ClaudePaths.MANAGED_DIR, one("${nothing}")));

        // then
        assertThat(paths.value(ClaudePaths.USER_DIR)).contains("/home/me/.claude");
        assertThat(paths.value(ClaudePaths.MANAGED_DIR)).contains("/etc/claude-code");
        assertThat(paths.ignored()).containsExactlyInAnyOrder(ClaudePaths.USER_DIR, ClaudePaths.MANAGED_DIR);
    }

    @Test
    @DisplayName("extraProjectDirs 는 원소마다 변수를 풀고, 풀 수 없는 원소만 빼고 알린다")
    void extraProjectDirs() {
        // given
        PathSetting extra = new PathSetting.Multiple(List.of("/shared/team-claude", "${home}/more", "${env:NOPE}"));

        // when
        ClaudePaths paths =
                ClaudePaths.resolve(OsFamily.LINUX, LINUX_HOME, Map.of(ClaudePaths.EXTRA_PROJECT_DIRS, extra));

        // then
        assertThat(paths.extraProjectDirs()).containsExactly("/shared/team-claude", "/home/me/more");
        assertThat(paths.ignored()).containsExactly(ClaudePaths.EXTRA_PROJECT_DIRS);
    }

    @Test
    @DisplayName("값 여러 개를 하나만 받는 키에 주면 무시하고 기본 위치를 쓴다")
    void multipleForSingleKeyIsIgnored() {
        // when
        ClaudePaths paths = ClaudePaths.resolve(
                OsFamily.LINUX, LINUX_HOME, Map.of(ClaudePaths.USER_DIR, new PathSetting.Multiple(List.of("/a"))));

        // then
        assertThat(paths.value(ClaudePaths.USER_DIR)).contains("/home/me/.claude");
        assertThat(paths.ignored()).containsExactly(ClaudePaths.USER_DIR);
    }

    @Test
    @DisplayName("자기를 가리키는 설정은 무한히 돌지 않고 무시된다")
    void selfReferenceIsIgnored() {
        // when
        ClaudePaths paths = ClaudePaths.resolve(
                OsFamily.LINUX, LINUX_HOME, Map.of(ClaudePaths.PROJECTS_DIR, one("${projectsDir}/x")));

        // then
        assertThat(paths.value(ClaudePaths.PROJECTS_DIR)).contains("/home/me/.claude/projects");
        assertThat(paths.ignored()).containsExactly(ClaudePaths.PROJECTS_DIR);
    }

    @Test
    @DisplayName("설정을 하나 빼고 다시 풀면 그 키는 다음 후보를 쓴다")
    void withoutOverride() {
        // given
        Map<String, String> vars = Map.of("home", "/home/me", "env:CLAUDE_CONFIG_DIR", "/x");
        Map<String, PathSetting> overrides = Map.of(ClaudePaths.USER_DIR, one("/missing"));

        // when
        ClaudePaths paths =
                ClaudePaths.resolve(OsFamily.LINUX, vars, ClaudePaths.without(overrides, Set.of("userDir")));

        // then
        assertThat(paths.value(ClaudePaths.USER_DIR)).contains("/x");
    }

    @Test
    @DisplayName("위치 표가 쓰는 환경 변수는 CLAUDE_CONFIG_DIR 하나이고, 설정 키는 여덟 개다")
    void variablesAndKeys() {
        // when / then
        assertThat(ClaudePaths.environmentVariables()).containsExactly("CLAUDE_CONFIG_DIR");
        assertThat(ClaudePaths.PATH_KEYS)
                .containsOnlyKeys(
                        ClaudePaths.MANAGED_DIR,
                        ClaudePaths.USER_DIR,
                        ClaudePaths.USER_CONFIG_FILE,
                        ClaudePaths.PROJECTS_DIR,
                        ClaudePaths.PROJECT_DIR_NAME,
                        ClaudePaths.EXTRA_PROJECT_DIRS,
                        ClaudePaths.USAGE_FILE,
                        ClaudePaths.TEMP_DIR)
                .containsEntry(ClaudePaths.PROJECT_DIR_NAME, PathSetting.Shape.NAME)
                .containsEntry(ClaudePaths.EXTRA_PROJECT_DIRS, PathSetting.Shape.PATHS)
                .containsEntry(ClaudePaths.USER_DIR, PathSetting.Shape.PATH);
    }
}
