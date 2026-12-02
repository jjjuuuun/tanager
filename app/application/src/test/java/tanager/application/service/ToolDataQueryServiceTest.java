package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ToolDataReport;
import tanager.application.port.out.FakeHostFiles;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.QueuedUiDispatcher;
import tanager.application.port.out.ScanSink;
import tanager.application.port.out.ToolDataSource;
import tanager.application.state.AppState;
import tanager.application.state.FakeClock;
import tanager.application.state.ManualExecutor;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.ToolDataPart;

/** AI 도구 데이터 조회(FR-TK-13, #330). */
class ToolDataQueryServiceTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");

    private final ManualExecutor actorExecutor = new ManualExecutor();
    private final ManualExecutor io = new ManualExecutor();
    private final QueuedUiDispatcher ui = new QueuedUiDispatcher();
    private final FakeHostFiles hostFiles = new FakeHostFiles()
            .withHome(WIN, path(WIN, "C:\\Users\\user"))
            .withHome(UBUNTU, path(UBUNTU, "/home/user"));
    private final StateActor actor =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), actorExecutor);
    private final List<ToolDataReport> reports = new ArrayList<>();

    private static WorkspacePath path(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    /** 홈을 크기 하나로 돌려준다. */
    private static final class HomeSource implements ToolDataSource {
        private final boolean broken;

        HomeSource(boolean broken) {
            this.broken = broken;
        }

        @Override
        public ProviderId id() {
            return new ProviderId(broken ? "broken" : "claude-code");
        }

        @Override
        public boolean supports(ShellEnvironment env) {
            return true;
        }

        @Override
        public void scan(ProviderQuery query, ScanSink<ToolDataPart> sink) {
            if (broken) {
                throw new IllegalStateException("synthetic");
            }
            sink.found(part(query.home()));
        }
    }

    private static ToolDataPart part(WorkspacePath home) {
        return new ToolDataPart(
                ToolDataPart.Kind.INTERNAL,
                "sessions",
                Optional.empty(),
                Optional.empty(),
                new StoredItem(home, 1, 1, false, Optional.empty()));
    }

    private ToolDataQueryService service() {
        actor.submit(current -> new Transition<>(current.withEnvironments(List.of(WIN, UBUNTU)), List.of(), true));
        actorExecutor.runAll();
        return new ToolDataQueryService(
                actor, List.of(new HomeSource(true), new HomeSource(false)), hostFiles, io, FakeClock.atEpoch(), ui);
    }

    @Test
    @DisplayName("Windows 홈은 늘 재고 실행 중 세션이 없는 WSL 은 깨우지 않는다. 공급자 하나가 예외를 던져도 나머지를 재고 끝났다고 알린다")
    void readsAwakeEnvironments() {
        // when
        service().query(reports::add);
        io.runAll();
        ui.runAll();

        // then
        assertThat(hostFiles.homeRequests()).containsOnly(WIN);
        assertThat(reports.getLast())
                .isEqualTo(new ToolDataReport(
                        List.of(new ToolDataReport.Entry(WIN, part(path(WIN, "C:\\Users\\user")))), true));
    }

    @Test
    @DisplayName("구독을 끊으면 재지도 보고하지도 않는다")
    void cancelled() {
        // when
        service().query(reports::add).cancel();
        io.runAll();
        ui.runAll();

        // then
        assertThat(hostFiles.homeRequests()).isEmpty();
        assertThat(reports).isEmpty();
    }
}
