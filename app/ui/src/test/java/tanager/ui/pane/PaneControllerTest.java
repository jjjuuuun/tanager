package tanager.ui.pane;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Component;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ListProfilesUseCase;
import tanager.application.port.in.StartFailure;
import tanager.application.port.in.StartRequest;
import tanager.application.port.in.StartSessionUseCase;
import tanager.application.port.in.StartedSession;
import tanager.application.port.out.ScriptedTerminalStream;
import tanager.application.port.out.TerminalSize;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.layout.Orientation;
import tanager.domain.session.ProfileResolution;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.TerminalSession;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ContextUsage;
import tanager.domain.workspace.PaneSpec;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.keys.LayoutAction;
import tanager.ui.motion.Motion;
import tanager.ui.notice.Notice;
import tanager.ui.tabs.TabTitle;
import tanager.ui.terminal.TanagerTermWidget;
import tanager.ui.terminal.TerminalSettings;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;
import tanager.ui.theme.ThemeColors;

/** 창 컨트롤러의 효과 실행. Swing 은 EDT 에서, 두 executor 는 테스트가 직접 비운다. */
class PaneControllerTest {
    // 테두리 전환은 AnimatorTest 가 본다 — 여기서는 Swing 타이머 없이 바로 바뀌게 한다
    private static final Motion INSTANT = new Motion(Duration.ZERO, false);
    private final QueueExecutor ui = new QueueExecutor();
    private final QueueExecutor background = new QueueExecutor();
    private final FakeSessions sessions = new FakeSessions();
    private final FakeProfiles profiles = new FakeProfiles(List.of(PaneFixtures.CMD, PaneFixtures.UBUNTU));
    private final RecordingHost host = new RecordingHost();
    private LookAndFeel previous;
    private PaneController controller;

    @BeforeEach
    void setUp() {
        onEdt(() -> {
            previous = UIManager.getLookAndFeel();
            UIManager.setLookAndFeel(new SoftDarkLaf());
            TerminalSettings settings = new TerminalSettings(TerminalFontSet.fallback(), JediTermColors.current());
            controller = new PaneController(
                    new PaneId("p1"), ui, background, sessions, profiles, settings, () -> INSTANT, host);
            return null;
        });
    }

    @AfterEach
    void tearDown() {
        onEdt(() -> {
            controller.shutdown();
            UIManager.setLookAndFeel(previous);
            return null;
        });
        drain();
    }

    @Test
    @DisplayName("창이 컨텍스트 사용률을 받으면 머리줄에 보이고(위험 단계 색), 값이 없어지면 사라진다(#376)")
    void headerShowsContextUsage() {
        // when
        onEdt(() -> {
            controller.contextUsage(Optional.of(ContextUsage.ofPercent(91)));
            return null;
        });

        // then
        assertThat(onEdt(() -> controller.contextBadge().isVisible())).isTrue();
        assertThat(onEdt(() -> controller.contextBadge().getText())).contains("91%");
        assertThat(onEdt(() -> controller.contextBadge().getParent())).isNotNull();
        // 툴팁이 있는 라벨이라 마우스 사건을 직접 받는다 — 끌기 손잡이에도 든다
        assertThat(onEdt(controller::dragHandles)).contains(onEdt(controller::contextBadge));
        assertThat(onEdt(() -> controller.contextBadge().getForeground())).isEqualTo(ThemeColors.get(ColorToken.BAD));

        // when
        onEdt(() -> {
            controller.contextUsage(Optional.empty());
            return null;
        });

        // then
        assertThat(onEdt(() -> controller.contextBadge().isVisible())).isFalse();
    }

    @Test
    @DisplayName("셸이 끝난 뒤 Enter 는 끝난 세션으로 restart 를 부르고 새 위젯을 쓴다")
    void restartUsesExitedSessionAndNewWidget() {
        // given
        startAndConnect();
        sessions.streams.getFirst().exit(3);
        drain();
        TerminalSession exited = ((PaneState.Exited) onEdt(controller::state)).session();
        TanagerTermWidget old = onEdt(controller::widget);

        // when
        press("ENTER");
        drain();

        // then
        assertThat(sessions.restarts).containsExactly(exited);
        assertThat(onEdt(controller::widget)).isNotSameAs(old);
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
    }

