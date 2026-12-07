package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Assume;
import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.Integration;
import tanager.application.port.out.LaunchCommand;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.WorkingDir;

class WindowsLaunchCommandsTest {
    private static final String WSL_EXE = "C:\\Windows\\System32\\wsl.exe";
    private static final String PS_EXE = "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe";
    private static final String CMD_EXE = "C:\\Windows\\System32\\cmd.exe";

    private static final ShellProfile WSL = new ShellProfile(
            new ProfileId("wsl:Ubuntu"),
            "Ubuntu",
            ShellKind.BASH,
            new ShellEnvironment.Wsl("Ubuntu"),
            new LaunchTemplate(WSL_EXE, List.of("-d", "Ubuntu")),
            IntegrationMode.OSC7);
    private static final ShellProfile POWERSHELL = new ShellProfile(
            new ProfileId("powershell"),
            "Windows PowerShell",
            ShellKind.WINDOWS_POWERSHELL,
            new ShellEnvironment.Windows(),
            new LaunchTemplate(PS_EXE, List.of("-NoLogo")),
            IntegrationMode.OSC9_9);
    private static final ShellProfile CMD = new ShellProfile(
            new ProfileId("cmd"),
            "cmd",
            ShellKind.CMD,
            new ShellEnvironment.Windows(),
            new LaunchTemplate(CMD_EXE, List.of()),
            IntegrationMode.NONE);

    private static final ShellProfile GIT_BASH = new ShellProfile(
            new ProfileId("gitBash"),
            "Git Bash",
            ShellKind.GIT_BASH,
            new ShellEnvironment.Windows(),
            new LaunchTemplate("C:\\Program Files\\Git\\bin\\bash.exe", List.of()),
            IntegrationMode.OSC9_9);

    private static final String USER_PROFILE = "C:\\Users\\me";

    private static WorkingDir path(ShellEnvironment env, String raw) {
        return new WorkingDir.At(WorkspacePath.of(env, raw).value().orElseThrow());
    }

    private static LaunchCommand of(ShellProfile profile, WorkingDir dir) {
        return WindowsLaunchCommands.of(
                profile,
                dir,
                USER_PROFILE,
                Optional.empty(),
                new Integration.Unavailable(new Integration.Problem.NotSupported()));
    }

    @Test
    @DisplayName("P1 WSL 은 wsl.exe -d 배포판 --cd 경로 -- bash -i 이고 작업 디렉터리는 비운다")
    void wslUsesCdOption() {
        LaunchCommand command = of(WSL, path(new ShellEnvironment.Wsl("Ubuntu"), "/home/me/p"));

        assertThat(command.argv()).containsExactly(WSL_EXE, "-d", "Ubuntu", "--cd", "/home/me/p", "--", "bash", "-i");
        assertThat(command.workingDirectory()).isEmpty();
        assertThat(command.environment()).isEmpty();
    }

    @Test
    @DisplayName("P1b 어떤 셸이든 환경 변수 이름은 대소문자를 무시한다(Windows 호스트)")
    void environmentNamesAreCaseInsensitive() {
        assertThat(of(WSL, path(new ShellEnvironment.Wsl("Ubuntu"), "/home/me/p"))
                        .envNames())
                .isEqualTo(LaunchCommand.EnvNames.CASE_INSENSITIVE);
        assertThat(of(POWERSHELL, new WorkingDir.Home()).envNames()).isEqualTo(LaunchCommand.EnvNames.CASE_INSENSITIVE);
        assertThat(of(CMD, new WorkingDir.Home()).envNames()).isEqualTo(LaunchCommand.EnvNames.CASE_INSENSITIVE);
    }

    @Test
    @DisplayName("P2 PowerShell 은 템플릿 그대로 띄우고 작업 디렉터리를 Windows 경로로 준다")
    void powershellUsesWorkingDirectory() {
        LaunchCommand command = of(POWERSHELL, path(new ShellEnvironment.Windows(), "C:\\work"));

        assertThat(command.argv()).containsExactly(PS_EXE, "-NoLogo");
        assertThat(command.workingDirectory()).contains("C:\\work");
        assertThat(command.environment()).isEmpty();
    }

