package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ProbeError;
import tanager.application.state.FakeClock;
import tanager.domain.history.OsFamily;
import tanager.domain.history.PathTranslator;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.history.WslMount;
import tanager.domain.monitor.DiskUsage;
import tanager.domain.monitor.HostUsage;
import tanager.domain.monitor.Usage;
import tanager.domain.monitor.WslUsage;

/** Windows 리소스 수집기 — 디스크 루트 결정과 wsl.exe 호출(FR-MON-01 · 02, #187). */
class WindowsResourceProbeTest {
    private static final Usage HALF = new Usage(50, 100);
    private static final HostUsage HOST = new HostUsage(0.2, 8, HALF);
    private static final Duration ONE_SECOND = Duration.ofSeconds(1);

    private final List<String> diskRoots = new ArrayList<>();
    private final FakeClock clock = FakeClock.atEpoch();

    private WindowsResourceProbe probe(CommandRunner runner) {
        return probe(runner, "C:\\");
    }

    private WindowsResourceProbe probe(CommandRunner runner, String systemRoot) {
        return new WindowsResourceProbe(
                () -> HOST,
                root -> {
                    diskRoots.add(root);
                    return Optional.of(HALF);
                },
                runner,
                (from, to) -> PathTranslator.translate(from, to, WslMount.DEFAULT),
                systemRoot,
                clock);
    }