    @Test
    @DisplayName("실행 중인 창에 send 하면 백그라운드에서 그 셸 스트림에 그 바이트를 쓰고, 셸 환경을 알린다(#218)")
    void sendWritesToRunningStream() {
        // given
        startAndConnect();

        // when
        boolean sent = onEdt(() -> controller.send("/tdd ".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        drain();

        // then
        assertThat(sent).isTrue();
        assertThat(sessions.streams.getFirst().written())
                .extracting(bytes -> new String(bytes, java.nio.charset.StandardCharsets.UTF_8))
                .containsExactly("/tdd ");
        assertThat(onEdt(controller::runningEnvironment)).contains(PaneFixtures.CMD.env());
    }

    @Test
    @DisplayName("셸이 끝난 창의 send 는 무시하고, 실행 중인 셸 환경이 없다(#218)")
    void sendIgnoredAfterExit() {
        // given
        startAndConnect();
        sessions.streams.getFirst().exit(0);
        drain();

        // when
        boolean sent = onEdt(() -> controller.send("/tdd ".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        drain();

        // then
        assertThat(sent).isFalse();
        assertThat(sessions.streams.getFirst().written()).isEmpty();
        assertThat(onEdt(controller::runningEnvironment)).isEmpty();
    }

    @Test
    @DisplayName("끌어 놓은 파일은 이 창의 셸 형식 경로로 바꿔 셸에 넣는다 — Enter 없이(#384)")
    void pasteFilesTypesPathsForThisShell() {
        // given
        startAndConnect();
        host.filesText = "\"C:\\my docs\\b.txt\"";
        List<Path> files = List.of(Path.of("C:\\my docs\\b.txt"));

        // when
        onEdt(() -> {
            controller.pasteFiles(files);
            return null;
        });
        drain();

        // then: 붙여넣기와 같은 길(JediTerm 의 입력 실행기)로 간다 — 키 입력과 순서가 같다
        assertThat(host.filesAsked).containsExactly(new FilesAsked(files, PaneFixtures.CMD));
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(2))
                .until(() -> !sessions.streams.getFirst().written().isEmpty());
        assertThat(sessions.streams.getFirst().written())
                .extracting(bytes -> new String(bytes, java.nio.charset.StandardCharsets.UTF_8))
                .containsExactly("\"C:\\my docs\\b.txt\"");
    }

    @Test
    @DisplayName("셸이 끝난 창에는 끌어 놓은 파일을 넣지 않는다(#384)")
    void pasteFilesIgnoredAfterExit() {
        // given
        startAndConnect();
        sessions.streams.getFirst().exit(0);
        drain();

        // when
        onEdt(() -> {
            controller.pasteFiles(List.of(Path.of("C:\\a.txt")));
            return null;
        });
        drain();

        // then
        assertThat(sessions.streams.getFirst().written()).isEmpty();
    }

    @Test
    @DisplayName("사이드바의 재시작은 끝난 창에서 Enter 와 같이 끝난 세션으로 restart 를 부른다(#92)")
    void restartFromSidebarRestartsExitedSession() {
        // given
        startAndConnect();
        sessions.streams.getFirst().exit(3);
        drain();
        TerminalSession exited = ((PaneState.Exited) onEdt(controller::state)).session();

        // when
        onEdt(() -> {
            controller.restart();
            return null;
        });
        drain();

        // then
        assertThat(sessions.restarts).containsExactly(exited);
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
    }

    @Test
    @DisplayName("테마를 바꾸면 창 머리줄 글자와 지금 본문에 없는 종료 띠도 새 테마 토큰 색이다 — 위젯 · 셸은 그대로(#185)")
    void themeChangeRecolorsWithoutRecreating() {
        // given
        startAndConnect();
        TanagerTermWidget widget = onEdt(controller::widget);
        Color darkMuted = onEdt(() -> ThemeColors.get(ColorToken.MUTED));

        // when
        onEdt(() -> {
            UIManager.setLookAndFeel(new SoftLightLaf());
            controller.themeChanged();
            return null;
        });

        // then
        Color lightMuted = onEdt(() -> ThemeColors.get(ColorToken.MUTED));
        assertThat(lightMuted).isNotEqualTo(darkMuted);
        assertThat(onEdt(() -> controller.header().getForeground())).isEqualTo(lightMuted);
        assertThat(onEdt(() -> controller.notice().getParent())).isNull();
        assertThat(onEdt(() -> controller.notice().getBackground()))
                .isEqualTo(onEdt(() -> ThemeColors.get(ColorToken.HEADER)));
        assertThat(onEdt(controller::widget)).isSameAs(widget);
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
        assertThat(sessions.streams.getFirst().closeCalls()).isZero();
    }

    @Test
    @DisplayName("실행 중인 창의 재시작은 아무것도 하지 않는다(#92 — 강제 재시작은 M4 에서 판단)")
    void restartWhileRunningDoesNothing() {
        // given
        startAndConnect();

        // when
        onEdt(() -> {
            controller.restart();
            return null;
        });
        drain();

        // then
        assertThat(sessions.restarts).isEmpty();
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
    }

    @Test
    @DisplayName("셸이 경로를 알리면 머리줄에 그 경로가, 툴팁에 전체 경로가 보인다(#82)")
    void headerShowsReportedCwd() {
        // given
        startAndConnect();
        WorkspacePath work = WorkspacePath.of(new ShellEnvironment.Windows(), "C:\\work")
                .value()
                .orElseThrow();

        // when
        onEdt(() -> {
            controller.cwdReported(work);
            return null;
        });

        // then
        assertThat(onEdt(() -> controller.header().getText())).isEqualTo("cmd · C:\\work");
        assertThat(onEdt(() -> controller.header().getToolTipText())).isEqualTo("C:\\work");
    }

    @Test
    @DisplayName("셸이 끝나면 터미널은 포커스를 받지 않는다 — 터미널을 눌러도 Enter · Esc 는 창이 받는다")
    void exitedTerminalIsNotFocusable() {
        // given
        startAndConnect();

        // when
        sessions.streams.getFirst().exit(0);
        drain();

        // then
        assertThat(onEdt(() -> controller.widget().getTerminalPanel().isFocusable()))
                .isFalse();
    }

    @Test
    @DisplayName("명세로 시작하면 그 프로파일 · 경로로 띄운다 — 트리에서 연 창(#89)")
    void startWithSpec() {
        // given
        WorkspacePath a = WorkspacePath.of(new ShellEnvironment.Windows(), "C:\\a")
                .value()
                .orElseThrow();
        PaneSpec spec = new PaneSpec(new PaneId("p1"), Optional.of(PaneFixtures.CMD.id()), Optional.of(a));

        // when
        onEdt(() -> {
            controller.start(spec);
            return null;
        });
        drain();

        // then
        StartRequest request = sessions.requests.getLast();
        assertThat(request.profile()).contains(PaneFixtures.CMD.id());
        assertThat(request.dir()).contains(new WorkingDir.At(a));
        assertThat(request.rememberAsDefault()).isFalse();
        assertThat(onEdt(controller::running)).isTrue();
    }

    @Test
    @DisplayName("창 안으로 포커스가 들어오면 Host 에 한 번 알린다(클릭 포커스, #89)")
    void focusGainedNotifiesHost() {
        // given
        startAndConnect();

        // when
        onEdt(() -> {
            controller.focusChanged(true);
            controller.focusChanged(true);
            controller.focusChanged(false);
            controller.focusChanged(true);
            return null;
        });

        // then
        assertThat(host.focusGained.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("켜짐으로 시작해 실행 중 애니메이션을 끄면 다음 포커스 이동의 테두리는 전환 없이 바로 바뀐다(#249)")
    void focusBorderFollowsLiveMotion() {
        // given
        AtomicReference<Motion> live = new AtomicReference<>(new Motion(Duration.ofMillis(180), true));
        PaneController pane = onEdt(() -> new PaneController(
                new PaneId("p2"),
                ui,
                background,
                sessions,
                profiles,
                new TerminalSettings(TerminalFontSet.fallback(), JediTermColors.current()),
                live::get,
                host));

        try {
            // when
            live.set(INSTANT);
            onEdt(() -> {
                pane.focusChanged(true);
                return null;
            });

            // then
            assertThat(onEdt(pane::focusEmphasis)).isEqualTo(1.0);
        } finally {
            onEdt(() -> {
                pane.shutdown();
                return null;
            });
        }
    }

    @Test
    @DisplayName("기동 중에 앱을 끝내면 늦게 뜬 셸의 스트림을 닫고, 돌려준 단계는 그 셸이 끝난 뒤 완료된다")
    void shutdownWhileLaunchingClosesLateStream() {
        // given
        onEdt(() -> {
            controller.start();
            return null;
        });
        ui.runAllOnEdt();

        // when
        CompletionStage<?> done = onEdt(controller::shutdown);

        // then
        assertThat(done.toCompletableFuture()).isNotDone();
        drain();
        assertThat(sessions.streams.getFirst().isClosed()).isTrue();
        assertThat(done.toCompletableFuture()).isDone();
    }

    @Test
    @DisplayName("셸이 끝난 뒤 Esc 는 창을 닫고 Host 에 한 번 알린다")
    void escRemovesPane() {
        // given
        startAndConnect();
        sessions.streams.getFirst().exit(0);
        drain();

        // when
        press("ESCAPE");
        drain();

        // then
        assertThat(host.removed.get()).isEqualTo(1);
        assertThat(onEdt(controller::state)).isEqualTo(new PaneState.Closed());
    }

    @Test
    @DisplayName("기동이 예외를 던지면 다시 시도할 수 있는 실패 화면이 되고 Enter 로 다시 띄운다")
    void startExceptionBecomesRetryableFailure() {
        // given
        sessions.failNextStart.set(true);

        // when
        onEdt(() -> {
            controller.start();
            return null;
        });
        drain();

        // then
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Errored.class);

        // when
        press("ENTER");
        drain();

        // then
        assertThat(sessions.starts.get()).isEqualTo(2);
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
    }

    // ---- 다른 셸로 다시 열기(#270) ----

    @Test
    @DisplayName("실행 중인 창을 다른 셸로 다시 열면 옛 셸 스트림을 닫고 고른 셸을 그 경로에서 새 위젯으로 띄운다 — 기본으로 저장하지 않는다")
    void reopenClosesOldShellAndStartsChosen() {
        // given
        startAndConnect();
        ScriptedTerminalStream old = sessions.streams.getFirst();
        TanagerTermWidget oldWidget = onEdt(controller::widget);
        WorkspacePath home = WorkspacePath.of(new ShellEnvironment.Wsl("Ubuntu"), "/home/me")
                .value()
                .orElseThrow();

        // when
        onEdt(() -> {
            controller.reopen(PaneFixtures.UBUNTU, Optional.of(home));
            return null;
        });
        drain();

        // then
        assertThat(old.isClosed()).isTrue();
        StartRequest request = lastRequest();
        assertThat(request.pane()).isEqualTo(new PaneId("p1"));
        assertThat(request.profile()).contains(PaneFixtures.UBUNTU.id());
        assertThat(request.dir()).contains(new WorkingDir.At(home));
        assertThat(request.rememberAsDefault()).isFalse();
        assertThat(onEdt(controller::widget)).isNotSameAs(oldWidget);
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
        assertThat(sessions.streams).hasSize(2);
    }

    @Test
    @DisplayName("다시 연 뒤 옛 셸의 종료가 늦게 와도 새 셸 창은 실행 중 그대로다(#270)")
    void lateExitOfReplacedShellIsIgnored() {
        // given — 옛 셸은 닫아도 바로 끝나지 않는다(ConPTY 는 프로세스가 끝나기까지 시간이 걸린다)
        sessions.lateExits = true;
        startAndConnect();
        onEdt(() -> {
            controller.reopen(PaneFixtures.CMD, Optional.empty());
            return null;
        });
        drain();
        PaneState reopened = onEdt(controller::state);
        assertThat(reopened).isInstanceOf(PaneState.Running.class);

        // when
        sessions.finishExit(0, 0);
        drain();

        // then
        assertThat(onEdt(controller::state)).isEqualTo(reopened);
    }

    @Test
    @DisplayName("끝난 창도 다른 셸로 다시 열 수 있다 — restart 가 아니라 고른 셸의 새 시작 요청이다")
    void reopenExitedPane() {
        // given
        exitShell();

        // when
        onEdt(() -> {
            controller.reopen(PaneFixtures.UBUNTU, Optional.empty());
            return null;
        });
        drain();

        // then
        assertThat(sessions.restarts).isEmpty();
        assertThat(lastRequest().profile()).contains(PaneFixtures.UBUNTU.id());
        assertThat(lastRequest().dir()).isEmpty();
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
    }

    // ---- 셸 선택 화면(#70) ----

    private void startPicking() {
        sessions.choiceOnRemembered = Optional.of(
                new ProfileResolution.Choose(List.of(PaneFixtures.CMD, PaneFixtures.UBUNTU), Optional.empty()));
        onEdt(() -> {
            controller.start();
            return null;
        });
        drain();
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Picking.class);
    }

    private void exitShell() {
        startAndConnect();
        sessions.streams.getFirst().exit(0);
        drain();
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Exited.class);
    }

    private void pressOn(java.util.function.Supplier<JComponent> target, int condition, String key) {
        onEdt(() -> {
            JComponent component = target.get();
            Object name = component.getInputMap(condition).get(KeyStroke.getKeyStroke(key));
            assertThat(name).as(key + " 바인딩").isNotNull();
            component.getActionMap().get(name).actionPerformed(null);
            return null;
        });
    }

    private void pressPicker(String key) {
        pressOn(controller::picker, JComponent.WHEN_FOCUSED, key);
    }

    private void pressNotice(String key) {
        pressOn(controller::notice, JComponent.WHEN_FOCUSED, key);
    }

    private StartRequest lastRequest() {
        return sessions.requests.getLast();
    }

    @Test
    @DisplayName("기억한 셸이 없으면 셸을 띄우지 않고 선택 화면을 본문에 놓는다")
    void choiceRequiredShowsPicker() {
        // when
        startPicking();

        // then
        assertThat(onEdt(() -> SwingUtilities.isDescendingFrom(controller.picker(), controller.component())))
                .isTrue();
        assertThat(sessions.streams).isEmpty();
    }

    @Test
    @DisplayName("선택 화면에서 아래 화살표 뒤 Enter 는 둘째 셸을 기억 켜짐으로 띄운다")
    void arrowThenEnterStartsSecondShell() {
        // given
        startPicking();

        // when
        pressPicker("DOWN");
        press("ENTER");
        drain();

        // then
        assertThat(lastRequest().profile()).contains(PaneFixtures.UBUNTU.id());
        assertThat(lastRequest().rememberAsDefault()).isTrue();
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
    }

    @Test
    @DisplayName("선택 화면에서 숫자 2 는 바로 둘째 셸을 띄운다")
    void digitKeyStartsSecondShell() {
        // given
        startPicking();

        // when
        pressPicker("2");
        drain();

        // then
        assertThat(lastRequest().profile()).contains(PaneFixtures.UBUNTU.id());
        assertThat(lastRequest().rememberAsDefault()).isTrue();
    }

    @Test
    @DisplayName("선택 화면에서 고른 뒤 셸이 연결되기 전까지 터미널은 포커스를 받지 않는다 — 누른 키의 글자가 새 셸로 새지 않는다")
    void terminalIsNotFocusableUntilConnected() {
        // given
        startPicking();

        // when
        pressPicker("2");

        // then
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Launching.class);
        assertThat(onEdt(() -> controller.widget().getTerminalPanel().isFocusable()))
                .isFalse();
        drain();
        assertThat(onEdt(() -> controller.widget().getTerminalPanel().isFocusable()))
                .isTrue();
    }

    @Test
    @DisplayName("선택 화면에서 키패드 2 도 바로 둘째 셸을 띄운다")
    void numpadKeyStartsSecondShell() {
        // given
        startPicking();

        // when
        pressPicker("NUMPAD2");
        drain();

        // then
        assertThat(lastRequest().profile()).contains(PaneFixtures.UBUNTU.id());
    }

    @Test
    @DisplayName("선택 화면의 첫 행을 클릭하면 그 셸을 띄운다")
    void clickingFirstRowStartsIt() {
        // given
        startPicking();

        // when
        onEdt(() -> {
            JComponent row = findByName(controller.picker(), "picker-row-0");
            MouseEvent press = new MouseEvent(row, MouseEvent.MOUSE_PRESSED, 0L, 0, 5, 5, 1, false, MouseEvent.BUTTON1);
            for (var listener : row.getMouseListeners()) {
                listener.mousePressed(press);
            }
            return null;
        });
        drain();

        // then
        assertThat(lastRequest().profile()).contains(PaneFixtures.CMD.id());
        assertThat(lastRequest().rememberAsDefault()).isTrue();
    }

    @Test
    @DisplayName("Space 로 기억을 끄고 Enter 하면 기억 없이 띄운다")
    void spaceTogglesRememberOff() {
        // given
        startPicking();

        // when
        pressPicker("SPACE");
        press("ENTER");
        drain();

        // then
        assertThat(lastRequest().profile()).contains(PaneFixtures.CMD.id());
        assertThat(lastRequest().rememberAsDefault()).isFalse();
    }

    @Test
    @DisplayName("시작 때 연 선택 화면에서 Esc 는 창을 닫고 Host 에 알린다")
    void escInStartupPickerRemovesPane() {
        // given
        startPicking();

        // when
        press("ESCAPE");
        drain();

        // then
        assertThat(host.removed.get()).isEqualTo(1);
        assertThat(onEdt(controller::state)).isEqualTo(new PaneState.Closed());
    }

    @Test
    @DisplayName("종료 띠에서 Tab 은 셸 목록을 백그라운드에서 한 번 읽고 선택 화면을 연다, Esc 는 같은 위젯의 종료 상태로 돌아온다")
    void tabOpensPickerAndEscReturnsToSameWidget() {
        // given
        exitShell();
        PaneState exited = onEdt(controller::state);
        TanagerTermWidget widget = onEdt(controller::widget);

        // when
        pressNotice("TAB");
        // then 아직 EDT 에서 부르지 않았다
        assertThat(profiles.calls.get()).isZero();
        background.runAll();
        assertThat(profiles.calls.get()).isEqualTo(1);
        drain();

        // then
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Picking.class);

        // when
        press("ESCAPE");
        drain();

        // then
        assertThat(onEdt(controller::state)).isEqualTo(exited);
        assertThat(onEdt(controller::widget)).isSameAs(widget);
        assertThat(onEdt(() -> SwingUtilities.isDescendingFrom(widget, controller.component())))
                .isTrue();
        assertThat(host.removed.get()).isZero();
    }

