package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Git for Windows 의 bash.exe 찾기(#327): 레지스트리 → 흔한 위치 → PATH 의 git.exe. */
class GitBashLocatorTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(1);
    private static final List<String> HKLM = query("HKLM");
    private static final List<String> HKCU = query("HKCU");

    private final ScriptedCommandRunner runner = new ScriptedCommandRunner();
    private final FakeWindowsFiles files = new FakeWindowsFiles();
    private final Map<String, String> env =
            new HashMap<>(Map.of("ProgramFiles", "C:\\Program Files", "LOCALAPPDATA", "C:\\Users\\me\\AppData\\Local"));

    private static List<String> query(String hive) {
        return List.of("reg.exe", "query", hive + "\\SOFTWARE\\GitForWindows", "/v", "InstallPath");
    }

    private static CommandOutcome installPath(String path) {
        return new CommandOutcome.Exited(
                0,
                ("\r\nHKEY_LOCAL_MACHINE\\SOFTWARE\\GitForWindows\r\n    InstallPath    REG_SZ    " + path + "\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
    }

    private Optional<String> find() {
        return new GitBashLocator(runner, files, key -> Optional.ofNullable(env.get(key)), TIMEOUT).find();
    }

    @Test
    @DisplayName("HKLM 의 InstallPath(공백 포함) 아래 bin\\bash.exe 를 쓰고 더 찾지 않는다")
    void machineInstall() {
        // given
        runner.on(HKLM, installPath("D:\\Dev Tools\\Git"));
        files.file("D:\\Dev Tools\\Git\\bin\\bash.exe").file("C:\\Program Files\\Git\\bin\\bash.exe");

        // when / then
        assertThat(find()).contains("D:\\Dev Tools\\Git\\bin\\bash.exe");
        assertThat(runner.commands()).containsExactly(HKLM);
        assertThat(runner.timeouts()).containsExactly(TIMEOUT);
    }

    @Test
    @DisplayName("HKLM 에 없으면 HKCU(사용자 단위 설치)를 본다. 끝 역슬래시는 겹치지 않는다")
    void userInstall() {
        // given
        runner.on(HKLM, new CommandOutcome.Exited(1, new byte[0])).on(HKCU, installPath("D:\\Git\\"));
        files.file("D:\\Git\\bin\\bash.exe");

        // when / then
        assertThat(find()).contains("D:\\Git\\bin\\bash.exe");
    }

    @Test
    @DisplayName("레지스트리 경로에 bash.exe 가 없으면(지운 설치의 흔적) 흔한 위치를 본다")
    void staleRegistryFallsBack() {
        // given
        runner.on(HKLM, installPath("D:\\Gone"));
        files.file("C:\\Program Files\\Git\\bin\\bash.exe");

        // when / then
        assertThat(find()).contains("C:\\Program Files\\Git\\bin\\bash.exe");
    }

    @Test
    @DisplayName("사용자 폴더의 %LOCALAPPDATA%\\Programs\\Git 도 흔한 위치다")
    void localAppData() {
        // given
        files.file("C:\\Users\\me\\AppData\\Local\\Programs\\Git\\bin\\bash.exe");

        // when / then
        assertThat(find()).contains("C:\\Users\\me\\AppData\\Local\\Programs\\Git\\bin\\bash.exe");
    }

    @Test
    @DisplayName("PATH 의 git.exe 에서 거슬러 올라가 찾는다(포터블 Git 의 mingw64\\bin)")
    void fromPath() {
        // given
        env.put("PATH", "C:\\Windows;\"E:\\Portable Git\\mingw64\\bin\\\";relative;");
        files.file("E:\\Portable Git\\mingw64\\bin\\git.exe")
                .file("E:\\Portable Git\\cmd\\git.exe")
                .file("E:\\Portable Git\\bin\\bash.exe");

        // when / then
        assertThat(find()).contains("E:\\Portable Git\\bin\\bash.exe");
    }

    @Test
    @DisplayName("MSYS2 의 git(usr\\bin)은 Git Bash 로 보지 않는다(범위 밖)")
    void ignoresMsys2() {
        // given
        env.put("PATH", "C:\\msys64\\usr\\bin");
        files.file("C:\\msys64\\usr\\bin\\git.exe").file("C:\\msys64\\usr\\bin\\bash.exe");

        // when / then
        assertThat(find()).isEmpty();
    }

    @Test
    @DisplayName("어디에도 없으면 비어 있고 예외도 없다(환경 변수가 없어도)")
    void notInstalled() {
        // given
        env.clear();

        // when / then
        assertThat(find()).isEmpty();
    }
}
