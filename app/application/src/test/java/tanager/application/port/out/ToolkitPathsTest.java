package tanager.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ProviderId;

/** 도구함 위치 설정(config {@code toolkit.paths}, #251). */
class ToolkitPathsTest {
    private static final ProviderId CLAUDE = new ProviderId("claude-code");
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu-24.04");
    private static final ShellEnvironment DEBIAN = new ShellEnvironment.Wsl("Debian");

    private static PathSetting one(String raw) {
        return new PathSetting.Single(raw);
    }

    @Test
    @DisplayName("기본 설정에는 위치 지정이 없다 — 어느 공급자 · 환경이든 빈 맵이다")
    void defaultsHaveNoOverrides() {
        // when
        ToolkitConfig defaults = ToolkitConfig.defaults();

        // then
        assertThat(defaults.paths()).isEmpty();
        assertThat(defaults.pathsFor(CLAUDE, UBUNTU)).isEmpty();
        assertThat(defaults.pathsFor(CLAUDE, WIN)).isEmpty();
    }

    @Test
    @DisplayName("환경별 지정이 전체 지정을 이기고, 다른 키는 전체 지정이 남는다")
    void environmentOverrideWins() {
        // given
        ProviderPaths paths = new ProviderPaths(
                Map.of("userDir", one("D:\\cfg\\claude"), "projectDirName", one(".claude")),
                Map.of(UBUNTU, Map.of("userDir", one("/data/claude"))));
        ToolkitConfig config = new ToolkitConfig(List.of(), true, Map.of(CLAUDE, paths));

        // when / then
        assertThat(config.pathsFor(CLAUDE, UBUNTU))
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of("userDir", one("/data/claude"), "projectDirName", one(".claude")));
        assertThat(config.pathsFor(CLAUDE, DEBIAN)).containsEntry("userDir", one("D:\\cfg\\claude"));
        assertThat(config.pathsFor(CLAUDE, WIN)).containsEntry("userDir", one("D:\\cfg\\claude"));
        assertThat(config.pathsFor(new ProviderId("codex"), WIN)).isEmpty();
    }

    @Test
    @DisplayName("위치 설정은 만든 뒤 바꿀 수 없다(방어 복사)")
    void pathsAreCopied() {
        // given
        Map<String, PathSetting> all = new HashMap<>(Map.of("userDir", one("/a")));
        List<String> extra = new ArrayList<>(List.of("/x"));
        PathSetting.Multiple many = new PathSetting.Multiple(extra);
        ProviderPaths paths = new ProviderPaths(all, Map.of());

        // when
        all.put("managedDir", one("/b"));
        extra.add("/y");

        // then
        assertThat(paths.all()).containsOnlyKeys("userDir");
        assertThat(many.raw()).containsExactly("/x");
        assertThatThrownBy(() -> paths.all().put("x", one("/c"))).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("위치 값 원문은 비어 있지 않다")
    void rawIsNotBlank() {
        assertThatIllegalArgumentException().isThrownBy(() -> new PathSetting.Single(" "));
        assertThatIllegalArgumentException().isThrownBy(() -> new PathSetting.Multiple(List.of("/a", "")));
    }

    @Test
    @DisplayName("값 하나는 그 원문, 여러 값은 원문 목록으로 꺼낸다")
    void rawValues() {
        // when / then
        assertThat(one("/a").values()).containsExactly("/a");
        assertThat(new PathSetting.Multiple(List.of("/a", "/b")).values()).containsExactly("/a", "/b");
    }

    @Test
    @DisplayName("ShellHome 은 홈과 그 환경 변수 값을 담고 변수 맵을 복사한다")
    void shellHomeCopiesVariables() {
        // given
        Map<String, String> vars = new HashMap<>(Map.of("CLAUDE_CONFIG_DIR", "/x"));
        ShellHome home = new ShellHome(
                tanager.domain.history.WorkspacePath.of(UBUNTU, "/home/u")
                        .value()
                        .orElseThrow(),
                vars);

        // when
        vars.clear();

        // then
        assertThat(home.variables()).containsEntry("CLAUDE_CONFIG_DIR", "/x");
        assertThat(home.variable("CLAUDE_CONFIG_DIR")).contains("/x");
        assertThat(home.variable("OTHER")).isEmpty();
    }
}
