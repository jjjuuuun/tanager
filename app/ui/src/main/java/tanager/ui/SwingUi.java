package tanager.ui;

import com.formdev.flatlaf.FlatLaf;
import java.awt.Component;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import tanager.application.platform.OsInfo;
import tanager.application.platform.PlatformSelectionError;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.AppEvents;
import tanager.application.port.in.ApplyThemeUseCase;
import tanager.application.port.in.CheckMissingPathsUseCase;
import tanager.application.port.in.CheckToolVersionsUseCase;
import tanager.application.port.in.ColorSchemesUseCase;
import tanager.application.port.in.ImportConversationsUseCase;
import tanager.application.port.in.ListProfilesUseCase;
import tanager.application.port.in.ManageHistoryUseCase;
import tanager.application.port.in.OpenPaneUseCase;
import tanager.application.port.in.PasteFilesUseCase;
import tanager.application.port.in.QueryArtifactsUseCase;
import tanager.application.port.in.QueryHistoryTreeUseCase;
import tanager.application.port.in.QueryToolDataUseCase;
import tanager.application.port.in.QueryToolkitUseCase;
import tanager.application.port.in.RecordWindowStateUseCase;
import tanager.application.port.in.ResumeConversationUseCase;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.in.SettingsUseCase;
import tanager.application.port.in.ShellExecutablesUseCase;
import tanager.application.port.in.StartSessionUseCase;
import tanager.application.port.in.WatchContextUseCase;
import tanager.application.port.in.WatchResourcesUseCase;
import tanager.application.port.in.WatchUsageUseCase;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.UiLanguage;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.RunningTask;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.PaneId;
import tanager.domain.workspace.WindowState;
import tanager.domain.workspace.Workspace;
import tanager.ui.files.TitleTracker;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.font.TerminalFonts;
import tanager.ui.i18n.Msg;
import tanager.ui.i18n.NoticeText;
import tanager.ui.ime.ImeKeeper;
import tanager.ui.measure.Measurement;
import tanager.ui.motion.Motion;
import tanager.ui.settings.SettingsWindow;
import tanager.ui.terminal.TerminalSettings;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftTheme;
import tanager.ui.trace.InputTrace;

/**
 * Swing 화면의 입구. 조립 루트(app/bootstrap)만 부른다. 소프트 테마(설정 + OS 를 따라 실행 중에도 바뀜, #185) · 번들 D2Coding · 분할한
 * 터미널 창들(ADR-0011 · 0016).
 */
public final class SwingUi {
    private static final System.Logger LOG = System.getLogger(SwingUi.class.getName());

    private SwingUi() {}

    /**
     * 화면 글자 언어를 정한다(#302, ADR-0017 개정). 화면 글자를 처음 쓰기 전 · Swing 컴포넌트를 만들기 전에 한 번 부른다 — 글자 모음은 처음 쓸 때
     * 언어를 정하고 실행 중에는 바꾸지 않는다. 표시 범주(DISPLAY)와 Swing 기본 대화 상자 글자만 바꾸고 숫자 · 날짜 형식은 그대로 둔다.
     */
    public static void useLocale(Locale locale) {
        Objects.requireNonNull(locale, "locale");
        Locale.setDefault(Locale.Category.DISPLAY, locale);
        JComponent.setDefaultLocale(locale);
    }

    /** 입력 진단(#323)을 켠다. 실행 옵션으로만 켜고 앱이 끝날 때까지 돈다. 어느 스레드에서나 부른다. */
    public static void traceInput() {
        SwingUtilities.invokeLater(InputTrace::start);
    }