    @Test
    @DisplayName("Tab 으로 연 선택 화면에서 고르면 restart 가 아니라 고른 셸의 새 시작 요청이다")
    void pickingAfterTabStartsFreshChosenShell() {
        // given
        exitShell();
        pressNotice("TAB");
        drain();
        TanagerTermWidget old = onEdt(controller::widget);

        // when
        pressPicker("2");
        drain();

        // then
        assertThat(sessions.restarts).isEmpty();
        assertThat(lastRequest().profile()).contains(PaneFixtures.UBUNTU.id());
        assertThat(lastRequest().rememberAsDefault()).isFalse();
        assertThat(onEdt(controller::widget)).isNotSameAs(old);
    }

    @Test
    @DisplayName("종료 띠는 포커스 이동이 Tab 을 먹지 않도록 설정되어 있다")
    void noticeDisablesFocusTraversalKeys() {
        // given
        exitShell();

        // then
        assertThat(onEdt(() -> controller.notice().getFocusTraversalKeysEnabled()))
                .isFalse();
    }

    @Test
    @DisplayName("실행 중에는 창 루트에 Tab · 숫자 · 화살표 · Space 바인딩이 없어 셸이 그 키를 받는다")
    void runningHasNoPickerKeysOnRoot() {
        // given
        startAndConnect();

        // then
        for (String key : List.of("TAB", "1", "NUMPAD1", "UP", "DOWN", "SPACE")) {
            assertThat(onEdt(() -> controller
                            .component()
                            .getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                            .get(KeyStroke.getKeyStroke(key))))
                    .as(key)
                    .isNull();
        }
    }

