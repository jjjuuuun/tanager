package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.PathTranslation;
import tanager.domain.history.PathTranslator;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WslMount;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;

/** 탐색기에서 복사하거나 끌어 놓은 파일을 그 창의 셸에 넣을 글자로(#384). */
class FilePasteTest {
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final ShellProfile UBUNTU =
            profile("wsl:Ubuntu", ShellKind.BASH, new ShellEnvironment.Wsl("Ubuntu"), IntegrationMode.OSC7);
    private static final ShellProfile DEBIAN =
            profile("wsl:Debian", ShellKind.BASH, new ShellEnvironment.Wsl("Debian"), IntegrationMode.OSC7);
    private static final ShellProfile POWERSHELL =
            profile("powershell", ShellKind.WINDOWS_POWERSHELL, WINDOWS, IntegrationMode.OSC9_9);
    private static final ShellProfile CMD = profile("cmd", ShellKind.CMD, WINDOWS, IntegrationMode.OSC9_9);
    private static final ShellProfile GIT_BASH = profile("git-bash", ShellKind.GIT_BASH, WINDOWS, IntegrationMode.OSC7);
    private static final PathTranslation PATHS = (from, to) -> PathTranslator.translate(from, to, WslMount.DEFAULT);

    private final FilePaste paste = new FilePaste(new FakeHostFiles(), PATHS);

    private static ShellProfile profile(String id, ShellKind kind, ShellEnvironment env, IntegrationMode mode) {
        return new ShellProfile(new ProfileId(id), id, kind, env, new LaunchTemplate(id + ".exe", List.of()), mode);
    }

    @Test
    @DisplayName("WSL 창: C:\\Users\\me\\a.txt → /mnt/c/Users/me/a.txt")
    void wslGetsMountedPath() {
        // when
        Optional<String> text = paste.text(List.of(Path.of("C:\\Users\\me\\a.txt")), UBUNTU);

        // then
        assertThat(text).contains("/mnt/c/Users/me/a.txt");
    }

    @Test
    @DisplayName("PowerShell 창: Windows 경로 그대로")
    void powershellGetsWindowsPath() {
        // when
        Optional<String> text = paste.text(List.of(Path.of("C:\\Users\\me\\a.txt")), POWERSHELL);

        // then
        assertThat(text).contains("C:\\Users\\me\\a.txt");
    }

    @Test
    @DisplayName("공백이 있으면 셸이 한 인수로 읽게 감싼다 — WSL 은 작은따옴표, cmd 는 큰따옴표")
    void spacesAreQuotedPerShell() {
        // given
        List<Path> files = List.of(Path.of("C:\\my docs\\b.txt"));

        // when · then
        assertThat(paste.text(files, UBUNTU)).contains("'/mnt/c/my docs/b.txt'");
        assertThat(paste.text(files, POWERSHELL)).contains("'C:\\my docs\\b.txt'");
        assertThat(paste.text(files, CMD)).contains("\"C:\\my docs\\b.txt\"");
    }

    @Test
    @DisplayName("파일 두 개는 공백으로 잇는다(Enter 없음)")
    void twoFilesAreJoinedWithSpace() {
        // when
        Optional<String> text =
                paste.text(List.of(Path.of("C:\\Users\\me\\a.txt"), Path.of("C:\\my docs\\b.txt")), UBUNTU);

        // then
        assertThat(text).contains("/mnt/c/Users/me/a.txt '/mnt/c/my docs/b.txt'");
    }

    @Test
    @DisplayName("Git Bash 창: /c/… 형식")
    void gitBashGetsMsysPath() {
        // when
        Optional<String> text = paste.text(List.of(Path.of("C:\\Users\\me\\a.txt")), GIT_BASH);

        // then
        assertThat(text).contains("/c/Users/me/a.txt");
    }

    @Test
    @DisplayName("WSL 안의 파일(\\\\wsl.localhost\\Ubuntu\\…)은 그 배포판 창에서 리눅스 경로다")
    void wslUncBecomesLinuxPathInSameDistro() {
        // when
        Optional<String> text = paste.text(List.of(Path.of("\\\\wsl.localhost\\Ubuntu\\home\\me\\x.txt")), UBUNTU);

        // then
        assertThat(text).contains("/home/me/x.txt");
    }

    @Test
    @DisplayName("셸 환경으로 바꿀 수 없는 경로(다른 배포판의 파일)는 받은 경로 그대로 감싸 넣는다")
    void untranslatablePathFallsBackToHostPath() {
        // when
        Optional<String> text = paste.text(List.of(Path.of("\\\\wsl.localhost\\Ubuntu\\home\\me\\x.txt")), DEBIAN);

        // then
        assertThat(text).contains("'\\\\wsl.localhost\\Ubuntu\\home\\me\\x.txt'");
    }

    @Test
    @DisplayName("작업 경로로 읽을 수 없는 호스트 경로도 글자 그대로 감싸 넣는다")
    void unreadableHostPathIsUsedAsIs() {
        // when
        Optional<String> text = paste.text(List.of(Path.of("my file.txt")), POWERSHELL);

        // then
        assertThat(text).contains("'my file.txt'");
    }

    @Test
    @DisplayName("파일이 없으면 넣을 것이 없다")
    void noFilesIsEmpty() {
        // when · then
        assertThat(paste.text(List.of(), UBUNTU)).isEmpty();
    }

    // Windows 는 제어 문자가 든 이름을 Path 로 만들지 못한다(그래서 그곳에서는 생길 수 없다)
    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("제어 문자가 든 파일은 빼고 넣는다 — 그것뿐이면 넣을 것이 없다(받은 경로 그대로 넣는 길도 같다)")
    void filesWithControlCharactersAreLeftOut() {
        // given: 작업 경로로 읽히지 않는 이름(받은 글자 그대로 넣는 길)
        Path control = Path.of("bad\u001b[201~name.txt");

        // when · then
        assertThat(paste.text(List.of(control, Path.of("C:\\Users\\me\\a.txt")), UBUNTU))
                .contains("/mnt/c/Users/me/a.txt");
        assertThat(paste.text(List.of(control), POWERSHELL)).isEmpty();
    }
}