    private static WorkspacePath path(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    private static CommandOutcome exited(String stdout) {
        return new CommandOutcome.Exited(0, stdout.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("host() 는 주입한 호스트 표본을 돌려준다")
    void host() {
        assertThat(probe(new FakeCommandRunner(exited(""))).host()).isEqualTo(HOST);
    }

    @Test
    @DisplayName("호스트 OS 계열은 WINDOWS 다 — 상태줄 [Windows] 태그(#290)")
    void hostFamily() {
        assertThat(probe(new FakeCommandRunner(exited(""))).hostFamily()).isEqualTo(OsFamily.WINDOWS);
    }

    @Test
    @DisplayName("Windows cwd 는 그 드라이브 루트로 잰다")
    void windowsDrive() {
        // when
        Optional<DiskUsage> disk = probe(new FakeCommandRunner(exited("")))
                .disk(Optional.of(path(new ShellEnvironment.Windows(), "c:\\work\\x")));

        // then
        assertThat(disk).contains(new DiskUsage("C:\\", HALF));
        assertThat(diskRoots).containsExactly("C:\\");
    }

    @Test
    @DisplayName("WSL cwd /mnt/d/x 는 D:\\ 로 잰다")
    void wslMountedDrive() {
        // when
        Optional<DiskUsage> disk = probe(new FakeCommandRunner(exited("")))
                .disk(Optional.of(path(new ShellEnvironment.Wsl("Ubuntu"), "/mnt/d/x")));

        // then
        assertThat(disk).contains(new DiskUsage("D:\\", HALF));
    }

    @Test
    @DisplayName("WSL 리눅스 쪽 경로 · UNC 경로 · 경로 없음은 시스템 드라이브로 잰다 — UNC(네트워크 공유)는 막힐 수 있어 재지 않는다(#290)")
    void otherwiseSystemDrive() {
        // given
        WindowsResourceProbe probe = probe(new FakeCommandRunner(exited("")), "E:\\");
        DiskUsage system = new DiskUsage("E:\\", HALF);

        // then
        assertThat(probe.disk(Optional.of(path(new ShellEnvironment.Wsl("Ubuntu"), "/home/u"))))
                .contains(system);
        assertThat(probe.disk(Optional.of(path(new ShellEnvironment.Windows(), "\\\\server\\share\\x"))))
                .contains(system);
        assertThat(probe.disk(Optional.empty())).contains(system);
        assertThat(diskRoots).containsExactly("E:\\", "E:\\", "E:\\");
    }

    @Test
    @DisplayName("시스템 드라이브는 %SystemDrive% 의 드라이브 문자 루트이고, 없거나 드라이브 문자가 아니면 C:\\ 다")
    void systemRootFromEnvironment() {
        assertThat(WindowsResourceProbe.systemRoot(Optional.of("D:"))).isEqualTo("D:\\");
        assertThat(WindowsResourceProbe.systemRoot(Optional.of("d:\\"))).isEqualTo("D:\\");
        assertThat(WindowsResourceProbe.systemRoot(Optional.empty())).isEqualTo("C:\\");
        assertThat(WindowsResourceProbe.systemRoot(Optional.of("\\\\server\\share")))
                .isEqualTo("C:\\");
        assertThat(WindowsResourceProbe.systemRoot(Optional.of(""))).isEqualTo("C:\\");
    }

    @Test
    @DisplayName("wsl() 은 로그인 셸을 거치지 않고(--exec) stat 첫 줄 · meminfo · C 로캘 df 를 한 번에 읽고 WSL_UTF8=1 을 준다. 첫 표본은 CPU 가 없다")
    void wslCommand() {
        // given
        FakeCommandRunner runner =
                new FakeCommandRunner(exited(MeminfoParserTest.fixture("wsl-ubuntu-24.04-stat.txt")));

        // when
        var result = probe(runner).wsl("Ubuntu-24.04", ONE_SECOND);

        // then
        assertThat(runner.commands())
                .containsExactly(List.of(
                        "wsl.exe",
                        "-d",
                        "Ubuntu-24.04",
                        "--exec",
                        "sh",
                        "-c",
                        "head -n 1 /proc/stat; cat /proc/meminfo; LC_ALL=C df -kP /"));
        assertThat(runner.envs()).containsExactly(Map.of("WSL_UTF8", "1"));
        assertThat(runner.timeouts()).containsExactly(ONE_SECOND);
        assertThat(result.value())
                .contains(new WslUsage(
                        "Ubuntu-24.04",
                        new Usage((11216076L - 2578028L) * 1024, 11216076L * 1024),
                        new Usage(134125748L * 1024, 1055762868L * 1024)));
    }

    private static String stat(long user, long idle) {
        return "cpu  " + user + " 0 0 " + idle + " 0 0 0 0 0 0\n" + MeminfoParserTest.fixture("wsl-ubuntu-24.04.txt");
    }

    @Test
    @DisplayName("WSL CPU 는 앞 표본과의 틱 차이다 — wsl.exe 는 표본마다 한 번이다(#295)")
    void wslCpuFromTickDifference() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(exited(stat(100, 900)), exited(stat(400, 1_600)));
        WindowsResourceProbe probe = probe(runner);

        // when
        var first = probe.wsl("Ubuntu", ONE_SECOND);
        var second = probe.wsl("Ubuntu", ONE_SECOND);

        // then: 1000 틱 중 300 틱 일함
        assertThat(first.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).isEmpty());
        assertThat(second.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).contains(0.3));
        assertThat(runner.commands()).hasSize(2);
    }

