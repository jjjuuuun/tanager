package tanager.domain.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OsFamilyTest {

    @Test
    @DisplayName("Windows 환경은 windows 계열, WSL 배포판은 linux 계열이다")
    void environmentFamily() {
        // given
        ShellEnvironment windows = new ShellEnvironment.Windows();
        ShellEnvironment wsl = new ShellEnvironment.Wsl("Ubuntu-24.04");

        // when / then
        assertThat(windows.family()).isEqualTo(OsFamily.WINDOWS);
        assertThat(wsl.family()).isEqualTo(OsFamily.LINUX);
    }

    @Test
    @DisplayName("계열 id 는 소문자 windows · linux · macos 이고 id 로 되찾는다")
    void idsRoundTrip() {
        // when / then
        assertThat(Arrays.stream(OsFamily.values()).map(OsFamily::id)).containsExactly("windows", "linux", "macos");
        for (OsFamily family : OsFamily.values()) {
            assertThat(OsFamily.ofId(family.id())).contains(family);
        }
        assertThat(OsFamily.ofId("Windows")).isEmpty();
        assertThat(OsFamily.ofId("bsd")).isEmpty();
    }
}
