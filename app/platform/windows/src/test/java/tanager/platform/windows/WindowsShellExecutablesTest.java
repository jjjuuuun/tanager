package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;

/** 셸 실행 파일의 위치 · 검사 · 버전(#328). */
class WindowsShellExecutablesTest {
    private static final String WSL = "C:\\Windows\\System32\\wsl.exe";
    private static final String POWERSHELL = "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe";
    private static final String CMD = "C:\\Windows\\system32\\cmd.exe";
    private static final String GIT = "C:\\Program Files\\Git\\bin\\bash.exe";
    private static final Map<String, String> ENV =
            Map.of("SystemRoot", "C:\\Windows", "ComSpec", CMD, "ProgramFiles", "C:\\Program Files");

    private final FakeWindowsFiles files =
            new FakeWindowsFiles().file(WSL).file(POWERSHELL).file(CMD);
    private final Map<String, PeFileVersion> versions = new HashMap<>();
    private Optional<String> git = Optional.empty();

    private WindowsShellExecutables executables() {
        return new WindowsShellExecutables(
                files,
                key -> Optional.ofNullable(ENV.get(key)),
                () -> git,
                file -> Optional.ofNullable(versions.get(file)));
    }

    private ShellExecutable resolve(ShellTool tool, Map<ShellTool, String> chosen) {
        return executables().resolve(chosen).stream()
                .filter(e -> e.tool() == tool)
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("지정하지 않으면 자동으로 찾은 파일이 지금 쓰는 파일이고, 못 찾은 Git Bash 는 비어 있다")
    void automatic() {
        assertThat(executables().resolve(Map.of()))
                .containsExactly(
                        auto(ShellTool.WSL, Optional.of(WSL)),
                        auto(ShellTool.POWERSHELL, Optional.of(POWERSHELL)),
                        auto(ShellTool.CMD, Optional.of(CMD)),
                        auto(ShellTool.GIT_BASH, Optional.empty()));
    }

    private static ShellExecutable auto(ShellTool tool, Optional<String> path) {
        return new ShellExecutable(tool, path, path, Optional.empty(), Optional.empty());
    }

    @Test
    @DisplayName("지정한 파일이 있으면 그것을 쓰고 자동으로 찾은 것도 같이 알려 준다")
    void chosen() {
        // given
        git = Optional.of(GIT);
        files.file(GIT).file("D:\\Tools\\Git\\bin\\bash.exe");

        // when
        ShellExecutable bash = resolve(ShellTool.GIT_BASH, Map.of(ShellTool.GIT_BASH, "D:\\Tools\\Git\\bin\\bash.exe"));

        // then
        assertThat(bash.used()).contains("D:\\Tools\\Git\\bin\\bash.exe");
        assertThat(bash.automatic()).contains(GIT);
        assertThat(bash.unusable()).isEmpty();
    }

    @Test
    @DisplayName("지정한 파일이 사라졌으면 자동으로 찾은 파일을 대신 쓰고 쓸 수 없는 경로를 알린다")
    void substituted() {
        ShellExecutable cmd = resolve(ShellTool.CMD, Map.of(ShellTool.CMD, "E:\\old\\cmd.exe"));

        assertThat(cmd.used()).contains(CMD);
        assertThat(cmd.unusable()).contains("E:\\old\\cmd.exe");
        assertThat(executables().used(ShellTool.CMD, Map.of(ShellTool.CMD, "E:\\old\\cmd.exe")))
                .contains(CMD);
    }

    @Test
    @DisplayName("없는 파일 · 상대 경로 · 다른 이름의 파일은 쓸 수 없다. 이름은 대소문자를 가리지 않는다")
    void check() {
        // given
        files.file("D:\\Git\\git-bash.exe").file("D:\\Git\\bin\\BASH.EXE");
        WindowsShellExecutables executables = executables();

        // when / then
        assertThat(executables.check(ShellTool.GIT_BASH, "D:\\Git\\bin\\BASH.EXE"))
                .isEmpty();
        assertThat(executables.check(ShellTool.GIT_BASH, "D:\\nope\\bash.exe")).contains(ExecutableProblem.NOT_FOUND);
        assertThat(executables.check(ShellTool.GIT_BASH, "bash.exe")).contains(ExecutableProblem.NOT_FOUND);
        // git-bash.exe 는 별도 창(mintty)을 띄운다
        assertThat(executables.check(ShellTool.GIT_BASH, "D:\\Git\\git-bash.exe"))
                .contains(ExecutableProblem.WRONG_FILE);
    }

    @Test
    @DisplayName("버전: PowerShell 은 5.1.<빌드>, WSL 은 설치 폴더의 wsl.exe, 나머지는 파일 버전 세 자리")
    void versions() {
        // given
        git = Optional.of(GIT);
        files.file(GIT);
        versions.put(POWERSHELL, new PeFileVersion(10, 0, 26100, 9818));
        versions.put(CMD, new PeFileVersion(10, 0, 26100, 9818));
        versions.put(WSL, new PeFileVersion(10, 0, 26100, 9818));
        versions.put("C:\\Program Files\\WSL\\wsl.exe", new PeFileVersion(2, 6, 1, 0));
        versions.put(GIT, new PeFileVersion(2, 47, 1, 1));

        // when
        List<Optional<String>> found = executables().resolve(Map.of()).stream()
                .map(ShellExecutable::version)
                .toList();

        // then
        assertThat(found)
                .containsExactly(
                        Optional.of("2.6.1"),
                        Optional.of("5.1.26100"),
                        Optional.of("10.0.26100"),
                        Optional.of("2.47.1"));
    }

    @Test
    @DisplayName("버전을 읽지 못하면 비어 있다")
    void unknownVersion() {
        assertThat(resolve(ShellTool.CMD, Map.of()).version()).isEmpty();
    }
}
