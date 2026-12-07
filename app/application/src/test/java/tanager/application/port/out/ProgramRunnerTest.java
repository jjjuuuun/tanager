package tanager.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.application.port.out.ProgramRunner.Program;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** 프로그램 이름 규칙과 아무것도 돌리지 않는 실행기(#392). */
class ProgramRunnerTest {
    private static final WorkspacePath BIN = WorkspacePath.of(new ShellEnvironment.Wsl("Ubuntu"), "/home/me/.local/bin")
            .value()
            .orElseThrow();

    @ParameterizedTest
    @ValueSource(strings = {"", ".claude", "-x", "../claude", "a/b", "a\\b", "a b", "claude.exe\"", "a:b"})
    @DisplayName("경로 · 옵션 · 따옴표로 읽힐 수 있는 이름은 거부한다")
    void program_oddName_rejected(String name) {
        assertThatThrownBy(() -> new Program.OnPath(name)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Program.InFolder(BIN, name)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("보통 이름은 받는다")
    void program_plainName_accepted() {
        assertThat(new Program.OnPath("claude").name()).isEqualTo("claude");
        assertThat(new Program.InFolder(BIN, "claude-code_2.x").folder()).isEqualTo(BIN);
    }

    @Test
    @DisplayName("none 은 아무것도 돌리지 않는다")
    void none_runsNothing() {
        assertThat(ProgramRunner.none()
                        .output(
                                new ShellEnvironment.Windows(),
                                new Program.OnPath("claude"),
                                List.of("--version"),
                                Duration.ofSeconds(1)))
                .isEmpty();
    }
}
