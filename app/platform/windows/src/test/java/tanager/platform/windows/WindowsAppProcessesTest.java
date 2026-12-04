package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.shared.PaneId;

/** 프로세스가 이 앱의 창에서 도는지(#322). */
class WindowsAppProcessesTest {
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final String PROC = "\\\\wsl.localhost\\Ubuntu\\proc\\1497";
    // 이름에 공백 · 괄호가 있어도 22번째 값(시작 틱)은 33394 다
    private static final String STAT =
            "1497 (my (odd) claude) S 1460 1497 1460 34816 1497 4194304 1 2 3 4 5 6 7 8 20 0 23 0 33394 5933 1 2\n";
    private static final Instant STARTED = Instant.parse("2026-12-01T00:00:00.500Z");
    private static final long SELF = 10;

    private final FakeWindowsFiles files = new FakeWindowsFiles();
    private final Map<Long, ProcessTable.Entry> table = new HashMap<>();
    private final WindowsAppProcesses processes =
            new WindowsAppProcesses(files, pid -> Optional.ofNullable(table.get(pid)), SELF);

    private static String fileTime(Instant at) {
        return Long.toString(at.toEpochMilli() * 10_000 + 116_444_736_000_000_000L + 1234);
    }

    private void process(long pid, long parent) {
        table.put(pid, new ProcessTable.Entry(Optional.of(STARTED), Optional.of(parent)));
    }

    @Test
    @DisplayName("WSL: 시작 틱이 같고 환경에 TANAGER_RC 가 있으면 이 앱의 창에서 도는 프로세스다")
    void wslWithMarker() {
        // given
        files.text(PROC + "\\stat", Optional.of(STAT));
        files.entry(PROC + "\\environ", "TANAGER_RC=");

        // when / then: 환경은 글자로 읽지 않는다
        assertThat(processes.runsInPane(UBUNTU, 1497, "33394")).isTrue();
        assertThat(files.read()).containsExactly(PROC + "\\stat");
    }

    @Test
    @DisplayName("WSL: 다른 터미널에서 띄운 프로세스(TANAGER_RC 없음)는 아니다")
    void wslWithoutMarker() {
        // given
        files.text(PROC + "\\stat", Optional.of(STAT));

        // when / then
        assertThat(processes.runsInPane(UBUNTU, 1497, "33394")).isFalse();
    }

    @Test
    @DisplayName("WSL: 끝난 프로세스 · pid 가 다시 쓰인 프로세스 · 읽을 수 없는 프로세스는 아니다 — 기록 파일이 남아 있어도")
    void wslStaleRecord() {
        // given
        files.entry(PROC + "\\environ", "TANAGER_RC=");

        // when / then
        assertThat(processes.runsInPane(UBUNTU, 1497, "33394")).as("끝남").isFalse();
        files.text(PROC + "\\stat", Optional.of(STAT));
        assertThat(processes.runsInPane(UBUNTU, 1497, "99999")).as("다른 프로세스").isFalse();
        files.text(PROC + "\\stat", Optional.empty());
        assertThat(processes.runsInPane(UBUNTU, 1497, "33394")).as("읽지 못함").isFalse();
    }

    @Test
    @DisplayName("Windows: 조상에 이 앱이 있고 시작 시각이 같으면 이 앱의 창에서 도는 프로세스다")
    void windowsDescendant() {
        // given 앱(10) → cmd(20) → claude(30)
        process(20, SELF);
        process(30, 20);

        // when / then
        assertThat(processes.runsInPane(WINDOWS, 30, fileTime(STARTED))).isTrue();
    }

