package tanager.domain.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.PaneId;

/** 창의 Claude Code 가 입력을 기다리는지(#375). 일시 상태라 저장하지 않고, 셸이 끝나거나 새로 뜨면 지운다. */
class LiveSessionsAwaitingTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ShellProfile BASH = new ShellProfile(
            new ProfileId("wsl:Ubuntu"),
            "Ubuntu",
            ShellKind.BASH,
            UBUNTU,
            new LaunchTemplate("wsl.exe", List.of()),
            IntegrationMode.OSC7);
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final PaneId UNKNOWN = new PaneId("p9");

    private static TerminalSession runningAtHome() {
        return TerminalSession.start(BASH, new WorkingDir.Home())
                .value()
                .orElseThrow()
                .launched(10)
                .value()
                .orElseThrow();
    }

    private static WorkspacePath wsl(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private final LiveSessions two =
            LiveSessions.empty().launched(P1, runningAtHome()).launched(P2, runningAtHome());

    @Test
    @DisplayName("막 띄운 창은 기다리지 않는다")
    void freshPanesAreNotAwaiting() {
        assertThat(two.awaitingInput()).isEmpty();
        assertThat(two.byPane().get(P1).awaitingInput()).isFalse();
    }

    @Test
    @DisplayName("실행 중인 창을 기다림으로 표시하면 그 창만 기다린다")
    void markingAwaitingAffectsThatPaneOnly() {
        // when
        Optional<LiveSessions> next = two.awaitingInput(P1, true);

        // then
        assertThat(next).isPresent();
        assertThat(next.get().awaitingInput()).containsExactly(P1);
        assertThat(next.get().byPane().get(P1).number()).isEqualTo(1);
    }

    @Test
    @DisplayName("바뀌는 것이 없으면(이미 같은 값 · 모르는 창) 빈 값이다")
    void noChangeIsEmpty() {
        LiveSessions awaiting = two.awaitingInput(P1, true).orElseThrow();

        assertThat(awaiting.awaitingInput(P1, true)).isEmpty();
        assertThat(two.awaitingInput(P1, false)).isEmpty();
        assertThat(two.awaitingInput(UNKNOWN, true)).isEmpty();
    }

    @Test
    @DisplayName("기다림을 풀면 집합에서 빠진다")
    void clearingRemovesPane() {
        LiveSessions awaiting = two.awaitingInput(P1, true).orElseThrow();

        assertThat(awaiting.awaitingInput(P1, false).orElseThrow().awaitingInput())
                .isEqualTo(Set.of());
    }

    @Test
    @DisplayName("끝난 셸의 창은 기다림으로 표시할 수 없다")
    void exitedPaneCannotAwait() {
        LiveSessions exited = two.exited(P1, 0);

        assertThat(exited.awaitingInput(P1, true)).isEmpty();
    }

    @Test
    @DisplayName("셸이 끝나면 기다림이 풀린다")
    void exitClearsAwaiting() {
        LiveSessions awaiting = two.awaitingInput(P1, true).orElseThrow();

        assertThat(awaiting.exited(P1, 0).awaitingInput()).isEmpty();
    }

    @Test
    @DisplayName("같은 창에 셸을 다시 띄우면 기다림이 풀린다")
    void relaunchClearsAwaiting() {
        LiveSessions awaiting = two.awaitingInput(P1, true).orElseThrow();

        assertThat(awaiting.launched(P1, runningAtHome()).awaitingInput()).isEmpty();
    }

    @Test
    @DisplayName("셸이 경로를 알려도 기다림은 그대로다")
    void cwdReportKeepsAwaiting() {
        LiveSessions awaiting = two.awaitingInput(P1, true).orElseThrow();

        LiveSessions moved = awaiting.cwdReported(P1, wsl("/work")).orElseThrow();

        assertThat(moved.awaitingInput()).containsExactly(P1);
    }

    @Test
    @DisplayName("창을 닫으면 기다림도 없다")
    void removedPaneIsNotAwaiting() {
        LiveSessions awaiting = two.awaitingInput(P1, true).orElseThrow();

        assertThat(awaiting.removed(P1).awaitingInput()).isEmpty();
    }

    @Test
    @DisplayName("기다림 여부는 세션 값의 일부다 — 4 인자 생성자는 기다리지 않는 세션이다")
    void fourArgumentConstructorIsNotAwaiting() {
        LiveSession live = new LiveSession(P1, 1, runningAtHome(), Optional.empty());

        assertThat(live.awaitingInput()).isFalse();
        assertThat(live).isNotEqualTo(new LiveSession(P1, 1, live.session(), Optional.empty(), true));
    }
}
