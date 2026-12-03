package tanager.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import tanager.adapter.pty.Pty4jLauncher;
import tanager.application.platform.PlatformSelection;
import tanager.application.port.out.Integration;
import tanager.application.port.out.LaunchCommand;
import tanager.application.port.out.OutputCollector;
import tanager.application.port.out.PlatformModule;
import tanager.application.port.out.TerminalSize;
import tanager.application.port.out.TerminalStream;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.CwdReport;
import tanager.domain.session.OscScanner;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.WorkingDir;

/**
 * 실제 Git for Windows 의 bash 를 ConPTY 로 띄워 셸 통합을 확인한다(#327). Git 이 없으면 건너뛴다. 셸의 {@code HOME} 과 스크립트 폴더는
 * 임시 폴더라 사용자 홈 · 앱 데이터에 쓰지 않는다.
 */
@Tag("windows")
@EnabledOnOs(OS.WINDOWS)
class GitBashConPtyTest {
    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final String SCRIPT = "tanager.bash";

    @TempDir
    Path temp;

    private final OutputCollector out = new OutputCollector();
    private final List<TerminalStream> opened = new ArrayList<>();
    private PlatformModule platform;
    private ShellProfile gitBash;
    private Path home;

    @BeforeEach
    void findGitBash() throws IOException {
        platform = PlatformSelection.select(
                        ServiceLoader.load(PlatformModule.class).stream()
                                .map(ServiceLoader.Provider::get)
                                .toList(),
                        TanagerApp.currentOs())
                .value()
                .orElseThrow();
        Optional<ShellProfile> found = platform.shells().stream()
                .filter(p -> p.kind() == ShellKind.GIT_BASH)
                .findFirst();
        Assumptions.assumeTrue(found.isPresent(), "Git for Windows 가 없다");
        gitBash = found.orElseThrow();
        home = Files.createDirectory(temp.resolve("home"));
    }

    @AfterEach
    void closeAll() {
        // 셸이 끝나기 전에 @TempDir 를 지우면 "사용 중" 으로 실패한다
        opened.forEach(TerminalStream::close);
        opened.forEach(stream -> await().atMost(WAIT)
                .until(() -> stream.onExit().toCompletableFuture().isDone()));
    }

    @Test
    @DisplayName("한글 · 공백 폴더에서 띄우면 그 Windows 경로를 알리고, cd /c/… · cd / 도 Windows 경로로 알린다")
    void reportsWindowsPaths() throws Exception {
        // given
        Path start = Files.createDirectory(temp.resolve("한글 폴더 #1"));
        Path other = Files.createDirectory(temp.resolve("other"));

        // when
        TerminalStream stream = launch(installed("app"), start);

        // then
        awaitLastReport(start);
        type(stream, "cd '" + msys(other) + "'");
        awaitLastReport(other);
        type(stream, "cd /");
        // Git 의 / 는 설치 폴더다 — /c/… 글자 규칙으로는 알 수 없다
        awaitLastReport(Path.of(gitBash.launch().executable()).getParent().getParent());
        assertThat(reports())
                .allSatisfy(path -> assertThat(WorkspacePath.of(new ShellEnvironment.Windows(), path)
                                .isOk())
                        .as(path)
                        .isTrue());
    }

    @Test
    @DisplayName("로그인 셸처럼 ~/.bash_profile 을 읽고, 그 안의 shopt -q login_shell 은 참이며, 사용자 파일을 고치거나 만들지 않는다")
    void readsUserProfileAsLoginShell() throws Exception {
        // given
        Path profile = Files.writeString(home.resolve(".bash_profile"), """
                shopt -q login_shell && PROFILE_KIND=login
                . ~/.bashrc
                """);
        Path bashrc = Files.writeString(home.resolve(".bashrc"), "MY_VALUE=from-bashrc\n");
        String before = Files.readString(profile) + Files.readString(bashrc);

        // when
        TerminalStream stream = launch(installed("app"), temp);
        awaitLastReport(temp);
        type(stream, "echo \"[$PROFILE_KIND][$MY_VALUE][$MSYSTEM][$(type -t __git_ps1)][$(type -t shopt)]\"");

        // then
        await().atMost(WAIT)
                .until(() -> out.text().matches("(?s).*\\[login]\\[from-bashrc]\\[\\w+]\\[function]\\[builtin].*"));
        assertThat(Files.readString(profile) + Files.readString(bashrc)).isEqualTo(before);
        assertThat(names(home)).containsExactlyInAnyOrder(".bash_profile", ".bashrc");
    }