    @Test
    @DisplayName("Windows: 다른 터미널의 프로세스 · 시작 시각이 다르거나 알 수 없는 기록 · 부모 고리는 아니다")
    void windowsOthers() {
        // given
        process(20, 21);
        process(21, 20);
        process(30, SELF);

        // when / then
        assertThat(processes.runsInPane(WINDOWS, 20, fileTime(STARTED)))
                .as("고리")
                .isFalse();
        assertThat(processes.runsInPane(WINDOWS, 30, fileTime(STARTED.plusSeconds(60))))
                .as("pid 재사용")
                .isFalse();
        assertThat(processes.runsInPane(WINDOWS, 30, "?")).as("모르는 형식").isFalse();
        assertThat(processes.runsInPane(WINDOWS, 99, fileTime(STARTED)))
                .as("끝난 프로세스")
                .isFalse();
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("실제 Windows: 이 JVM 이 띄운 cmd 의 자식은 이 앱의 프로세스이고 JVM 을 띄운 부모는 아니다")
    void realWindowsProcesses() throws IOException {
        // given
        Process cmd = new ProcessBuilder("cmd.exe", "/c", "pause").start();
        try {
            WindowsAppProcesses real = WindowsAppProcesses.system();
            ProcessHandle parent = ProcessHandle.current().parent().orElseThrow();

            // when / then
            assertThat(real.runsInPane(
                            WINDOWS,
                            cmd.pid(),
                            fileTime(cmd.info().startInstant().orElseThrow())))
                    .isTrue();
            assertThat(parent.info()
                            .startInstant()
                            .map(at -> real.runsInPane(WINDOWS, parent.pid(), fileTime(at)))
                            .orElse(false))
                    .isFalse();
        } finally {
            cmd.descendants().forEach(ProcessHandle::destroyForcibly);
            cmd.destroyForcibly();
        }
    }

    // ---- 어느 창(#386) ----

    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");

    @Test
    @DisplayName("Windows: 부모 사슬에서 처음 만나는 창 셸이 그 프로세스의 창이다(#386)")
    void windowsPaneOfAncestorShell() {
        // given 앱(10) → powershell p1(20) → cmd(25) → claude(30), 앱(10) → cmd p2(40)
        process(20, SELF);
        process(25, 20);
        process(30, 25);
        process(40, SELF);

        // when / then
        assertThat(processes.paneOf(WINDOWS, 30, fileTime(STARTED), Map.of(P1, 20L, P2, 40L)))
                .contains(P1);
    }

    @Test
    @DisplayName("Windows: 창 셸 밑이 아니거나 · 다른 프로세스(시작 시각) · 창 셸이 없으면 모른다(#386)")
    void windowsPaneUnknown() {
        // given 앱(10) → 다른 셸(50) → claude(30)
        process(50, SELF);
        process(30, 50);

        // when / then
        assertThat(processes.paneOf(WINDOWS, 30, fileTime(STARTED), Map.of(P1, 20L)))
                .isEmpty();
        assertThat(processes.paneOf(WINDOWS, 30, fileTime(STARTED.plusSeconds(60)), Map.of(P1, 50L)))
                .isEmpty();
        assertThat(processes.paneOf(WINDOWS, 30, fileTime(STARTED), Map.of())).isEmpty();
    }

    @Test
    @DisplayName("WSL: 시작 틱이 같고 environ 에 이 앱 · 그 창의 TANAGER_PANE 이 정확히 있으면 그 창이다(#386)")
    void wslPaneOfMarker() {
        // given
        files.text(PROC + "\\stat", Optional.of(STAT));
        files.wholeEntry(PROC + "\\environ", "TANAGER_PANE=" + WindowsAppProcesses.paneToken(SELF, P2));

        // when / then
        assertThat(processes.paneOf(UBUNTU, 1497, "33394", Map.of(P1, 100L, P2, 200L)))
                .contains(P2);
        assertThat(processes.paneOf(UBUNTU, 1497, "99999", Map.of(P1, 100L, P2, 200L)))
                .as("pid 가 다시 쓰임")
                .isEmpty();
    }

    @Test
    @DisplayName("WSL: 다른 Tanager 인스턴스 · 이전 실행의 창 표시는 그 창이 아니다(#386)")
    void wslOtherInstanceMarker() {
        // given
        files.text(PROC + "\\stat", Optional.of(STAT));
        files.wholeEntry(PROC + "\\environ", "TANAGER_PANE=" + WindowsAppProcesses.paneToken(SELF + 1, P1));

        // when / then
        assertThat(processes.paneOf(UBUNTU, 1497, "33394", Map.of(P1, 100L))).isEmpty();
    }

    @Test
    @DisplayName("살아 있는지: 시작 시각이 같은 그 프로세스면 어느 앱에서 띄웠든 살아 있다 — 끝났거나 pid 가 다시 쓰였으면 아니다(#386)")
    void aliveAnywhere() {
        // given: 다른 앱(99) 밑의 claude(30), WSL 의 1497
        process(30, 99);
        files.text(PROC + "\\stat", Optional.of(STAT));

        // when / then
        assertThat(processes.isAlive(WINDOWS, 30, fileTime(STARTED))).isTrue();
        assertThat(processes.isAlive(WINDOWS, 30, fileTime(STARTED.plusSeconds(60))))
                .isFalse();
        assertThat(processes.isAlive(WINDOWS, 31, fileTime(STARTED))).isFalse();
        assertThat(processes.isAlive(UBUNTU, 1497, "33394")).isTrue();
        assertThat(processes.isAlive(UBUNTU, 1497, "99999")).isFalse();
    }
}
