package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.HomeError;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.QueuedUiDispatcher;
import tanager.application.port.out.ScriptedArtifactSource;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ToolkitConfig;
import tanager.application.state.FakeClock;
import tanager.application.state.ManualExecutor;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ProviderId;

/** 산출물 조회의 부분 보고 · 취소 · 설정(FR-TK-12, #330). */
class ArtifactQueryServiceTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final ConversationScope WORK = ConversationScope.of(path("/home/user/work"));
    private static final ArtifactPart ONE = new ArtifactPart.OlderConversations(1);
    private static final ArtifactPart TWO = new ArtifactPart.OlderConversations(2);

    private final ManualExecutor io = new ManualExecutor();
    private final QueuedUiDispatcher ui = new QueuedUiDispatcher();
    private final FakeClock clock = new FakeClock(Instant.parse("2026-12-02T00:00:00Z"));
    private final FakeHostFiles hostFiles =
            new FakeHostFiles().withHome(UBUNTU, path("/home/user")).withVariable(UBUNTU, "TOOL_DIR", "/data");
    private final ScriptedArtifactSource claude = new ScriptedArtifactSource(new ProviderId("claude-code"));
    private final ScriptedArtifactSource other = new ScriptedArtifactSource(new ProviderId("other"));
    private final List<ArtifactReport> reports = new ArrayList<>();
    private ToolkitConfig config = ToolkitConfig.defaults();
    private final ArtifactQueryService service =
            new ArtifactQueryService(List.of(claude, other), hostFiles, () -> config, io, clock, ui);

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private void settle() {
        io.runAll();
        ui.runAll();
    }

    @Test
    @DisplayName("설정이 고른 공급자를 차례로 읽고, 마지막에 다 읽었다고 알린다 — 홈 · 환경 변수를 같이 준다")
    void readsChosenSourcesThenCompletes() {
        // given
        claude.onScan((scope, sink) -> sink.found(ONE));
        other.onScan((scope, sink) -> sink.found(TWO));

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast()).isEqualTo(new ArtifactReport(WORK, List.of(ONE, TWO), true));
        ProviderQuery query = claude.queries().getFirst();
        assertThat(query.home()).isEqualTo(path("/home/user"));
        assertThat(query.variables()).isEqualTo(Map.of("TOOL_DIR", "/data"));

        // when
        config = new ToolkitConfig(List.of("other"), true);
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast().parts()).containsExactly(TWO);
    }

    @Test
    @DisplayName("찾는 대로 보고하되 간격을 둔다 — 화면을 조각마다 다시 그리지 않게")
    void throttlesPartialReports() {
        // given
        claude.onScan((scope, sink) -> {
            sink.found(ONE);
            sink.found(TWO);
            clock.advance(ArtifactQueryService.REPORT_GAP);
            sink.found(ONE);
        });

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports)
                .containsExactly(
                        new ArtifactReport(WORK, List.of(ONE), false),
                        new ArtifactReport(WORK, List.of(ONE, TWO, ONE), false),
                        new ArtifactReport(WORK, List.of(ONE, TWO, ONE), true));
    }

    @Test
    @DisplayName("구독을 끊으면 읽는 쪽이 취소를 보고, 이미 UI 로 보낸 보고도 부르지 않는다")
    void cancelStopsScanAndReports() {
        // given
        List<Boolean> cancelled = new ArrayList<>();
        Subscription[] subscription = new Subscription[1];
        claude.onScan((scope, sink) -> {
            cancelled.add(sink.cancelled());
            sink.found(ONE);
            subscription[0].cancel();
            cancelled.add(sink.cancelled());
            sink.found(TWO);
        });

        // when
        subscription[0] = service.query(WORK, reports::add);
        settle();

        // then
        assertThat(cancelled).containsExactly(false, true);
        assertThat(other.queries()).isEmpty();
        assertThat(reports).isEmpty();
    }

    @Test
    @DisplayName("홈을 모르거나 공급자가 예외를 던져도 다 읽었다고 알린다 — 화면이 읽는 중으로 남지 않게")
    void completesOnFailure() {
        // given
        claude.onScan((scope, sink) -> {
            throw new IllegalStateException("synthetic");
        });
        other.onScan((scope, sink) -> sink.found(TWO));

        // when
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast()).isEqualTo(new ArtifactReport(WORK, List.of(TWO), true));

        // when
        hostFiles.withHomeError(new HomeError.TimedOut(UBUNTU));
        clock.advance(Duration.ofMinutes(1));
        service.query(WORK, reports::add);
        settle();

        // then
        assertThat(reports.getLast()).isEqualTo(new ArtifactReport(WORK, List.of(), true));
    }
}