    @Test
    @DisplayName("선택 화면에서 앱을 끝내면 띄운 셸이 없어 단계가 바로 완료된다")
    void shutdownWhilePickingCompletesImmediately() {
        // given
        startPicking();

        // when
        CompletionStage<?> done = onEdt(controller::shutdown);

        // then
        assertThat(done.toCompletableFuture()).isDone();
    }

    @Test
    @DisplayName("셸이 없음 화면에서 Tab 은 상태를 바꾸지 않고 목록도 읽지 않는다")
    void tabDoesNothingWhenNoShell() {
        // given
        sessions.noShell = true;
        onEdt(() -> {
            controller.start();
            return null;
        });
        drain();
        PaneState failed = onEdt(controller::state);
        assertThat(failed).isInstanceOf(PaneState.Failed.class);

        // when
        pressNotice("TAB");
        drain();

        // then
        assertThat(onEdt(controller::state)).isEqualTo(failed);
        assertThat(profiles.calls.get()).isZero();
    }

    private static JComponent findByName(java.awt.Container root, String name) {
        for (java.awt.Component child : root.getComponents()) {
            if (name.equals(child.getName())) {
                return (JComponent) child;
            }
            if (child instanceof java.awt.Container container) {
                JComponent found = findByName(container, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    @DisplayName("셸이 경로를 알려도 터미널 위젯을 떼었다 붙이지 않는다 — 포커스가 사이드바 검색칸으로 넘어가지 않게(#143)")
    void cwdReportKeepsWidgetAttached() {
        // given
        startAndConnect();
        java.util.List<java.awt.Component> removed = new java.util.concurrent.CopyOnWriteArrayList<>();
        onEdt(() -> {
            controller.widget().getParent().addContainerListener(new java.awt.event.ContainerAdapter() {
                @Override
                public void componentRemoved(java.awt.event.ContainerEvent e) {
                    removed.add(e.getChild());
                }
            });
            return null;
        });
        WorkspacePath work = WorkspacePath.of(new ShellEnvironment.Windows(), "C:\\work")
                .value()
                .orElseThrow();

        // when
        onEdt(() -> {
            controller.cwdReported(work);
            controller.cwdReported(work);
            return null;
        });
        drain();

        // then
        assertThat(removed).isEmpty();
        assertThat(onEdt(() -> controller.widget().getParent())).isNotNull();
    }

    @Test
    @DisplayName("셸이 끝나면 지금처럼 종료 띠가 붙는다 — 본문이 바뀔 때는 다시 놓는다(#143)")
    void exitStillShowsBand() {
        // given
        startAndConnect();

        // when
        sessions.streams.getFirst().exit(3);
        drain();

        // then
        assertThat(onEdt(() -> controller.notice().getParent())).isNotNull();
    }

    @Test
    @DisplayName("머리줄 버튼(오른쪽 분할 · 아래 분할 · 줌 · 닫기)을 누르면 Host 에 그 동작을 알린다 — 툴팁에 키, 포커스는 받지 않는다(#149)")
    void headerButtonsRequestLayoutActions() {
        // given
        List<LayoutAction> actions = List.of(
                new LayoutAction.Split(Orientation.ROW),
                new LayoutAction.Split(Orientation.COLUMN),
                new LayoutAction.Zoom(),
                new LayoutAction.Close());

        // when
        onEdt(() -> {
            for (LayoutAction action : actions) {
                controller.headerButton(action).doClick();
            }
            return null;
        });

        // then
        assertThat(host.layout).containsExactlyElementsOf(actions);
        assertThat(onEdt(() -> controller
                        .headerButton(new LayoutAction.Split(Orientation.ROW))
                        .getToolTipText()))
                .isEqualTo("오른쪽으로 분할 (Alt+Shift+=)");
        assertThat(onEdt(() -> controller.headerButton(new LayoutAction.Close()).getToolTipText()))
                .isEqualTo("창 닫기 (Ctrl+Shift+W)");
        assertThat(onEdt(() -> controller.headerButton(new LayoutAction.Zoom()).isFocusable()))
                .isFalse();
    }

    @Test
    @DisplayName("머리줄 ⋯ 를 누르면 그 버튼 아래에 이 창의 메뉴를 연다 — 툴팁 '더 보기', 포커스는 받지 않는다(#273)")
    void moreButtonOpensMenu() {
        // when
        onEdt(() -> {
            controller.moreButton().doClick();
            return null;
        });

        // then
        assertThat(host.menus).containsExactly(Optional.empty());
        assertThat(host.menuInvokers).containsExactly(onEdt(controller::moreButton));
        assertThat(onEdt(() -> controller.moreButton().getToolTipText())).isEqualTo("더 보기");
        assertThat(onEdt(() -> controller.moreButton().isFocusable())).isFalse();
    }

    @Test
    @DisplayName("포커스 창이 아니면 분할 · 줌 버튼을 숨기고 ⋯ · × 만 — 마우스를 머리줄에 올리면 다시 보인다(#273)")
    void unfocusedPaneShowsOnlyMoreAndClose() {
        // given
        host.focused = false;

        // when
        onEdt(() -> {
            controller.workspaceFocusChanged();
            return null;
        });

        // then
        assertThat(onEdt(() -> controller
                        .headerButton(new LayoutAction.Split(Orientation.ROW))
                        .isVisible()))
                .isFalse();
        assertThat(onEdt(() -> controller.headerButton(new LayoutAction.Zoom()).isVisible()))
                .isFalse();
        assertThat(onEdt(() -> controller.headerButton(new LayoutAction.Close()).isVisible()))
                .isTrue();
        assertThat(onEdt(() -> controller.moreButton().isVisible())).isTrue();

        // when: 마우스를 머리줄에 올린다
        onEdt(() -> {
            JComponent header = controller.header();
            header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_ENTERED, 0, 0, 5, 5, 0, false));
            return null;
        });

        // then
        assertThat(onEdt(() -> controller
                        .headerButton(new LayoutAction.Split(Orientation.ROW))
                        .isVisible()))
                .isTrue();
        assertThat(onEdt(() -> controller.headerButton(new LayoutAction.Zoom()).isVisible()))
                .isTrue();

        // when: 포커스 창이 된다
        host.focused = true;
        onEdt(() -> {
            JComponent header = controller.header();
            header.dispatchEvent(new MouseEvent(header, MouseEvent.MOUSE_EXITED, 0, 0, -5, -5, 0, false));
            controller.workspaceFocusChanged();
            return null;
        });

        // then
        assertThat(onEdt(() -> controller
                        .headerButton(new LayoutAction.Split(Orientation.COLUMN))
                        .isVisible()))
                .isTrue();
    }

    @Test
    @DisplayName("머리줄 더블클릭은 줌을 알린다, 한 번 클릭은 알리지 않는다(#149)")
    void headerDoubleClickRequestsZoom() {
        // when
        onEdt(() -> {
            click(controller.header(), 1, MouseEvent.BUTTON1, false);
            click(controller.header(), 2, MouseEvent.BUTTON1, false);
            return null;
        });

        // then
        assertThat(host.layout).containsExactly(new LayoutAction.Zoom());
    }

    @Test
    @DisplayName("머리줄 우클릭은 이 창의 셸과 함께 메뉴를 요청한다 — 실행 중이면 그 셸, 기동 전이면 비어 있다(#149)")
    void headerRightClickRequestsMenu() {
        // given: 기동 전
        onEdt(() -> {
            click(controller.header(), 1, MouseEvent.BUTTON3, true);
            return null;
        });

        // when: 셸이 뜬 뒤
        startAndConnect();
        onEdt(() -> {
            click(controller.header(), 1, MouseEvent.BUTTON3, true);
            return null;
        });

        // then
        assertThat(host.menus).containsExactly(Optional.empty(), Optional.of(PaneFixtures.CMD));
        assertThat(host.layout).isEmpty();
    }

    @Test
    @DisplayName("머리줄 왼쪽 손잡이(≡)와 머리줄 · 경로 글자가 끌기 손잡이다 — 손잡이는 툴팁 · 이동 커서를 갖는다(#151)")
    void headerOffersDragHandles() {
        // when
        List<JComponent> handles = onEdt(controller::dragHandles);
        JComponent grip = onEdt(controller::grip);

        // then
        assertThat(handles).contains(grip, controller.header());
        String tooltip = onEdt(grip::getToolTipText);
        // 긴 문장이라 툴팁 폭에서 줄을 바꾼다 — 줄바꿈을 지우고 본다
        assertThat(tooltip.replaceAll("</?html>", "").replace("<br>", " "))
                .isEqualTo("끌어서 옮기기 — 다른 창의 가장자리에 놓으면 그쪽으로, 가운데에 놓으면 교환. " + "탭에 놓으면 그 탭으로, + 나 오른쪽 여백에 놓으면 새 탭으로");
        assertThat(onEdt(() -> grip.getCursor().getType())).isEqualTo(java.awt.Cursor.MOVE_CURSOR);
    }

    @Test
    @DisplayName("손잡이를 두 번 눌러도 머리줄처럼 줌을 알린다 — 끌지 않은 클릭은 그대로다(#151)")
    void gripDoubleClickZooms() {
        // when
        onEdt(() -> {
            click(controller.grip(), 2, MouseEvent.BUTTON1, false);
            return null;
        });

        // then
        assertThat(host.layout).containsExactly(new LayoutAction.Zoom());
    }

    // 누름 · 뗌 · 클릭을 차례로 보낸다. 팝업 트리거는 누름에만 싣는다(뗌에서 또 띄우지 않게)
    private static void click(JComponent target, int count, int button, boolean popup) {
        long now = System.currentTimeMillis();
        int mask = button == MouseEvent.BUTTON3 ? InputEvent.BUTTON3_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK;
        target.dispatchEvent(new MouseEvent(target, MouseEvent.MOUSE_PRESSED, now, mask, 5, 5, count, popup, button));
        target.dispatchEvent(new MouseEvent(target, MouseEvent.MOUSE_RELEASED, now, 0, 5, 5, count, false, button));
        target.dispatchEvent(new MouseEvent(target, MouseEvent.MOUSE_CLICKED, now, 0, 5, 5, count, false, button));
    }

    private void startAndConnect() {
        onEdt(() -> {
            controller.start();
            return null;
        });
        drain();
        assertThat(onEdt(controller::state)).isInstanceOf(PaneState.Running.class);
    }

    /** 창(root)에 묶인 키 동작을 실행한다 — 포커스가 창 안 어디에 있든 받는 바인딩이어야 한다. */
    private void press(String key) {
        onEdt(() -> {
            JComponent root = controller.component();
            Object name = root.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                    .get(KeyStroke.getKeyStroke(key));
            assertThat(name).as(key + " 바인딩").isNotNull();
            Action action = root.getActionMap().get(name);
            action.actionPerformed(null);
            return null;
        });
    }

    private void drain() {
        for (int round = 0; round < 100; round++) {
            boolean ran = ui.runAllOnEdt() | background.runAll();
            if (!ran) {
                return;
            }
        }
        throw new AssertionError("executor 가 비지 않는다");
    }

    private static <T> T onEdt(ThrowingSupplier<T> body) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(body.get());
                } catch (Throwable e) {
                    failure.set(e);
                }
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private static final class QueueExecutor implements Executor {
        private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }

        boolean runAll() {
            boolean ran = false;
            Runnable task;
            while ((task = tasks.poll()) != null) {
                task.run();
                ran = true;
            }
            return ran;
        }

        boolean runAllOnEdt() {
            return onEdt(this::runAll);
        }
    }

