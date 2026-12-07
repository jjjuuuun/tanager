package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ProgramRunner.Program;
import tanager.application.port.out.ProviderQuery;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolVersion;

/** 그 환경에 깔린 Claude Code 버전 읽기(#392). 실제 claude 를 부르지 않는다 — 출력은 합성한 것이다. */
class ClaudeVersionSourceTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");

    private final ClaudeVersionSource source = new ClaudeVersionSource();
    private final RecordingPrograms programs = new RecordingPrograms();

    private static WorkspacePath path(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    private static ProviderQuery query(ShellEnvironment env, String home) {
        return new ProviderQuery(env, path(env, home), Map.of(), Map.of(), p -> Optional.of(Path.of("unused")));
    }

    private static Program nativeInstall(ShellEnvironment env, String home) {
        String bin = env instanceof ShellEnvironment.Wsl ? home + "/.local/bin" : home + "\\.local\\bin";
        return new Program.InFolder(path(env, bin), "claude");
    }

    @Test
    @DisplayName("Claude Code 공급자이고 최소 버전은 2.1.275 다")
    void identity() {
        assertThat(source.id()).isEqualTo(new ProviderId("claude-code"));
        assertThat(source.minimum()).isEqualTo(new ToolVersion(2, 1, 275));
        assertThat(source.supports(WIN)).isTrue();
        assertThat(source.supports(UBUNTU)).isTrue();
    }

    @Test
    @DisplayName("먼저 기본 설치 위치(~/.local/bin)의 claude --version 을 읽는다")
    void installed_nativeLocation_readFirst() {
        // given
        programs.answer(UBUNTU, nativeInstall(UBUNTU, "/home/me"), "2.1.336 (Claude Code)\n");

        // when
        Optional<ToolVersion> version = source.installed(query(UBUNTU, "/home/me"), programs);

        // then
        assertThat(version).contains(new ToolVersion(2, 1, 336));
        assertThat(programs.calls()).singleElement().satisfies(call -> {
            assertThat(call.program()).isEqualTo(nativeInstall(UBUNTU, "/home/me"));
            assertThat(call.args()).containsExactly("--version");
            assertThat(call.timeout()).isEqualTo(Duration.ofSeconds(5));
        });
    }

    @Test
    @DisplayName("Windows 도 홈 아래 .local\\bin 을 먼저 본다")
    void installed_windowsNativeLocation() {
        // given
        programs.answer(WIN, nativeInstall(WIN, "C:\\Users\\me"), "2.1.314 (Claude Code)\r\n");

        // when / then
        assertThat(source.installed(query(WIN, "C:\\Users\\me"), programs)).contains(new ToolVersion(2, 1, 314));
    }

    @Test
    @DisplayName("기본 위치에 없으면 PATH 의 claude 를 읽는다")
    void installed_notNative_fallsBackToPath() {
        // given
        programs.answer(UBUNTU, new Program.OnPath("claude"), "2.1.200 (Claude Code)\n");

        // when
        Optional<ToolVersion> version = source.installed(query(UBUNTU, "/home/me"), programs);

        // then
        assertThat(version).contains(new ToolVersion(2, 1, 200));
        assertThat(programs.calls())
                .extracting(RecordingPrograms.Call::program)
                .containsExactly(nativeInstall(UBUNTU, "/home/me"), new Program.OnPath("claude"));
    }

    @Test
    @DisplayName("기본 위치의 출력이 버전 꼴이 아니면 PATH 를 본다")
    void installed_oddNativeOutput_fallsBackToPath() {
        // given
        programs.answer(UBUNTU, nativeInstall(UBUNTU, "/home/me"), "Segmentation fault\n");
        programs.answer(UBUNTU, new Program.OnPath("claude"), "2.1.300 (Claude Code)\n");

        // when / then
        assertThat(source.installed(query(UBUNTU, "/home/me"), programs)).contains(new ToolVersion(2, 1, 300));
    }

    @Test
    @DisplayName("둘 다 못 읽으면 모름")
    void installed_nothing_unknown() {
        // when
        Optional<ToolVersion> version = source.installed(query(UBUNTU, "/home/me"), programs);

        // then
        assertThat(version).isEmpty();
        assertThat(programs.calls()).hasSize(2);
    }

    @Test
    @DisplayName("이상한 출력은 모름")
    void installed_garbage_unknown() {
        // given
        programs.answer(WIN, nativeInstall(WIN, "C:\\Users\\me"), "<html>2.1.336</html>");
        programs.answer(WIN, new Program.OnPath("claude"), "");

        // when / then
        assertThat(source.installed(query(WIN, "C:\\Users\\me"), programs)).isEmpty();
        assertThat(programs.calls()).hasSize(2);
    }
}