    @Test
    @DisplayName("사용자가 PROMPT_COMMAND 를 덮어써도 둘 다 돌고, 사용자 훅은 직전 명령의 $? 를 본다")
    void keepsUserPromptCommand() throws Exception {
        // given
        Files.writeString(home.resolve(".bash_profile"), "PROMPT_COMMAND='echo \"UP=$?\"'\n");

        // when
        TerminalStream stream = launch(installed("app"), temp);
        awaitLastReport(temp);
        type(stream, "(exit 7)");

        // then
        await().atMost(WAIT).until(() -> out.text().contains("UP=7"));
    }

    @Test
    @DisplayName("앱 데이터 경로에 ' · 공백 · 한글이 있어도 스크립트를 읽는다")
    void unusualScriptDirectory() throws Exception {
        launch(installed("O'Neil 한글 앱"), temp);

        awaitLastReport(temp);
    }

    @Test
    @DisplayName("스크립트 파일이 없으면 통합 없이 로그인 셸로 뜨고 exit 코드를 그대로 준다")
    void missingScriptFallsBackToLoginShell() throws Exception {
        // given
        Files.writeString(home.resolve(".bash_profile"), "MY_VALUE=plain\n");

        // when
        TerminalStream stream = launch(new Integration.Installed(temp.resolve("gone")), temp);
        type(stream, "shopt -q login_shell && echo \"<$MY_VALUE>\"");

        // then
        await().atMost(WAIT).until(() -> out.text().contains("<plain>"));
        assertThat(reports()).isEmpty();
        type(stream, "exit 3");
        assertThat(stream.onExit().toCompletableFuture()).succeedsWithin(WAIT).isEqualTo(3);
    }

    private Integration installed(String name) throws IOException {
        Path directory = Files.createDirectory(temp.resolve(name));
        try (InputStream in = getClass().getResourceAsStream("/shell-integration/" + SCRIPT)) {
            assertThat(in).as("스크립트 리소스").isNotNull();
            Files.copy(in, directory.resolve(SCRIPT));
        }
        return new Integration.Installed(directory);
    }

    private TerminalStream launch(Integration integration, Path start) {
        WorkspacePath path = WorkspacePath.of(new ShellEnvironment.Windows(), start.toString())
                .value()
                .orElseThrow();
        LaunchCommand command = platform.launchCommand(gitBash, new WorkingDir.At(path), integration);
        Map<String, String> environment = new HashMap<>(command.environment());
        environment.put("HOME", home.toString());
        TerminalStream stream = new Pty4jLauncher()
                .launch(
                        new LaunchCommand(command.argv(), command.workingDirectory(), environment, command.envNames()),
                        new TerminalSize(200, 30))
                .value()
                .orElseThrow();
        opened.add(stream);
        stream.subscribe(out);
        stream.start();
        return stream;
    }

    private static void type(TerminalStream stream, String line) {
        stream.write((line + "\r").getBytes(StandardCharsets.UTF_8));
    }

    private List<String> reports() {
        List<String> paths = new ArrayList<>();
        for (CwdReport report : OscScanner.initial()
                .feed(out.text().getBytes(StandardCharsets.UTF_8))
                .reports()) {
            switch (report) {
                case CwdReport.WindowsPath windows -> paths.add(windows.path());
                case CwdReport.FileUri uri -> throw new AssertionError("OSC 7 이 나왔다: " + uri);
            }
        }
        return paths;
    }

    private void awaitLastReport(Path expected) {
        await().atMost(WAIT).untilAsserted(() -> {
            List<String> reports = reports();
            assertThat(reports).as("출력: %s", out.text()).isNotEmpty();
            assertThat(Files.isSameFile(Path.of(reports.getLast()), expected))
                    .as("%s = %s", reports.getLast(), expected)
                    .isTrue();
        });
    }

    /** {@code C:\a\b} → {@code /c/a/b}. */
    private static String msys(Path path) {
        String text = path.toString().replace('\\', '/');
        return "/" + Character.toLowerCase(text.charAt(0)) + text.substring(2);
    }

    private static List<String> names(Path directory) {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.map(p -> p.getFileName().toString()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