    private static final class FakeSessions implements StartSessionUseCase {
        final List<ScriptedTerminalStream> streams = new CopyOnWriteArrayList<>();
        final List<TerminalSession> restarts = new CopyOnWriteArrayList<>();
        final List<StartRequest> requests = new CopyOnWriteArrayList<>();
        volatile Optional<ProfileResolution.Choose> choiceOnRemembered = Optional.empty();
        volatile boolean noShell;
        // 켜면 스트림이 닫혀도 세션 종료는 finishExit 로 알릴 때까지 오지 않는다
        volatile boolean lateExits;
        final List<java.util.concurrent.CompletableFuture<TerminalSession>> exits = new CopyOnWriteArrayList<>();
        final AtomicInteger starts = new AtomicInteger();
        final java.util.concurrent.atomic.AtomicBoolean failNextStart = new java.util.concurrent.atomic.AtomicBoolean();

        @Override
        public Result<StartedSession, StartFailure> start(StartRequest request) {
            starts.incrementAndGet();
            requests.add(request);
            if (noShell) {
                return Result.err(new StartFailure.NoShellAvailable());
            }
            if (request.profile().isEmpty() && choiceOnRemembered.isPresent()) {
                return Result.err(new StartFailure.ChoiceRequired(choiceOnRemembered.get(), List.of()));
            }
            if (failNextStart.getAndSet(false)) {
                throw new IllegalStateException("주입된 기동 예외");
            }
            return Result.ok(launch());
        }