    @Test
    @DisplayName("/proc/stat 은 VM 전체 값이라 배포판이 바뀌어도 VM 하나의 앞 표본과 비교한다")
    void wslCpuPerVm() {
        // given
        FakeCommandRunner runner =
                new FakeCommandRunner(exited(stat(100, 900)), exited(stat(400, 1_600)), exited(stat(500, 1_700)));
        WindowsResourceProbe probe = probe(runner);

        // when
        probe.wsl("Ubuntu", ONE_SECOND);
        var debian = probe.wsl("Debian", ONE_SECOND);
        var ubuntu = probe.wsl("Ubuntu", ONE_SECOND);

        // then: Debian 은 (100,900) → (400,1600): 1000 틱 중 300, Ubuntu 는 (400,1600) → (500,1700): 200 틱 중 100
        assertThat(debian.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).contains(0.3));
        assertThat(ubuntu.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).contains(0.5));
    }

    @Test
    @DisplayName("앞 표본이 30초보다 오래됐으면 버리고 CPU 를 비운다 — 다음 표본부터 다시 잰다. 30초까지는 쓴다")
    void wslCpuDropsStaleTicks() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(
                exited(stat(100, 900)), exited(stat(400, 1_600)), exited(stat(500, 1_700)), exited(stat(600, 1_800)));
        WindowsResourceProbe probe = probe(runner);
        probe.wsl("Ubuntu", ONE_SECOND);

        // when
        clock.advance(Duration.ofSeconds(31));
        var stale = probe.wsl("Ubuntu", ONE_SECOND);
        clock.advance(Duration.ofSeconds(30));
        var limit = probe.wsl("Ubuntu", ONE_SECOND);
        clock.advance(Duration.ofSeconds(5));
        var fresh = probe.wsl("Ubuntu", ONE_SECOND);

        // then
        assertThat(stale.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).isEmpty());
        assertThat(limit.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).contains(0.5));
        assertThat(fresh.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).contains(0.5));
    }

    @Test
    @DisplayName("stat 을 못 읽었거나 틱이 줄었으면(VM 재시작) CPU 만 비고 메모리 · 디스크는 있다")
    void wslCpuUnknown() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(
                exited(stat(100, 900)),
                exited(MeminfoParserTest.fixture("wsl-ubuntu-24.04.txt")),
                exited(stat(400, 1_600)),
                exited(stat(10, 20)));
        WindowsResourceProbe probe = probe(runner);

        // when
        probe.wsl("Ubuntu", ONE_SECOND);
        var noStat = probe.wsl("Ubuntu", ONE_SECOND);
        var afterGap = probe.wsl("Ubuntu", ONE_SECOND);
        var restarted = probe.wsl("Ubuntu", ONE_SECOND);

        // then: stat 이 빠지면 다음은 다시 첫 표본이다
        assertThat(noStat.value()).hasValueSatisfying(w -> {
            assertThat(w.cpuLoad()).isEmpty();
            assertThat(w.vmMemory().total()).isPositive();
        });
        assertThat(afterGap.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).isEmpty());
        assertThat(restarted.value())
                .hasValueSatisfying(w -> assertThat(w.cpuLoad()).isEmpty());
    }

    @Test
    @DisplayName("시간 초과면 TimedOut, 띄우지 못했거나 0 이 아닌 코드면 Failed, 출력이 모자라면 Unreadable 이다")
    void wslFailures() {
        assertThat(probe(new FakeCommandRunner(new CommandOutcome.TimedOut(ONE_SECOND)))
                        .wsl("Ubuntu", ONE_SECOND)
                        .error())
                .contains(new ProbeError.TimedOut(ONE_SECOND));
        assertThat(probe(new FakeCommandRunner(new CommandOutcome.NotStarted("없음")))
                        .wsl("Ubuntu", ONE_SECOND)
                        .error())
                .containsInstanceOf(ProbeError.Failed.class);
        assertThat(probe(new FakeCommandRunner(new CommandOutcome.Exited(1, new byte[0])))
                        .wsl("Ubuntu", ONE_SECOND)
                        .error())
                .containsInstanceOf(ProbeError.Failed.class);
        assertThat(probe(new FakeCommandRunner(exited("MemTotal: 10 kB\nMemAvailable: 5 kB\n")))
                        .wsl("Ubuntu", ONE_SECOND)
                        .error())
                .containsInstanceOf(ProbeError.Unreadable.class);
    }

    @Test
    @DisplayName("배포판 이름에 공백 · 따옴표 · 제어 문자가 있으면 wsl.exe 를 부르지 않는다(인자 주입 방지)")
    void rejectsUnsafeDistroName() {
        // given
        FakeCommandRunner runner = new FakeCommandRunner(exited(""));

        // when
        var spaced = probe(runner).wsl("Ubuntu --exec rm", ONE_SECOND);
        var quoted = probe(runner).wsl("Ubu\"ntu", ONE_SECOND);

        // then
        assertThat(spaced.error()).containsInstanceOf(ProbeError.Failed.class);
        assertThat(quoted.error()).containsInstanceOf(ProbeError.Failed.class);
        assertThat(runner.commands()).isEmpty();
    }
}