    @Test
    @DisplayName("P3 cmd 는 실행 파일만으로 띄우고 작업 디렉터리를 Windows 경로로 준다")
    void cmdUsesWorkingDirectory() {
        LaunchCommand command = of(CMD, path(new ShellEnvironment.Windows(), "C:\\work"));

        assertThat(command.argv()).containsExactly(CMD_EXE);
        assertThat(command.workingDirectory()).contains("C:\\work");
    }

    @Test
    @DisplayName("P4 공백 · 한글이 든 경로도 argv 원소 하나로 유지한다")
    void unusualPathsStayOneArgument() {
        WorkingDir linux = path(new ShellEnvironment.Wsl("Ubuntu"), "/home/me/한글 폴더 #1");
        WorkingDir windows = path(new ShellEnvironment.Windows(), "C:\\한글 폴더 #1");

        assertThat(of(WSL, linux).argv()).contains("/home/me/한글 폴더 #1");
        assertThat(of(CMD, windows).workingDirectory()).contains("C:\\한글 폴더 #1");
    }

    @Test
    @DisplayName("P5 프로파일과 경로의 환경이 다르면 거부한다")
    void mismatchedEnvironmentIsRejected() {
        WorkingDir windows = path(new ShellEnvironment.Windows(), "C:\\work");
        WorkingDir otherDistro = path(new ShellEnvironment.Wsl("Debian"), "/home/me");

        assertThatThrownBy(() -> of(WSL, windows)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> of(WSL, otherDistro)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> of(POWERSHELL, otherDistro)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("P6 WSL 의 홈은 --cd ~ 로 넘기고 작업 디렉터리는 비운다")
    void wslHomeUsesTilde() {
        LaunchCommand command = of(WSL, new WorkingDir.Home());

        assertThat(command.argv()).containsExactly(WSL_EXE, "-d", "Ubuntu", "--cd", "~", "--", "bash", "-i");
        assertThat(command.workingDirectory()).isEmpty();
    }

    @Test
    @DisplayName("P7 PowerShell 의 홈은 USERPROFILE 을 작업 디렉터리로 준다")
    void powershellHomeUsesUserProfile() {
        LaunchCommand command = of(POWERSHELL, new WorkingDir.Home());

        assertThat(command.argv()).containsExactly(PS_EXE, "-NoLogo");
        assertThat(command.workingDirectory()).contains(USER_PROFILE);
    }

    @Test
    @DisplayName("P8 cmd 의 홈도 USERPROFILE 을 작업 디렉터리로 준다")
    void cmdHomeUsesUserProfile() {
        LaunchCommand command = of(CMD, new WorkingDir.Home());

        assertThat(command.argv()).containsExactly(CMD_EXE);
        assertThat(command.workingDirectory()).contains(USER_PROFILE);
    }

    @Test
    @DisplayName("P9 Git Bash 는 통합이 없으면 로그인 셸(--login -i)로 띄우고 작업 디렉터리를 Windows 경로로 준다(#327)")
    void gitBashWithoutIntegration() {
        LaunchCommand command = of(GIT_BASH, path(new ShellEnvironment.Windows(), "C:\\work"));

        assertThat(command.argv()).containsExactly("C:\\Program Files\\Git\\bin\\bash.exe", "--login", "-i");
        assertThat(command.workingDirectory()).contains("C:\\work");
        assertThat(command.environment()).isEmpty();
    }

    @Test
    @DisplayName("P10 Git Bash 는 통합이 있으면 TANAGER_RC 로만 스크립트 경로를 넘기고, 못 읽으면 로그인 셸로 물러선다(#327)")
    void gitBashWithIntegration() {
        // given
        Path directory = Path.of("O'Neil app", "shell-integration");

        // when
        LaunchCommand command = WindowsLaunchCommands.of(
                GIT_BASH, new WorkingDir.Home(), USER_PROFILE, Optional.empty(), new Integration.Installed(directory));

        // then
        assertThat(command.argv())
                .containsExactly(
                        "C:\\Program Files\\Git\\bin\\bash.exe",
                        "-c",
                        "IFS=; set -f; [ -r $TANAGER_RC ] && CYG_SYS_BASHRC=1 exec $BASH --rcfile $TANAGER_RC -i; "
                                + "exec $BASH --login -i");
        assertThat(command.environment())
                .isEqualTo(
                        Map.of("TANAGER_RC", directory.resolve("tanager.bash").toString()));
        assertThat(command.workingDirectory()).contains(USER_PROFILE);
    }

    @Provide
    Arbitrary<String> segments() {
        return Arbitraries.strings()
                .withChars(' ', '#', '%', '&', '한', '글', 'a', 'Z', '1', '_', '-')
                .ofMinLength(1)
                .ofMaxLength(20);
    }

    @Property
    @Label("어떤 경로든 정규화된 경로 문자열이 argv 원소 하나 또는 작업 디렉터리 그대로 쓰인다")
    void pathIsNeverSplitOrAltered(@ForAll("segments") String segment) {
        var linux = WorkspacePath.of(new ShellEnvironment.Wsl("Ubuntu"), "/home/" + segment);
        var windows = WorkspacePath.of(new ShellEnvironment.Windows(), "C:\\" + segment);
        Assume.that(linux.isOk() && windows.isOk());

        LaunchCommand wsl = of(WSL, new WorkingDir.At(linux.value().orElseThrow()));
        LaunchCommand cmd = of(CMD, new WorkingDir.At(windows.value().orElseThrow()));

        assertThat(wsl.argv().stream()
                        .filter(a -> a.equals(linux.value().orElseThrow().path()))
                        .count())
                .isEqualTo(1);
        assertThat(wsl.argv()).hasSize(8);
        assertThat(cmd.workingDirectory())
                .isEqualTo(Optional.of(windows.value().orElseThrow().path()));
        assertThat(cmd.argv()).containsExactly(CMD_EXE);
        assertThat(cmd.environment()).isEqualTo(Map.of());
    }

    // ---- 이슈 #107: pty4j 가 이스케이프하지 않는 따옴표 · 끝 역슬래시 방어 ----

    private static ShellProfile wslWithArgs(String... args) {
        return new ShellProfile(
                new ProfileId("wsl:Ubuntu"),
                "Ubuntu",
                ShellKind.BASH,
                new ShellEnvironment.Wsl("Ubuntu"),
                new LaunchTemplate(WSL_EXE, List.of(args)),
                IntegrationMode.OSC7);
    }

    private static ShellProfile powershellWithArgs(String... args) {
        return new ShellProfile(
                new ProfileId("powershell"),
                "Windows PowerShell",
                ShellKind.WINDOWS_POWERSHELL,
                new ShellEnvironment.Windows(),
                new LaunchTemplate(PS_EXE, List.of(args)),
                IntegrationMode.OSC9_9);
    }

    @Test
    @DisplayName("공백이 있어 따옴표로 감싸질 원소에 큰따옴표가 있으면 IllegalArgumentException 으로 거부한다")
    void rejectsQuoteInWrappedElement() {
        assertThatThrownBy(() -> of(wslWithArgs("-d", "Ub\"x y"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> of(powershellWithArgs("-Command", "a\" b"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("공백이 있어 따옴표로 감싸질 원소가 역슬래시로 끝나면 IllegalArgumentException 으로 거부한다")
    void rejectsTrailingBackslashInWrappedElement() {
        assertThatThrownBy(() -> of(wslWithArgs("-d", "Ub x\\"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> of(powershellWithArgs("-File", "C:\\a b\\"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("탭만 있어도 감싸지는 원소이므로 큰따옴표 · 끝 역슬래시를 거부한다")
    void tabOnlyElementIsTreatedAsWrapped() {
        assertThatThrownBy(() -> of(powershellWithArgs("-Command", "a\t\"b"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> of(powershellWithArgs("-File", "C:\\a\tb\\"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("큰따옴표로 시작하는 공백 원소는 pty4j 가 감싸지 않고 그대로 넘기므로 거부한다")
    void rejectsElementStartingWithQuoteAndContainingSpace() {
        assertThatThrownBy(() -> of(powershellWithArgs("-Command", "\"a b"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> of(wslWithArgs("-d", "\"Ub x\""), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("공백이 없는 원소의 끝 역슬래시는 감싸지지 않으므로 거부하지 않는다")
    void allowsTrailingBackslashWithoutSpace() {
        LaunchCommand command = of(wslWithArgs("-d", "Ub\\"), new WorkingDir.Home());
        assertThat(command.argv()).contains("Ub\\");
    }

    @Test
    @DisplayName("WSL 의 -- 앞 원소는 공백이 없어 감싸지지 않아도 큰따옴표가 있으면 거부한다(wsl.exe 가 \" 부터 다음 \" 까지 한 토큰으로 읽는다)")
    void wslRejectsAnyQuoteBeforeSeparator() {
        assertThatThrownBy(() -> of(wslWithArgs("-d", "Ub\"x"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> of(wslWithArgs("-d", "\"Ub"), new WorkingDir.Home()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("WSL 의 -- 뒤 셸 명령 원소의 큰따옴표(\"$TANAGER_RC\")는 허용한다")
    void wslAllowsQuoteAfterSeparator() {
        LaunchCommand command = WindowsLaunchCommands.of(
                WSL,
                new WorkingDir.Home(),
                USER_PROFILE,
                Optional.empty(),
                new Integration.Installed(Path.of("integration-dir")));
        assertThat(command.argv()).contains("\"$TANAGER_RC\"");
    }

    @Test
    @DisplayName("Windows 셸은 감싸지지 않는 원소의 큰따옴표를 거부하지 않는다(-- 규칙은 wsl.exe 에만 해당)")
    void windowsShellAllowsQuoteInUnwrappedElement() {
        LaunchCommand command = of(powershellWithArgs("-Command", "a\"b"), new WorkingDir.Home());
        assertThat(command.argv()).contains("a\"b");
    }

    @Test
    @DisplayName("위험 WSL 경로는 WorkspacePath 가 거부하고, 우회해 같은 문자열로 --cd argv 를 만들어도 방어 검사가 거부한다")
    void unsafeWslPathIsRejectedAtSourceAndAtArgv() {
        // given
        ShellEnvironment ubuntu = new ShellEnvironment.Wsl("Ubuntu");
        String unsafe = "/tmp/x\" -- touch /tmp/proof #";
        List<String> bypassed = List.of(WSL_EXE, "-d", "Ubuntu", "--cd", unsafe, "--", "bash", "-i");

        // when / then
        assertThat(WorkspacePath.of(ubuntu, unsafe).isOk()).isFalse();
        assertThatThrownBy(() -> WindowsLaunchCommands.requireSafeArgv(ubuntu, bypassed))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- 창 표시(#386) ----

    @Test
    @DisplayName("WSL 셸에는 TANAGER_PANE 을 더하고 WSLENV 맨 뒤에 TANAGER_PANE/u 를 하나만 둔다 — 물려받은 같은 항목은 지운다(#386)")
    void wslGetsPaneMarker() {
        // given: Tanager 안에서 Tanager 를 띄워 WSLENV 에 이미 TANAGER_PANE 이 있다
        LaunchCommand base = WindowsLaunchCommands.of(
                WSL,
                new WorkingDir.Home(),
                USER_PROFILE,
                Optional.of("USERPROFILE/p:tanager_pane/u"),
                new Integration.Installed(Path.of("integration-dir")));

        // when
        LaunchCommand command = WindowsLaunchCommands.withPane(base, WSL.env(), "10:p3");

        // then
        assertThat(command.environment()).containsEntry("TANAGER_PANE", "10:p3");
        assertThat(command.environment()).containsEntry("WSLENV", "USERPROFILE/p:TANAGER_RC/p:TANAGER_PANE/u");
        assertThat(command.argv()).isEqualTo(base.argv());
    }

    @Test
    @DisplayName("Windows 셸 · 셸 통합이 없는 WSL 셸에는 창 표시를 더하지 않는다(#386)")
    void othersUnchangedByPane() {
        // given
        LaunchCommand powershell = WindowsLaunchCommands.of(
                POWERSHELL,
                new WorkingDir.Home(),
                USER_PROFILE,
                Optional.empty(),
                new Integration.Installed(Path.of("integration-dir")));
        LaunchCommand plainWsl = of(WSL, new WorkingDir.Home());

        // then
        assertThat(WindowsLaunchCommands.withPane(powershell, POWERSHELL.env(), "10:p1"))
                .isEqualTo(powershell);
        assertThat(WindowsLaunchCommands.withPane(plainWsl, WSL.env(), "10:p1")).isEqualTo(plainWsl);
    }
}