        @Override
        public Result<StartedSession, StartFailure> restart(PaneId pane, TerminalSession exited, TerminalSize size) {
            restarts.add(exited);
            return Result.ok(launch());
        }

        private StartedSession launch() {
            ScriptedTerminalStream stream = new ScriptedTerminalStream(streams.size() + 1);
            streams.add(stream);
            if (!lateExits) {
                return PaneFixtures.started(stream, List.of());
            }
            java.util.concurrent.CompletableFuture<TerminalSession> exit =
                    new java.util.concurrent.CompletableFuture<>();
            exits.add(exit);
            TerminalSession running = PaneFixtures.running(PaneFixtures.CMD);
            return new StartedSession(running, stream, exit, List.of());
        }

        /** {@code index} 번째로 띄운 셸이 {@code code} 로 끝났다고 알린다. */
        void finishExit(int index, int code) {
            exits.get(index)
                    .complete(PaneFixtures.running(PaneFixtures.CMD)
                            .exited(code)
                            .value()
                            .orElseThrow());
        }
    }

    private static final class FakeProfiles implements ListProfilesUseCase {
        final List<ShellProfile> shells;
        final AtomicInteger calls = new AtomicInteger();

        FakeProfiles(List<ShellProfile> shells) {
            this.shells = List.copyOf(shells);
        }