    /**
     * EDT 에서 메인 창을 띄우고 {@code initial} 의 창마다 셸을 연다(기억한 셸이 없으면 셸 선택 화면). {@code events} 의 저장소 알림은 상태줄에 보인다.
     *
     * @param panes 창 닫기 · 포커스 · 분할 · 크기 · 줌 · 교환(키보드 · 마우스, #148)
     * @param settings 지금 설정 · 설정 파일 · 바로 적용(FR-CFG-03, #274). 바뀐 설정은 {@code events} 의 SettingsChanged 로 온다
     * @param registry 설정 창(Ctrl+,, #274)이 화면을 만드는 섹션 · 항목 목록
     * @param schemes 사용자 터미널 색 구성표 — 시작할 때 읽어 터미널 색에 쓰고, 설정 창이 가져온다(#274)
     * @param executables 설정 창의 셸 실행 파일 칸(#328)
     * @param resources 상태줄 오른쪽의 리소스 표시(#187 · #188). 창을 띄울 때 구독하고 끝낼 때 해제한다
     * @param missingPaths 창이 활성화되면 사라진 이력 경로를 다시 확인한다(FR-HIS-08, #186)
     * @param conversations 창이 활성화되면 오래된 이전 대화 기록을 다시 읽는다(FR-TK-09, #215)
     * @param resume 사이드바 대화의 이어서 하기 · 폴더의 {@code claude --continue}(FR-TK-09, #219)
     * @param toolkit 도구함 패널의 조회(#217). 사이드바 선택 · 창 포커스 · cd 를 따라 묻는다
     * @param toolVersions 도구함 위 AI 도구 최소 버전 안내(#392)
     * @param usage 레일 아이콘의 Claude Code 사용률(FR-TK-11, #326). 창을 띄울 때 구독하고 끝낼 때 해제한다
     * @param contexts 창 머리줄의 Claude Code 컨텍스트 사용률(#376). 창을 띄울 때 구독하고 끝낼 때 해제한다
     * @param artifacts 산출물 화면의 조회(FR-TK-12, #330). 화면이 보이는 동안에만 묻는다
     * @param toolData Claude 데이터 화면의 조회(FR-TK-13, #330). 화면이 보이는 동안에만 묻는다
     * @param filePaste 탐색기에서 복사하거나 끌어 놓은 파일을 창의 셸 형식 경로로(FR-SES-05, #384)
     * @param appearance 지금 쓸 테마 · 움직임(설정 + OS, #184). 시작 테마로 깔고, 바뀌면 화면 · 모든 터미널에 바로 쓴다(#185). 창이 활성화될 때
     *     OS 값을 다시 읽게 한다. 움직임을 끄면 전환 효과 없이 바로 바뀐다(FR-UI-04)
     * @param startLanguage 이번 실행이 시작할 때 고른 화면 언어(#302). 설정 창이 다른 언어가 설정되면 "다시 시작하면 적용됩니다" 를 보인다
     * @param initial 처음 그릴 작업 공간 — 시작 때 복원한 탭 · 분할 · 창별 명세 · 포커스(#179). 창마다 명세대로 셸을 띄운다
     * @param windowState 메인 창의 자리 · 크기 · 최대화 · 사이드바를 기록한다(#180). 바뀌면 작업 공간과 같이 1초 안에 저장된다
     * @param initialWindow 시작 때 복원한 창 상태. 저장된 자리가 지금 모니터들에 보이지 않으면 주 모니터의 기본 자리에 띄운다
     * @param measurement 측정 모드(#222). 꺼져 있으면 {@link Measurement#OFF} — 창을 띄운 뒤 켜진 측정을 시작한다
     * @param osInfo 정보 창(#319)에 보일 OS. 외부 명령을 쓸 수 있어 EDT 밖에서, 정보 창을 열 때마다 부른다
     * @param onShutdown 앱을 끝낼 때 셸을 닫은 뒤 EDT 밖에서 한 번 부른다(미저장 이력 저장 등, ADR-0011). 끝나면 프로세스를 끝낸다
     */
    public static void showMainWindow(
            StartSessionUseCase sessions,
            ListProfilesUseCase profiles,
            QueryHistoryTreeUseCase historyTree,
            ManageHistoryUseCase historyManager,
            PaneCommands panes,
            OpenPaneUseCase open,
            SettingsUseCase settings,
            SettingsRegistry registry,
            ColorSchemesUseCase schemes,
            ShellExecutablesUseCase executables,
            AppEvents events,
            WatchResourcesUseCase resources,
            CheckMissingPathsUseCase missingPaths,
            ImportConversationsUseCase conversations,
            ResumeConversationUseCase resume,
            QueryToolkitUseCase toolkit,
            CheckToolVersionsUseCase toolVersions,
            WatchUsageUseCase usage,
            WatchContextUseCase contexts,
            QueryArtifactsUseCase artifacts,
            QueryToolDataUseCase toolData,
            PasteFilesUseCase filePaste,
            ApplyThemeUseCase appearance,
            UiLanguage startLanguage,
            Workspace initial,
            RecordWindowStateUseCase windowState,
            WindowState initialWindow,
            Measurement measurement,
            Supplier<OsInfo> osInfo,
            Runnable onShutdown) {
        Objects.requireNonNull(measurement, "measurement");
        Objects.requireNonNull(startLanguage, "startLanguage");
        // 창을 만들기 전에 구독한다 — 이력 불러오기 알림이 창보다 먼저 올 수 있다. 창은 앱과 수명이 같아 해제하지 않는다
        NoticeInbox inbox = new NoticeInbox();
        events.subscribeOnUi(event -> Notices.messageOf(event).ifPresent(inbox::accept));
        // 셸이 알린 경로를 그 창의 머리줄 · 상태줄로(#82). 콜백과 창 만들기 모두 EDT 에서 돈다 — 창이 생기기 전 보고는 받을 창이 없다
        AtomicReference<MainWindow> shown = new AtomicReference<>();
        // 창이 생기기 전에 온 설정은 들고 있다가 창을 만들 때 넣는다(#183)
        AtomicReference<AppConfig> latestSettings = new AtomicReference<>();
        // 산출물 · 데이터 화면의 대화 이름 — 대화 목록과 Tanager 표시 정보(#377)를 합친다(#408). 콜백과 창 만들기 모두 EDT 다
        TitleTracker titles = new TitleTracker();
        // 창별 대화(#386)는 복원 때 창보다 먼저 올 수 있다 — 기다림 표시(#375)가 대화 줄을 찾을 때 쓴다
        AtomicReference<Map<PaneId, ConversationRef>> latestPaneConversations = new AtomicReference<>(Map.of());
        // 창이 생기기 전에 온 실행 중인 일(#378) — 창을 만들면 넘긴다
        AtomicReference<Map<ConversationRef, List<RunningTask>>> latestTasks = new AtomicReference<>(Map.of());
        // 고른 터미널 색 구성표 · 설정 창도 창과 같이 EDT 에서 만들고, 그 전에 온 설정은 만들 때 넣는다(#274)
        AtomicReference<LiveSchemes> liveSchemes = new AtomicReference<>();
        AtomicReference<SettingsWindow> settingsWindow = new AtomicReference<>();
        events.subscribeOnUi(event -> {
            // 창 배치는 StateActor 가 정하고 화면은 따라 그린다(#89). 마지막 창이 닫히면 빈 화면을 보인다(#291)
            if (event instanceof AppEvent.LayoutChanged(Workspace workspace)) {
                Optional.ofNullable(shown.get()).ifPresent(window -> window.layoutChanged(workspace));
            }
            if (event instanceof AppEvent.LastPaneClosed) {
                Optional.ofNullable(shown.get()).ifPresent(MainWindow::lastPaneClosed);
            }
            // 키 재정의는 다시 시작하지 않고 바로 쓴다(#183)
            if (event instanceof AppEvent.SettingsChanged(AppConfig config)) {
                latestSettings.set(config);
                Optional.ofNullable(shown.get()).ifPresent(window -> window.settingsChanged(config));
                Optional.ofNullable(liveSchemes.get()).ifPresent(live -> live.settingsChanged(config.terminal()));
                Optional.ofNullable(settingsWindow.get()).ifPresent(window -> window.settingsChanged(config));
            }
            if (event instanceof AppEvent.SessionCwdChanged(PaneId pane, WorkspacePath cwd)) {
                Optional.ofNullable(shown.get()).ifPresent(window -> window.cwdChanged(pane, cwd));
            }
            // 산출물 화면의 대화 이름(#330) — 사이드바에서 바꾼 이름 · 보관도(#408). 창이 생기기 전에 온 것은 만들 때 넣는다
            titles.accept(event)
                    .ifPresent(
                            next -> Optional.ofNullable(shown.get()).ifPresent(window -> window.titlesChanged(next)));
            if (event instanceof AppEvent.SessionsChanged(var live)) {
                Optional.ofNullable(shown.get()).ifPresent(MainWindow::sessionsChanged);
                // 셸이 끝나거나 창이 닫혀 풀린 기다림(#375)
                Optional.ofNullable(shown.get()).ifPresent(window -> window.awaitingChanged(live.awaitingInput()));
            }
            if (event instanceof AppEvent.AwaitingInputChanged(var awaiting)) {
                Optional.ofNullable(shown.get()).ifPresent(window -> window.awaitingChanged(awaiting));
            }
            // 실행 중인 대화가 돌리는 일(#378)
            if (event instanceof AppEvent.RunningTasksChanged(var tasks)) {
                latestTasks.set(tasks);
                Optional.ofNullable(shown.get()).ifPresent(window -> window.runningTasksChanged(tasks));
            }
            if (event instanceof AppEvent.PaneConversationsChanged(var byPane)) {
                latestPaneConversations.set(byPane);
                Optional.ofNullable(shown.get()).ifPresent(window -> window.paneConversationsChanged(byPane));
            }
            // 사이드바는 이력 · 환경 순서 · 대화(실행 중인 것 포함, #322)가 바뀌면 다시 투영한다(#84 · #215). 몰리면 한 번만 그린다
            if (event instanceof AppEvent.HistoryChanged
                    || event instanceof AppEvent.EnvironmentsChanged
                    || event instanceof AppEvent.MissingPathsChanged
                    || event instanceof AppEvent.ConversationsChanged
                    || event instanceof AppEvent.RunningConversationsChanged) {
                Optional.ofNullable(shown.get()).ifPresent(MainWindow::historyChanged);
            }
        });
        SwingUtilities.invokeLater(() -> {
            // 화면 캡처 등으로 나갔다 와도 한글 입력을 지킨다(#323 · #365)
            ImeKeeper.start();
            List<String> warnings = new ArrayList<>();
            // 글꼴이 없어도 창은 띄운다 — 논리 글꼴 Monospaced 로 대신하고 상태줄에 알린다
            TerminalFontSet fonts = TerminalFonts.registerBundled().fold(set -> set, error -> {
                warnings.add(Msg.APP_FONT_FALLBACK.text(error));
                return TerminalFontSet.fallback();
            });
            SoftTheme startTheme = SoftTheme.of(appearance.current().theme());
            if (!installTheme(startTheme)) {
                showFatalAndExit(Msg.APP_THEME_FAILED.text());
                return;
            }
            TerminalSettings terminal = new TerminalSettings(fonts, JediTermColors.of(startTheme));
            // 고른 색 구성표는 지금 깔린 테마 기준이다 — 테마는 아래에서 만든다
            AtomicReference<LiveTheme> themeShown = new AtomicReference<>();
            LiveSchemes terminalSchemes = new LiveSchemes(
                    terminal,
                    () -> Optional.ofNullable(themeShown.get())
                            .map(LiveTheme::current)
                            .orElse(startTheme));
            liveSchemes.set(terminalSchemes);
            Optional.ofNullable(latestSettings.get())
                    .ifPresent(config -> terminalSchemes.settingsChanged(config.terminal()));
            // 전환을 시작할 때마다 지금 값을 읽는다 — 실행 중 바뀐 OS · 설정을 다시 시작하지 않고 따른다(#249)
            Supplier<Motion> motion =
                    () -> Motion.fromTheme(appearance.current().animations());
            Executor background =
                    task -> Thread.ofVirtual().name("tanager-session-start").start(task);
            MainWindow window = new MainWindow(
                    sessions,
                    profiles,
                    historyTree,
                    historyManager,
                    panes,
                    open,
                    settings,
                    resources,
                    missingPaths,
                    conversations,
                    resume,
                    toolkit,
                    toolVersions,
                    usage,
                    contexts,
                    artifacts,
                    toolData,
                    filePaste,
                    onShutdown,
                    terminal,
                    motion,
                    background,
                    initial,
                    windowState,
                    initialWindow,
                    measurement,
                    osInfo);
            shown.set(window);
            Optional.ofNullable(latestSettings.get()).ifPresent(window::settingsChanged);
            window.titlesChanged(titles.current());
            window.paneConversationsChanged(latestPaneConversations.get());
            window.runningTasksChanged(latestTasks.get());
            SettingsWindow settingsFrame = new SettingsWindow(
                    new SettingsWindow.Services(
                            registry,
                            settings,
                            schemes,
                            profiles,
                            executables,
                            Map.of(ConfigPath.of("appearance", "language"), new JsonValue.Text(startLanguage.name())),
                            terminalSchemes::preview,
                            terminalSchemes::userSchemes,
                            background,
                            SwingUtilities::invokeLater),
                    window.frame());
            settingsWindow.set(settingsFrame);
            Optional.ofNullable(latestSettings.get()).ifPresent(settingsFrame::settingsChanged);
            window.settingsWindow(settingsFrame::show);
            settingsFrame.loadSchemes();
            window.show(warnings);
            measurement.start();
            inbox.attach(window::notifyRecurring);
            // 창을 띄운 뒤 구독한다 — 앱과 수명이 같아 해제하지 않는다. 구독 전에 바뀐 값은 current() 로 한 번 맞춘다
            LiveTheme theme = new LiveTheme(
                    startTheme,
                    terminal,
                    new SnapshotFade(),
                    () -> List.<Component>of(Window.getWindows()),
                    window::themeChanged,
                    terminalSchemes::colorsFor);
            themeShown.set(theme);
            appearance.subscribe(theme::apply);
            theme.apply(appearance.current());
            window.whenActivated(appearance::refresh);
        });
    }

    /** 플랫폼을 고르지 못해 시작할 수 없음을 알리고 끝낸다. */
    public static void showFatalAndExit(PlatformSelectionError error) {
        showFatalAndExit(NoticeText.DEFAULT.of(error));
    }

    /** 시작할 수 없는 오류를 알리고 끝낸다. */
    private static void showFatalAndExit(String message) {
        SwingUtilities.invokeLater(() -> {
            installTheme(SoftTheme.DARK);
            JOptionPane.showMessageDialog(null, message, Msg.APP_CANNOT_START.text(), JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        });
    }

    // FlatLaf.setup 은 실패하면 예외 대신 false 를 준다
    private static boolean installTheme(SoftTheme theme) {
        boolean installed = FlatLaf.setup(theme.lookAndFeel());
        if (!installed) {
            LOG.log(System.Logger.Level.WARNING, "소프트 테마를 설치하지 못했다: {0}", theme);
        }
        return installed;
    }
}
