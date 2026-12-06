package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tanager.application.port.out.HomeError;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.HostFilesContract;
import tanager.application.port.out.ShellHome;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.history.WslMount;

/** 환경의 홈 · 환경 변수(#205 · #251)와 호스트 경로. 명령 실행기는 Fake 다 — wsl.exe 를 실행하지 않는다. */
class WindowsHostFilesTest extends HostFilesContract {
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    // 홈과 환경 변수를 한 번에 읽는다 — 이름을 넘기면 빠진 이름의 줄을 가릴 수 없어 NAME=값 전체를 받아 고른다(#251)
    private static final List<String> UBUNTU_HOME_COMMAND = List.of("wsl.exe", "-d", "Ubuntu", "--exec", "printenv");

    private final WslMountRoots mounts = new WslMountRoots();

    private static CommandOutcome printed(String stdout) {
        return new CommandOutcome.Exited(0, stdout.getBytes(StandardCharsets.UTF_8));
    }

    private static WorkspacePath ubuntu(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private WindowsHostFiles filesWith(CommandRunner runner) {
        return new WindowsHostFiles(mounts, runner, "C:\\Users\\me");
    }

    @Override
    protected HostFiles hostFiles() {
        return filesWith(new FakeCommandRunner(new CommandOutcome.Exited(1, new byte[0])));
    }

    @Override
    protected ShellEnvironment unknownEnvironment() {
        return new ShellEnvironment.Wsl("NoSuchDistro");
    }

    @Test
    @DisplayName("WSL 홈은 WSL_UTF8=1 · 5초 제한으로 한 번 묻고, 끝 줄바꿈 · \\r 을 버려 기억한다")
    void wslHomeIsAskedOnceAndRemembered() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(printed("SHELL=/bin/bash\r\nHOME=/home/me\r\n"));
        WindowsHostFiles files = filesWith(runner);

        // when
        var first = files.home(UBUNTU);
        var second = files.home(UBUNTU);

        // then
        assertThat(first.value()).contains(ubuntu("/home/me"));
        assertThat(second.value()).contains(ubuntu("/home/me"));
        assertThat(runner.commands()).containsExactly(UBUNTU_HOME_COMMAND);
        assertThat(runner.envs()).containsExactly(Map.of("WSL_UTF8", "1"));
        assertThat(runner.timeouts()).containsExactly(Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("같은 배포판을 동시에 물으면 wsl.exe 는 한 번만 띄우고 뒤에 온 호출은 그 답을 같이 쓴다 — 시작 때 여러 곳이 한꺼번에 묻는다(#387)")
    void concurrentAsksShareOneRun() throws Exception {
        // given
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();
        CommandRunner runner = (command, env, timeout) -> {
            runs.incrementAndGet();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return printed("HOME=/home/me\n");
        };
        WindowsHostFiles files = filesWith(runner);
        List<Optional<WorkspacePath>> answers = Collections.synchronizedList(new ArrayList<>());
        Thread first =
                Thread.ofPlatform().start(() -> answers.add(files.home(UBUNTU).value()));
        waitUntilBlocked(first);

        // when — 앞 호출이 wsl.exe 를 기다리는 동안 또 묻는다
        Thread second =
                Thread.ofPlatform().start(() -> answers.add(files.home(UBUNTU).value()));
        waitUntilBlocked(second);
        release.countDown();
        first.join();
        second.join();

        // then
        assertThat(runs).hasValue(1);
        assertThat(answers).containsExactly(Optional.of(ubuntu("/home/me")), Optional.of(ubuntu("/home/me")));
    }

    @Test
    @DisplayName("앞 호출이 시간을 넘기면 기다린 호출도 그 실패를 같이 받는다 — 깨어나는 VM 을 줄지어 5초씩 다시 기다리지 않는다(#387)")
    void waitingAskSharesTimeout() throws Exception {
        // given
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();
        CommandRunner runner = (command, env, timeout) -> {
            runs.incrementAndGet();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new CommandOutcome.TimedOut(timeout);
        };
        WindowsHostFiles files = filesWith(runner);
        List<Optional<HomeError>> errors = Collections.synchronizedList(new ArrayList<>());
        Thread first =
                Thread.ofPlatform().start(() -> errors.add(files.home(UBUNTU).error()));
        waitUntilBlocked(first);
        Thread second =
                Thread.ofPlatform().start(() -> errors.add(files.home(UBUNTU).error()));
        waitUntilBlocked(second);

        // when
        release.countDown();
        first.join();
        second.join();

        // then
        assertThat(runs).hasValue(1);
        assertThat(errors)
                .containsExactly(
                        Optional.of(new HomeError.TimedOut(UBUNTU)), Optional.of(new HomeError.TimedOut(UBUNTU)));

        // when — 다 끝난 뒤의 호출은 실패를 기억하지 않아 다시 묻는다
        files.home(UBUNTU);

        // then
        assertThat(runs).hasValue(2);
    }

    // 스레드가 기다리는 상태(잠금 · 래치)가 될 때까지 — 시간을 재지 않고 상태를 본다
    private static void waitUntilBlocked(Thread thread) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (thread.getState() != Thread.State.WAITING && thread.getState() != Thread.State.BLOCKED) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("스레드가 기다리는 상태가 되지 않았다: " + thread.getState());
            }
            Thread.onSpinWait();
        }
    }

    @Test
    @DisplayName("배포판마다 따로 묻는다")
    void eachDistroIsAskedSeparately() {
        // given
        ScriptedCommandRunner runner = new ScriptedCommandRunner()
                .on(UBUNTU_HOME_COMMAND, printed("HOME=/home/me\n"))
                .on(List.of("wsl.exe", "-d", "Debian", "--exec", "printenv"), printed("HOME=/root\n"));
        WindowsHostFiles files = filesWith(runner);

        // when
        var ubuntuHome = files.home(UBUNTU);
        var debianHome = files.home(new ShellEnvironment.Wsl("Debian"));

        // then
        assertThat(ubuntuHome.value()).contains(ubuntu("/home/me"));
        assertThat(debianHome.value().map(WorkspacePath::path)).contains("/root");
        assertThat(runner.commands()).hasSize(2);
    }

    @Test
    @DisplayName("한글 홈은 UTF-8 로 읽는다")
    void koreanHomeIsDecodedAsUtf8() {
        // given
        WindowsHostFiles files = filesWith(new FakeCommandRunner(printed("HOME=/home/홍길동\n")));

        // when
        var home = files.home(UBUNTU);

        // then
        assertThat(home.value()).contains(ubuntu("/home/홍길동"));
    }

    @Test
    @DisplayName("5초를 넘기면 TimedOut 이고 기억하지 않아 다음 호출이 다시 묻는다")
    void timeoutIsNotRemembered() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(new CommandOutcome.TimedOut(Duration.ofSeconds(5)));
        WindowsHostFiles files = filesWith(runner);

        // when
        var first = files.home(UBUNTU);
        var second = files.home(UBUNTU);

        // then
        assertThat(first.error()).contains(new HomeError.TimedOut(UBUNTU));
        assertThat(second.error()).contains(new HomeError.TimedOut(UBUNTU));
        assertThat(runner.commands()).hasSize(2);
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(printed("HOME=relative\n"), new HomeError.Invalid(UBUNTU)),
                Arguments.of(printed(""), new HomeError.Invalid(UBUNTU)),
                Arguments.of(printed("\r\n"), new HomeError.Invalid(UBUNTU)),
                Arguments.of(printed("USER=me\n"), new HomeError.Invalid(UBUNTU)),
                Arguments.of(printed("HOME=/home/a\n/home/b\n"), new HomeError.Invalid(UBUNTU)),
                Arguments.of(printed("HOME=/home/a\nHOME=/home/b\n"), new HomeError.Invalid(UBUNTU)),
                Arguments.of(new CommandOutcome.Exited(255, new byte[0]), new HomeError.NotRunnable(UBUNTU)),
                Arguments.of(new CommandOutcome.NotStarted("wsl.exe 없음"), new HomeError.NotRunnable(UBUNTU)));
    }

    @ParameterizedTest(name = "{0} → {1}")
    @MethodSource("failures")
    @DisplayName("절대 경로가 아닌 답은 Invalid, 실행 실패 · 0 이 아닌 종료는 NotRunnable 이고 기억하지 않는다")
    void failuresAreErrorsAndNotRemembered(CommandOutcome outcome, HomeError expected) {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(outcome);
        WindowsHostFiles files = filesWith(runner);

        // when
        var first = files.home(UBUNTU);
        files.home(UBUNTU);

        // then
        assertThat(first.error()).contains(expected);
        assertThat(runner.commands()).hasSize(2);
    }

    @Test
    @DisplayName("명령줄에 넣을 수 없는 배포판 이름은 실행하지 않고 NotRunnable 이다")
    void unsafeDistroNameIsNotRun() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(printed("/home/me\n"));
        ShellEnvironment odd = new ShellEnvironment.Wsl("Ubuntu --exec rm");

        // when
        var home = filesWith(runner).home(odd);

        // then
        assertThat(home.error()).contains(new HomeError.NotRunnable(odd));
        assertThat(runner.commands()).isEmpty();
    }

    @Test
    @DisplayName("Windows 홈은 주입한 USERPROFILE 이고 명령을 실행하지 않는다")
    void windowsHomeIsUserProfile() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(printed("/home/me\n"));

        // when
        var home = filesWith(runner).home(WINDOWS);

        // then
        assertThat(home.value().map(WorkspacePath::path)).contains("C:\\Users\\me");
        assertThat(runner.commands()).isEmpty();
    }

    @Test
    @DisplayName("Windows 홈이 절대 경로가 아니면 Invalid 다")
    void relativeWindowsHomeIsInvalid() {
        // given
        WindowsHostFiles files = new WindowsHostFiles(mounts, new FakeCommandRunner(printed("")), "/home/linux-user");

        // when
        var home = files.home(WINDOWS);

        // then
        assertThat(home.error()).contains(new HomeError.Invalid(WINDOWS));
    }

    @Test
    @DisplayName("hostPath 는 명령을 실행하지 않고 지금 아는 배포판별 마운트 루트를 쓴다")
    void hostPathUsesCurrentMountRootsWithoutRunningCommands() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(printed("/home/me\n"));
        WindowsHostFiles files = filesWith(runner);
        var before = files.hostPath(ubuntu("/c/work"));

        // when
        mounts.remember("Ubuntu", new WslMount("/"));
        var after = files.hostPath(ubuntu("/c/work"));

        // then
        assertThat(before).contains(Path.of("\\\\wsl.localhost\\Ubuntu\\c\\work"));
        assertThat(after).contains(Path.of("C:\\work"));
        assertThat(runner.commands()).isEmpty();
    }

    @Test
    @DisplayName("WSL 홈과 같은 한 번의 wsl.exe 로 물은 환경 변수만 읽고, 묻지 않은 변수(비밀값 포함)는 담지 않는다(#251)")
    void wslVariablesComeFromTheSameCall() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(
                printed("HOME=/home/me\nCLAUDE_CONFIG_DIR=/data/claude\nANTHROPIC_API_KEY=S3CR3T-FAKE-1\n"));
        WindowsHostFiles files = filesWith(runner);

        // when
        var home = files.home(UBUNTU, Set.of("CLAUDE_CONFIG_DIR", "UNSET_NAME"));

        // then
        assertThat(home.value().map(ShellHome::home)).contains(ubuntu("/home/me"));
        assertThat(home.value().map(ShellHome::variables)).contains(Map.of("CLAUDE_CONFIG_DIR", "/data/claude"));
        assertThat(runner.commands()).containsExactly(UBUNTU_HOME_COMMAND);
    }

    @Test
    @DisplayName("기억한 답이 물은 이름을 모두 다뤘으면 다시 묻지 않고, 새 이름이면 한 번 더 묻는다(#251)")
    void wslVariablesAreRememberedPerAskedNames() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(printed("HOME=/home/me\nA=/a\nB=/b\n"));
        WindowsHostFiles files = filesWith(runner);

        // when
        files.home(UBUNTU, Set.of("A", "MISSING"));
        var again = files.home(UBUNTU, Set.of("MISSING"));
        var homeOnly = files.home(UBUNTU);
        var wider = files.home(UBUNTU, Set.of("A", "B"));

        // then
        assertThat(again.value().map(ShellHome::variables)).contains(Map.of());
        assertThat(homeOnly.value()).contains(ubuntu("/home/me"));
        assertThat(wider.value().map(ShellHome::variables)).contains(Map.of("A", "/a", "B", "/b"));
        assertThat(runner.commands()).hasSize(2);
    }

    @Test
    @DisplayName("두 번 나온 변수(값 안의 줄바꿈으로 꾸민 줄 등)는 믿지 않고 빼며, 값 안의 줄바꿈은 값에 남는다(#251)")
    void ambiguousVariablesAreDropped() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(
                printed("HOME=/home/me\nX=a\nCLAUDE_CONFIG_DIR=/evil\nCLAUDE_CONFIG_DIR=/real\nMULTI=one\ntwo\n"));
        WindowsHostFiles files = filesWith(runner);

        // when
        var home = files.home(UBUNTU, Set.of("CLAUDE_CONFIG_DIR", "MULTI"));

        // then
        assertThat(home.value().map(ShellHome::variables)).contains(Map.of("MULTI", "one\ntwo"));
    }

    @Test
    @DisplayName("Windows 환경 변수는 주입한 프로세스 환경에서 읽고 명령을 실행하지 않는다(#251)")
    void windowsVariablesFromProcessEnvironment() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(printed("HOME=/home/me\n"));
        WindowsHostFiles files = new WindowsHostFiles(
                mounts,
                runner,
                "C:\\Users\\me",
                name -> name.equals("CLAUDE_CONFIG_DIR") ? Optional.of("D:\\cfg\\claude") : Optional.empty());

        // when
        var home = files.home(WINDOWS, Set.of("CLAUDE_CONFIG_DIR", "OTHER"));

        // then
        assertThat(home.value().map(ShellHome::variables)).contains(Map.of("CLAUDE_CONFIG_DIR", "D:\\cfg\\claude"));
        assertThat(runner.commands()).isEmpty();
    }

    static Stream<Arguments> hostPathsBack() {
        return Stream.of(
                Arguments.of("C:\\Users\\me\\작업 폴더\\a.txt", Optional.of("C:\\Users\\me\\작업 폴더\\a.txt")),
                // WSL 안의 파일도 Windows 가 준 UNC 그대로 — 셸 환경으로 바꾸는 일은 PathTranslation 의 몫이다
                Arguments.of(
                        "\\\\wsl.localhost\\Ubuntu\\home\\me\\x.txt",
                        Optional.of("\\\\wsl.localhost\\Ubuntu\\home\\me\\x.txt")),
                Arguments.of("relative.txt", Optional.empty()));
    }

    @ParameterizedTest(name = "{0} → {1}")
    @MethodSource("hostPathsBack")
    @DisplayName("탐색기가 준 호스트 경로는 Windows 환경의 작업 경로다(#384) — 절대 경로가 아니면 비어 있다")
    void workspacePathOfHostPath(String host, Optional<String> expected) {
        // when
        Optional<WorkspacePath> path = hostFiles().workspacePath(Path.of(host));

        // then
        assertThat(path)
                .isEqualTo(expected.map(
                        raw -> WorkspacePath.of(WINDOWS, raw).value().orElseThrow()));
    }
}