        @Override
        public List<ShellProfile> list() {
            calls.incrementAndGet();
            return shells;
        }
    }

    private record FilesAsked(List<Path> files, ShellProfile shell) {}

    private static final class RecordingHost implements PaneController.Host {
        volatile boolean focused = true;
        final List<Component> menuInvokers = new CopyOnWriteArrayList<>();
        final AtomicInteger removed = new AtomicInteger();
        final AtomicInteger focusGained = new AtomicInteger();
        final List<LayoutAction> layout = new CopyOnWriteArrayList<>();
        final List<Optional<ShellProfile>> menus = new CopyOnWriteArrayList<>();

        @Override
        public void layoutRequested(LayoutAction action) {
            layout.add(action);
        }

        @Override
        public void menuRequested(Optional<ShellProfile> shell, Component invoker, int x, int y) {
            menus.add(shell);
            menuInvokers.add(invoker);
        }

        @Override
        public boolean focused() {
            return focused;
        }

        @Override
        public void focusGained() {
            focusGained.incrementAndGet();
        }

        final List<String> notices = new CopyOnWriteArrayList<>();
        final List<FilesAsked> filesAsked = new CopyOnWriteArrayList<>();
        volatile String filesText = "";

        @Override
        public Optional<String> filesText(List<Path> files, ShellProfile shell) {
            filesAsked.add(new FilesAsked(files, shell));
            return Optional.of(filesText);
        }

        @Override
        public void viewChanged(TabTitle.Auto tabTitle, String status) {}

        @Override
        public void notify(List<Notice> messages) {
            for (Notice message : messages) {
                notices.add(message.text());
            }
        }

        @Override
        public void removed() {
            removed.incrementAndGet();
        }
    }
}
