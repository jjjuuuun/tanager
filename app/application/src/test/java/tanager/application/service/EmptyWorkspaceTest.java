package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.OpenError;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.InMemoryConfigRepository;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.OpenPlacement;
import tanager.application.state.AppState;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.PathTranslator;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.history.WslMount;
import tanager.domain.layout.Direction;
import tanager.domain.layout.LayoutError;
import tanager.domain.layout.LayoutNode;
import tanager.domain.layout.Orientation;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.TerminalSession;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.shared.TabId;
import tanager.domain.workspace.PaneSpec;
import tanager.domain.workspace.TabError;
import tanager.domain.workspace.Workspace;
import tanager.domain.workspace.WorkspaceSnapshot;

/**
 * 마지막 창을 닫아도 앱은 켜진 채 빈 화면이다(#291). 작업 공간은 닫은 창을 그대로 들고(탭 ≥1 불변식 · 다음 시작 복원) 상태가 그 창을 "비운 자리"로
 * 기억한다. 새 창이 생기면 비운 자리를 빼고, 창 · 탭 조작은 아무것도 바꾸지 않는다.
 */
class EmptyWorkspaceTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellProfile CMD = new ShellProfile(
            new ProfileId("cmd"),
            "cmd",
            ShellKind.CMD,
            WIN,
            new LaunchTemplate("cmd.exe", List.of()),
            IntegrationMode.NONE);
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final PaneId P3 = new PaneId("p3");
    private static final TabId T1 = new TabId("t1");
    private static final TabId T2 = new TabId("t2");
    private static final WorkspacePath A =
            WorkspacePath.of(WIN, "C:\\a").value().orElseThrow();
    private static final WorkspacePath B =
            WorkspacePath.of(WIN, "C:\\b").value().orElseThrow();

    private final InMemoryConfigRepository config = new InMemoryConfigRepository();
    private final StateActor state =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), Runnable::run);
    private final List<AppEvent> events = new ArrayList<>();
    private final PaneManager panes = new PaneManager(
            () -> List.of(CMD), config, (from, to) -> PathTranslator.translate(from, to, WslMount.DEFAULT), state);

    EmptyWorkspaceTest() {
        state.subscribe(events::add);
    }

    private void configure(OpenPlacement placement) {
        config.willLoad(Result.ok(new LoadedConfig(new AppConfig(Optional.empty(), Map.of(), placement), List.of())));
    }

    private static <T, E> T ok(CompletionStage<Result<T, E>> stage) {
        Result<T, E> result = stage.toCompletableFuture().join();
        return result.value().orElseThrow(() -> new AssertionError("오류: " + result.error()));
    }

    private static <T, E> E err(CompletionStage<Result<T, E>> stage) {
        return stage.toCompletableFuture().join().error().orElseThrow();
    }

    private AppState current() {
        return state.snapshot();
    }

    // p1 에 cmd 가 떠 있고 셸이 B 로 옮겼다고 알렸다
    private void runningIn(PaneId pane, WorkspacePath cwd) {
        TerminalSession running = TerminalSession.start(CMD, new WorkingDir.At(A))
                .value()
                .orElseThrow()
                .launched(42)
                .value()
                .orElseThrow();
        state.submit(current -> new Transition<>(
                        current.withSessions(current.sessions()
                                .launched(pane, running)
                                .cwdReported(pane, cwd)
                                .orElseThrow()),
                        List.of(),
                        true))
                .toCompletableFuture()
                .join();
    }

    // 마지막 창 p1 을 닫아 빈 화면으로
    private void emptied() {
        err(panes.close(P1));
        events.clear();
    }

    @Test
    @DisplayName("마지막 창을 닫으면 LastPane · LastPaneClosed 이고, 작업 공간은 p1 을 그대로 든 채 p1 이 비운 자리가 된다")
    void closingLastPaneEmpties() {
        // when
        LayoutError error = err(panes.close(P1));

        // then
        assertThat(error).isEqualTo(new LayoutError.LastPane(P1));
        assertThat(events).containsExactly(new AppEvent.LastPaneClosed());
        assertThat(current().vacated()).contains(P1);
        assertThat(current().workspace()).isEqualTo(Workspace.initial());
    }

    @Test
    @DisplayName("셸이 뜬 마지막 창을 닫으면 세션이 빠지고(SessionsChanged), 명세에 그 셸과 마지막 경로를 남겨 저장 값이 닫기 전과 같다")
    void closingLastPaneKeepsShellAndPathForNextStart() {
        // given
        runningIn(P1, B);
        WorkspaceSnapshot before = WorkspaceSnapshot.capture(
                current().workspace(), current().sessions(), current().window());
        events.clear();

        // when
        err(panes.close(P1));

        // then
        assertThat(current().sessions().byPane()).doesNotContainKey(P1);
        assertThat(current().workspace().spec(P1)).contains(new PaneSpec(P1, Optional.of(CMD.id()), Optional.of(B)));
        assertThat(WorkspaceSnapshot.capture(
                        current().workspace(), current().sessions(), current().window()))
                .isEqualTo(before);
        assertThat(events)
                .containsExactly(
                        new AppEvent.LastPaneClosed(),
                        new AppEvent.SessionsChanged(current().sessions()));
    }

    @Test
    @DisplayName("claude 가 돌던 마지막 창을 닫으면 그 창의 대화를 지운다 — 다음 시작 때 이어 열지 않는다(#386)")
    void closingLastPaneDropsItsConversation() {
        // given: p1 에서 대화 c1 이 돌고 있다
        ConversationRef talk = new ConversationRef(VisitSource.CLAUDE_CODE, new ConversationId("c1"));
        state.submit(current -> new Transition<>(
                        current.withPaneConversations(
                                current.paneConversations().observe(Set.of(P1), Map.of(P1, talk))),
                        List.of(),
                        true))
                .toCompletableFuture()
                .join();

        // when
        err(panes.close(P1));

        // then
        assertThat(current().paneConversations().byPane()).isEmpty();
        assertThat(events).contains(new AppEvent.PaneConversationsChanged(Map.of()));
        assertThat(WorkspaceSnapshot.capture(
                                current().workspace(),
                                current().sessions(),
                                current().window(),
                                current().paneConversations().byPane())
                        .conversations())
                .isEmpty();
    }

    @Test
    @DisplayName("빈 화면에서 다시 닫아도 LastPane 만 돌려주고 이벤트가 없다")
    void closingAgainDoesNothing() {
        // given
        emptied();
        AppState before = current();

        // when
        LayoutError error = err(panes.close(P1));

        // then
        assertThat(error).isEqualTo(new LayoutError.LastPane(P1));
        assertThat(current()).isSameAs(before);
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("빈 화면에서 폴더를 오른쪽에 열면 새 창 p2 하나만 남고 비운 자리가 없어진다 — LayoutChanged 한 번")
    void openingFolderFillsBeside() {
        // given
        configure(OpenPlacement.RIGHT);
        emptied();

        // when
        PaneSpec spec = ok(panes.open(A, Optional.empty(), Optional.empty()));

        // then
        Workspace next = current().workspace();
        assertThat(spec).isEqualTo(new PaneSpec(P2, Optional.of(CMD.id()), Optional.of(A)));
        assertThat(next.tabs()).hasSize(1);
        assertThat(next.tab().id()).isEqualTo(T1);
        assertThat(next.tab().root()).isEqualTo(new LayoutNode.Leaf(P2));
        assertThat(next.tab().focused()).isEqualTo(P2);
        assertThat(next.specs()).containsOnlyKeys(P2);
        assertThat(current().vacated()).isEmpty();
        assertThat(events).containsExactly(new AppEvent.LayoutChanged(next));
    }

    @Test
    @DisplayName("빈 화면에서 새 탭으로 열면 그 탭 하나만 남는다")
    void openingFolderInNewTabFills() {
        // given
        configure(OpenPlacement.NEW_TAB);
        emptied();

        // when
        ok(panes.open(A, Optional.empty(), Optional.empty()));

        // then
        Workspace next = current().workspace();
        assertThat(next.tabs()).hasSize(1);
        assertThat(next.tab().id()).isEqualTo(T2);
        assertThat(next.tab().root()).isEqualTo(new LayoutNode.Leaf(P2));
        assertThat(current().vacated()).isEmpty();
        assertThat(events).containsExactly(new AppEvent.LayoutChanged(next));
    }

    @Test
    @DisplayName("빈 화면에서 셸을 골라 새 탭을 열면 그 셸의 창 하나만 남는다")
    void choosingShellFills() {
        // given
        emptied();

        // when
        Workspace next = ok(panes.openTab(CMD));

        // then
        assertThat(next).isEqualTo(current().workspace());
        assertThat(next.tabs()).extracting(tab -> tab.id()).containsExactly(T2);
        assertThat(next.spec(P2)).contains(new PaneSpec(P2, Optional.of(CMD.id()), Optional.empty()));
        assertThat(next.specs()).containsOnlyKeys(P2);
        assertThat(current().vacated()).isEmpty();
        assertThat(events).containsExactly(new AppEvent.LayoutChanged(next));
    }

    @Test
    @DisplayName("빈 화면에서 기본 셸 새 탭(Ctrl+Shift+T)을 열면 그 탭 하나만 남는다")
    void newTabFills() {
        // given
        emptied();

        // when
        Workspace next = ok(panes.create());

        // then
        assertThat(next.tabs()).extracting(tab -> tab.id()).containsExactly(T2);
        assertThat(next.specs()).containsOnlyKeys(P2);
        assertThat(current().vacated()).isEmpty();
        assertThat(events).containsExactly(new AppEvent.LayoutChanged(next));
    }

    @Test
    @DisplayName("빈 화면에서 창 · 탭 조작(줌 · 포커스 · 크기 · 탭 닫기 · 이름)은 아무것도 바꾸지 않는다")
    void layoutAndTabOperationsDoNothing() {
        // given
        emptied();
        AppState before = current();

        // when
        panes.toggle().toCompletableFuture().join();
        panes.focus(P1).toCompletableFuture().join();
        panes.resize(Direction.RIGHT).toCompletableFuture().join();
        TabError closed = err(panes.close(T1));
        panes.rename(T1, Optional.of("x")).toCompletableFuture().join();

        // then
        assertThat(closed).isEqualTo(new TabError.LastTab(T1));
        assertThat(current().workspace()).isEqualTo(before.workspace());
        assertThat(current().vacated()).contains(P1);
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("빈 화면에서 비운 창을 다른 셸로 다시 열 수 없다 — UnknownPane, 이벤트 없음")
    void reopeningVacatedPaneIsUnknown() {
        // given
        emptied();

        // when
        OpenError error = err(panes.reopen(P1, CMD));

        // then
        assertThat(error).isEqualTo(new OpenError.UnknownPane(P1));
        assertThat(current().vacated()).contains(P1);
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("마지막 탭을 닫아도 마지막 창 닫기와 같다 — LastTab · LastPaneClosed, 비운 자리 p1")
    void closingLastTabEmpties() {
        // when
        TabError error = err(panes.close(T1));

        // then
        assertThat(error).isEqualTo(new TabError.LastTab(T1));
        assertThat(events).containsExactly(new AppEvent.LastPaneClosed());
        assertThat(current().vacated()).contains(P1);
    }

    @Test
    @DisplayName("창 2개로 나뉜 마지막 탭을 닫으면(탭 × · 가운데 클릭) 두 세션이 빠지고 포커스 창 하나만 남긴 빈 화면이 된다")
    void closingSplitLastTabEmpties() {
        // given: p1 은 B, 나눠 생긴 p2(포커스)는 A 에서 cmd 가 돈다
        runningIn(P1, B);
        ok(panes.split(Orientation.ROW));
        runningIn(P2, A);
        events.clear();

        // when
        TabError error = err(panes.close(T1));

        // then
        AppState after = current();
        assertThat(error).isEqualTo(new TabError.LastTab(T1));
        assertThat(after.vacated()).contains(P2);
        assertThat(after.workspace().tabs()).hasSize(1);
        assertThat(after.workspace().tab().root()).isEqualTo(new LayoutNode.Leaf(P2));
        assertThat(after.workspace().tab().focused()).isEqualTo(P2);
        assertThat(after.workspace().specs())
                .containsExactly(Map.entry(P2, new PaneSpec(P2, Optional.of(CMD.id()), Optional.of(A))));
        assertThat(after.sessions().byPane()).isEmpty();
        assertThat(events)
                .containsExactly(new AppEvent.LastPaneClosed(), new AppEvent.SessionsChanged(after.sessions()));
    }

    @Test
    @DisplayName("창 3개인 마지막 탭을 닫아도 세 세션이 모두 빠지고 포커스 창 p1 하나가 비운 자리다 — 다음 시작은 그 셸 · 경로로")
    void closingThreePaneLastTabEmpties() {
        // given: p1 · p2 · p3 에 셸이 돌고 포커스는 p1
        runningIn(P1, B);
        ok(panes.split(Orientation.ROW));
        runningIn(P2, A);
        ok(panes.split(Orientation.COLUMN));
        runningIn(P3, A);
        ok(panes.focus(P1));
        events.clear();

        // when
        err(panes.close(T1));

        // then
        AppState after = current();
        assertThat(after.vacated()).contains(P1);
        assertThat(after.workspace().tab().root()).isEqualTo(new LayoutNode.Leaf(P1));
        assertThat(after.workspace().specs()).containsOnlyKeys(P1);
        assertThat(after.sessions().byPane()).isEmpty();
        assertThat(WorkspaceSnapshot.capture(after.workspace(), after.sessions(), after.window())
                        .workspace()
                        .spec(P1))
                .contains(new PaneSpec(P1, Optional.of(CMD.id()), Optional.of(B)));
        assertThat(events)
                .containsExactly(new AppEvent.LastPaneClosed(), new AppEvent.SessionsChanged(after.sessions()));
    }

    @Test
    @DisplayName("분할된 마지막 탭을 닫아 빈 화면이 된 뒤 폴더를 열면 새 창 하나만 남는다")
    void openingAfterClosingSplitLastTabFills() {
        // given
        configure(OpenPlacement.RIGHT);
        ok(panes.split(Orientation.ROW));
        err(panes.close(T1));
        events.clear();

        // when
        PaneSpec spec = ok(panes.open(A, Optional.empty(), Optional.empty()));

        // then
        assertThat(current().workspace().specs()).containsOnlyKeys(spec.pane());
        assertThat(current().vacated()).isEmpty();
    }

    @Test
    @DisplayName("마지막 탭의 마지막이 아닌 창을 닫으면 그 창만 닫히고, 남은 창까지 닫으면 빈 화면이다")
    void closingPanesOfLastTabOneByOne() {
        // given
        runningIn(P1, B);
        ok(panes.split(Orientation.ROW));
        runningIn(P2, A);
        events.clear();

        // when
        Workspace afterFirst = ok(panes.close(P2));

        // then
        assertThat(afterFirst.specs()).containsOnlyKeys(P1);
        assertThat(current().vacated()).isEmpty();
        assertThat(current().sessions().byPane()).containsOnlyKeys(P1);

        // when
        LayoutError error = err(panes.close(P1));

        // then
        assertThat(error).isEqualTo(new LayoutError.LastPane(P1));
        assertThat(current().vacated()).contains(P1);
        assertThat(current().sessions().byPane()).isEmpty();
    }

    @Test
    @DisplayName("셸이 끝난 창들을 하나씩 닫아(끝난 창의 Esc) 0 이 되면 빈 화면이고 끝난 세션도 빠진다")
    void closingExitedPanesOneByOne() {
        // given: 두 창의 셸이 모두 끝났다
        runningIn(P1, B);
        ok(panes.split(Orientation.ROW));
        runningIn(P2, A);
        state.submit(current -> new Transition<>(
                        current.withSessions(current.sessions().exited(P1, 0).exited(P2, 0)), List.of(), true))
                .toCompletableFuture()
                .join();

        // when
        ok(panes.close(P2));
        err(panes.close(P1));

        // then
        assertThat(current().vacated()).contains(P1);
        assertThat(current().workspace().specs()).containsOnlyKeys(P1);
        assertThat(current().sessions().byPane()).isEmpty();
    }
}
