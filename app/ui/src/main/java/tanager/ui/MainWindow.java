package tanager.ui;

import com.formdev.flatlaf.FlatLaf;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ChangeListener;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import tanager.application.platform.OsInfo;
import tanager.application.port.in.ArtifactReport;
import tanager.application.port.in.CheckMissingPathsUseCase;
import tanager.application.port.in.CheckToolVersionsUseCase;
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
import tanager.application.port.in.Reopened;
import tanager.application.port.in.ResumeConversationUseCase;
import tanager.application.port.in.SettingsUseCase;
import tanager.application.port.in.StartSessionUseCase;
import tanager.application.port.in.ToolDataReport;
import tanager.application.port.in.WatchContextUseCase;
import tanager.application.port.in.WatchResourcesUseCase;
import tanager.application.port.in.WatchUsageUseCase;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.OpenPlacement;
import tanager.application.port.out.Subscription;
import tanager.application.port.out.ThemeMode;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.RunningTask;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.layout.DropZone;
import tanager.domain.layout.Orientation;
import tanager.domain.layout.Ratio;
import tanager.domain.layout.SplitPath;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.Result;
import tanager.domain.shared.TabId;
import tanager.domain.toolkit.ContextUsage;
import tanager.domain.workspace.PaneSpec;
import tanager.domain.workspace.Tab;
import tanager.domain.workspace.WindowState;
import tanager.domain.workspace.Workspace;
import tanager.ui.brand.AppIcon;
import tanager.ui.chrome.AboutText;
import tanager.ui.chrome.ActivityRail;
import tanager.ui.chrome.AppMenuBar;
import tanager.ui.chrome.AppMenus;
import tanager.ui.chrome.ConfirmDialog;
import tanager.ui.chrome.EmptyView;
import tanager.ui.chrome.MenuKeys;
import tanager.ui.chrome.ShellChooser;
import tanager.ui.chrome.ShellTips;
import tanager.ui.chrome.SidebarView;
import tanager.ui.files.ChangeWindow;
import tanager.ui.files.ConversationTitles;
import tanager.ui.files.FileNode;
import tanager.ui.files.FileOpening;
import tanager.ui.files.FileTreeController;
import tanager.ui.files.FileTreePanel;
import tanager.ui.html.Html;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;
import tanager.ui.i18n.NoticeText;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.KeyHelp;
import tanager.ui.keys.KeyInput;
import tanager.ui.keys.KeyProblem;
import tanager.ui.keys.KeyProblemText;
import tanager.ui.keys.KeyRoute;
import tanager.ui.keys.Keymap;
import tanager.ui.keys.LayoutAction;
import tanager.ui.keys.LiveKeymap;
import tanager.ui.keys.TabAction;
import tanager.ui.layout.LayoutView;
import tanager.ui.layout.PaneDiff;
import tanager.ui.layout.PaneMenu;
import tanager.ui.layout.PaneMinimum;
import tanager.ui.layout.ShellMenu;
import tanager.ui.measure.Measurement;
import tanager.ui.measure.PaneMeter;
import tanager.ui.motion.Motion;
import tanager.ui.notice.Notice;
import tanager.ui.notice.NoticeLevel;
import tanager.ui.notice.NoticeView;
import tanager.ui.palette.CommandPalette;
import tanager.ui.palette.MenuCommands;
import tanager.ui.pane.PaneController;
import tanager.ui.sidebar.FindQuery;
import tanager.ui.sidebar.SidebarPanel;
import tanager.ui.status.PrefixIndicator;
import tanager.ui.status.ResourceStatus;
import tanager.ui.tabs.TabBar;
import tanager.ui.tabs.TabTitle;
import tanager.ui.tabs.TitleBar;
import tanager.ui.tabs.TitleSearch;
import tanager.ui.terminal.TerminalSettings;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Spacing;
import tanager.ui.theme.Themed;
import tanager.ui.toolkit.ToolkitCommands;
import tanager.ui.toolkit.ToolkitController;
import tanager.ui.toolkit.ToolkitFold;
import tanager.ui.toolkit.ToolkitPanel;
import tanager.ui.toolkit.ToolkitTarget;
import tanager.ui.toolkit.VersionNotice;
import tanager.ui.usage.UsageView;

/**
 * 메인 창(창 구성 A, #273 · #287): 제목 표시줄(로고 · 메뉴 · 가운데 찾기) · 왼쪽 레일 · 사이드바(작업 폴더 · 도구함(#217)을 한 자리에서 바꿔 보인다)
 * · 탭 줄 · 분할한 터미널 창들(#89) 또는 빈 화면(#291) · 상태줄. EDT 에서만 만진다.
 *
 * <p>앱 종료 순서(ADR-0011): 셸 닫기(기동 중이면 기동이 끝난 뒤) → 창 dispose(바로 사라진다) → 비데몬 스레드가 앱 종료 훅(남은 명령 처리 ·
 * 미저장 이력 저장 최대 2초)을 데몬 스레드에서 돌리고 기한까지만 기다림 → 셸 종료 대기 → {@code System.exit(0)}. 훅과 셸 대기는 닫은 때부터 4초 안에 끝내고, 훅이
 * 멈추거나 Error 가 나도 끝낸다({@link ExitSequence}).
 */
final class MainWindow {
    private static final System.Logger LOG = System.getLogger(MainWindow.class.getName());
    private static final int WIDTH = 1200;
    private static final int HEIGHT = 800;
    private static final int MIN_WIDTH = 640;
    private static final int MIN_HEIGHT = 400;
    private static final int GAP = 6;
    private static final int STATUS_HEIGHT = 28;
    // 좁은 창에서도 상태줄 왼쪽(환경 · 경로)이 이만큼은 남게 리소스 항목을 숨긴다(#188)
    private static final int STATUS_LEFT_RESERVE = 200;
    // 경계선을 끌어도 창이 이보다 작아지지 않는다(FR-LAY-11, SDD §5.3)
    private static final int MIN_COLUMNS = 20;
    private static final int MIN_ROWS = 5;
    // pty 어댑터는 close 뒤 3초 유예하고 남은 자손을 강제 종료한다(그 뒤에야 루트의 onExit 가 완료될 수 있다). 그보다 길게
    // 기다려 강제 종료 경로까지 덮는다. 루트가 유예 안에 끝나면 자손 정리 스레드(어댑터의 가상 스레드)가 System.exit 와
    // 경합할 수 있다 — 포트에 "정리 끝" 신호가 없어서 남은 한계다(ADR-0011)
    private static final long EXIT_WAIT_SECONDS = 4;

    private final JFrame frame = new JFrame("Tanager");
    private final JLabel statusLeft = new JLabel();
    private final JPanel statusBar = new JPanel(new BorderLayout());
    private final ResourceStatus resourceStatus;
    private Optional<Subscription> resourceFeed = Optional.empty();
    // 지금 쓰는 키 표. 설정이 바뀌면 다시 시작하지 않고 바꾼다(#183)
    private final LiveKeymap keys = new LiveKeymap();
    // prefix 모드 중에만 상태줄 왼쪽에 보인다(FR-LAY-08, #193)
    private final PrefixIndicator prefixIndicator = new PrefixIndicator();
    // 터미널보다 먼저 보는 키의 판정: prefix 모드 → 키 표(#148 · #183 · #193)
    private final ShortcutKeys shortcutKeys =
            new ShortcutKeys(keys.current(), InstantSource.system(), Coalescer.Timer.swing(), prefixIndicator::show);
    // 창 ID → 컨트롤러(트리의 창 순서). 작업 공간(StateActor)의 사본만 들고, 바꾸는 일은 유스케이스로 한다(#89)
    private final Map<PaneId, PaneController> panes = new LinkedHashMap<>();
    private final Map<PaneId, View> views = new HashMap<>();
    private Workspace workspace;
    private final LayoutView layout;
    // 마지막 창을 닫은 뒤의 빈 화면(#291). 터미널 자리를 카드로 바꿔 보인다 — 앱은 켜진 채 셸을 골라 새로 연다
    private final EmptyView emptyView;
    private final CardLayout paneCards = new CardLayout();
    private final JPanel paneSlot = new JPanel(paneCards);
    private static final String LAYOUT_CARD = "layout";
    private static final String EMPTY_CARD = "empty";
    // 빈 화면인가. 작업 공간은 닫은 창 하나를 그대로 들지만(탭 ≥1) 그 창의 컨트롤러는 없다 — 새 창이 생기는 LayoutChanged 로 끝난다
    private boolean vacant;
    // 제목 표시줄 탭(#181). 작업 공간의 탭 목록을 그리기만 하고 바꾸는 일은 유스케이스로 한다
    private final TabBar tabBar;
    // 가운데 찾기 상자(#255 · #273). 사이드바 폴더 찾기 칸을 품을 뿐 찾기 로직은 사이드바 것이다
    private final TitleSearch titleSearch;
    // 명령 팔레트(#275): 찾기 상자가 > 로 시작하면 상자 아래에 메뉴 막대와 같은 명령 목록을 띄운다
    private final CommandPalette palette;
    // 메뉴 막대(#273): 파일 · 편집 · 보기 · 터미널 · 도움말. 키는 Alt 를 혼자 눌렀다 뗄 때만 메뉴로 간다(MenuKeys)
    private final AppMenuBar menuBar;
    private MenuKeys menuKeys = MenuKeys.idle();
    private final ChangeListener menuWatcher = e -> menuSelectionChanged();
    // 왼쪽 레일(#273 · #287): 사이드바에 보이는 화면(작업 폴더 · 도구함)을 표시한다. 사이드바 상태가 바뀔 때마다 모양을 맞춘다
    private final ActivityRail rail;
    // 레일의 사용률 아이콘과 막대(#326)
    private final UsageView usageView;
    // 레일의 알림 아이콘과 카드(#391). 상태줄에 알림 문장을 쓰지 않고 여기에 쌓는다
    private final NoticeView noticeView;
    private Optional<Subscription> usageFeed = Optional.empty();
    // 창 머리줄의 컨텍스트 사용률(#376)
    private final WatchContextUseCase contexts;
    private Optional<Subscription> contextFeed = Optional.empty();
    private final SidebarPanel sidebar;
    private final SidebarSlot sidebarSlot;
    private final SidebarSplit sidebarSplit;
    private final ToolkitPanel toolkitPanel;
    private final ToolkitController toolkit;
    private final FileTreeController<ArtifactReport> artifacts;
    private final FileTreeController<ToolDataReport> toolData;
    // 창마다 마지막으로 안 cwd — 포커스가 옮기면 도구함이 그 창의 cwd 를 보인다(#217). 시작 경로로 시작해 셸이 알리면 바꾼다
    private final Map<PaneId, WorkspacePath> cwds = new HashMap<>();
    // Claude Code 가 입력을 기다리는 창 표시(#375)
    private final AwaitingMarks awaiting = new AwaitingMarks();
    private final WindowTracker windowTracker;
    private final PaneOpener opener;
    private final KeyEventDispatcher shortcuts = this::shortcut;
    private final Runnable onShutdown;
    private final StartSessionUseCase sessions;
    private final ListProfilesUseCase profiles;
    private final SettingsUseCase settingsFile;
    private final PaneCommands commands;
    // 셸 골라 열기 · 다시 열기 · 기본 셸 지정(#270). 머리줄 메뉴와 Ctrl+Shift+Space 팝업이 같이 쓴다
    private final ShellActions shellActions;
    private final TerminalSettings settings;
    private final Supplier<Motion> motion;
    private final Executor ui = SwingUtilities::invokeLater;
    private final Executor background;
    private final Measurement measurement;
    private final Supplier<OsInfo> osInfo;
    // 탐색기에서 복사하거나 끌어 놓은 파일을 창의 셸 형식 경로로(#384)
    private final PasteFilesUseCase filePaste;
    private boolean closing;
    // 설정 창(#274) — 비지 않으면 그 섹션을 연다(#302). 조립 전에는 설정 파일을 연다 — 창이 붙으면 settingsWindow 가 바꾼다
    private Consumer<Optional<String>> settingsWindowOpener = section -> openSettingsFile();

    MainWindow(
            StartSessionUseCase sessions,
            ListProfilesUseCase profiles,
            QueryHistoryTreeUseCase historyTree,
            ManageHistoryUseCase historyManager,
            PaneCommands commands,
            OpenPaneUseCase open,
            SettingsUseCase settingsFile,
            WatchResourcesUseCase resources,
            CheckMissingPathsUseCase missingPaths,
            ImportConversationsUseCase conversations,
            ResumeConversationUseCase resume,
            QueryToolkitUseCase toolkitQuery,
            CheckToolVersionsUseCase toolVersions,
            WatchUsageUseCase usage,
            WatchContextUseCase contexts,
            QueryArtifactsUseCase artifacts,
            QueryToolDataUseCase toolData,
            PasteFilesUseCase filePaste,
            Runnable onShutdown,
            TerminalSettings settings,
            Supplier<Motion> motion,
            Executor background,
            Workspace initial,
            RecordWindowStateUseCase windowState,
            WindowState window,
            Measurement measurement,
            Supplier<OsInfo> osInfo) {
        this.osInfo = Objects.requireNonNull(osInfo, "osInfo");
        this.filePaste = Objects.requireNonNull(filePaste, "filePaste");
        this.workspace = Objects.requireNonNull(initial, "initial");
        // 창을 만들기 전에 — 창마다 측정 고리를 단다(#222)
        this.measurement = Objects.requireNonNull(measurement, "measurement");
        this.onShutdown = Objects.requireNonNull(onShutdown, "onShutdown");
        this.settingsFile = Objects.requireNonNull(settingsFile, "settingsFile");
        Objects.requireNonNull(missingPaths, "missingPaths");
        Objects.requireNonNull(conversations, "conversations");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
        this.profiles = Objects.requireNonNull(profiles, "profiles");
        this.commands = Objects.requireNonNull(commands, "commands");
        this.shellActions = new ShellActions(commands.shells(), background, ui, this::notice);
        this.settings = Objects.requireNonNull(settings, "settings");
        this.motion = Objects.requireNonNull(motion, "motion");
        this.background = Objects.requireNonNull(background, "background");
        this.resourceStatus = new ResourceStatus(
                Objects.requireNonNull(resources, "resources"),
                Locale.getDefault(Locale.Category.DISPLAY),
                ZoneId.systemDefault());
        this.opener = new PaneOpener(Objects.requireNonNull(open, "open"), background, ui, this::notice);
        // 창의 머리줄 손잡이를 배치에 다므로 배치를 먼저 만든다(#151)
        this.layout = new LayoutView(
                workspace.tab().root(),
                GAP,
                this::paneMinimum,
                this::resizeTo,
                new LayoutView.Drops(this::movePane, opener::openAt, this::pasteFiles));
        this.tabBar = new TabBar(new Tabs(), motion);
        this.emptyView = new EmptyView(shell -> openShell(shell, ShellChooser.Target.NEW_TAB));
        emptyView.keysChanged(keys.current());
        // 창 머리줄을 탭 줄의 탭 위에 놓으면 그 탭으로, + 와 오른쪽 여백이면 새 탭으로 옮긴다(FR-LAY-12)
        layout.dropOutside(new TabDrop());
        // 복원한 모든 탭의 창을 만든다(#179). 활성 탭이 아닌 창은 LayoutView 가 숨긴다
        for (PaneId id : panesOf(workspace)) {
            panes.put(id, newPane(id));
            rememberStartDir(workspace, id);
        }
        this.sidebar = new SidebarPanel(historyTree, historyManager, ui);
        sidebar.onLeave(this::focusTerminal);
        sidebar.onCollapse(this::collapseSidebar);
        this.titleSearch = new TitleSearch(sidebar.searchField(), keys.current());
        // > 로 시작하면 명령 팔레트(#275)가 이어받는다. 폴더 글자를 치면 사이드바가 접혀 있어도 펼친다
        this.palette = new CommandPalette(
                sidebar.searchField(), List.of(() -> MenuCommands.of(menus(), this::menuCommand)), this::focusTerminal);
        titleSearch.onCommand(this::commandTyped);
        sidebar.searchField().getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                folderTyped();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {}

            @Override
            public void changedUpdate(DocumentEvent e) {}
        });
        this.menuBar = new AppMenuBar(this::menus, new MenuHandler());
        this.rail = new ActivityRail(new Rail());
        rail.themeShown(FlatLaf.isLafDark());
        this.contexts = Objects.requireNonNull(contexts, "contexts");
        this.usageView = new UsageView(
                Objects.requireNonNull(usage, "usage"),
                rail.usageButton(),
                motion,
                InstantSource.system(),
                Locale.getDefault(Locale.Category.DISPLAY),
                ZoneId.systemDefault(),
                ui,
                MainWindow::copy,
                notices -> notices.forEach(this::notice));
        this.noticeView = new NoticeView(
                rail.noticeButton(), motion, InstantSource.system(), ZoneId.systemDefault(), MainWindow::copy);
        sidebar.opener(opener);
        // 대화 더블클릭 · 메뉴의 이어서 하기(#219). 블로킹 호출은 백그라운드, 실패는 알림 아이콘으로(#391)
        sidebar.conversations(
                new ConversationOpener(Objects.requireNonNull(resume, "resume"), background, ui, this::notice));
        // 도구함(#217): 사이드바에서 고르거나 포커스 · cwd 가 바뀌면 컨트롤러가 묻고 패널이 그린다. 저장된 접기로 띄우기 전에 놓는다
        Objects.requireNonNull(toolkitQuery, "toolkitQuery");
        this.toolkitPanel = new ToolkitPanel(
                toolkitQuery,
                motion,
                ToolkitFold.fromIds(window.toolkitCollapsed()),
                InstantSource.system(),
                ZoneId.systemDefault());
        Coalescer.Timer timer = Coalescer.Timer.swing();
        // 도구함 위의 최소 버전 안내(#392): 도구함이 읽기를 시작할 때마다 그 환경을 묻는다(실제로 읽는 것은 환경마다 한 번)
        VersionNotice versionNotice =
                new VersionNotice(Objects.requireNonNull(toolVersions, "toolVersions"), ui, toolkitPanel::outdated);
        this.toolkit = new ToolkitController(toolkitQuery, ui, timer::after, screen -> {
            toolkitPanel.show(screen);
            versionNotice.screen(screen);
        });
        // 대화를 처음 읽는 동안 환경 · Claude 폴더 줄에 준비 중 표시(#387). 창과 수명이 같아 구독은 끊지 않는다
        sidebar.loading(motion, timer::after);
        conversations.watchReads(reads -> ui.execute(() -> sidebar.conversationReads(reads)));
        toolkitPanel.onRefresh(toolkit::refresh);
        toolkitPanel.onCollapse(this::collapseSidebar);
        // 동작 버튼(#218): 입력은 포커스 창으로, 열기는 OS 기본 편집기로(설정 열기와 같은 방식), 복사는 클립보드로
        toolkitPanel.actions(new ToolkitCommands(
                toolkitQuery,
                () -> toolkit.current().view(),
                new FocusedTerminal(),
                MainWindow::openWithDesktop,
                MainWindow::copy,
                background,
                ui,
                this::notice));
        sidebar.onSelect(scope -> target(new ToolkitTarget.Signal.Selected(scope)));
        // 산출물 · Claude 데이터(FR-TK-12 · 13, #330 · #353): 도구함과 같은 폴더(고른 대화가 있으면 그 대화)를 따라가고, 보이는 동안에만 읽는다
        Objects.requireNonNull(artifacts, "artifacts");
        FileTreePanel artifactPanel = new FileTreePanel(
                Msg.ARTIFACTS_TITLE.text(),
                true,
                motion,
                new FileActions(
                        artifacts::hostPath,
                        target ->
                                target.change().ifPresent(file -> ChangeWindow.open(frame, file, artifacts::change))));
        artifactPanel.onCollapse(this::collapseSidebar);
        this.artifacts = FileTreeController.artifacts(
                artifacts, artifactPanel, InstantSource.system(), ZoneId.systemDefault(), timer::after);
        Objects.requireNonNull(toolData, "toolData");
        FileTreePanel dataPanel = new FileTreePanel(
                Msg.DATA_TITLE.text(), true, motion, new FileActions(toolData::hostPath, target -> {}));
        dataPanel.onCollapse(this::collapseSidebar);
        this.toolData = FileTreeController.data(
                toolData, dataPanel, InstantSource.system(), ZoneId.systemDefault(), timer::after);
        // 작업 폴더와 도구함은 왼쪽 사이드바 한 자리에서 화면을 바꾼다(#287). 저장된 상태는 띄우기 전에 넣는다 — 띄운 뒤 접으면 셸 크기가 한 번 더
        // 바뀐다(#180)
        this.sidebarSlot = SidebarSlot.restored(
                Map.of(
                        SidebarView.FOLDERS,
                        sidebar.component(),
                        SidebarView.TOOLKIT,
                        toolkitPanel.component(),
                        SidebarView.ARTIFACTS,
                        artifactPanel.component(),
                        SidebarView.DATA,
                        dataPanel.component()),
                motion,
                window);
        // 터미널(JediTerm)이 키를 먼저 먹지 않게 포커스와 상관없이 가로챈다
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(shortcuts);
        MenuSelectionManager.defaultManager().addChangeListener(menuWatcher);
        frame.setJMenuBar(new TitleBar(menuBar.components(), titleSearch).menuBar());
        TitleBar.hideWindowTitle(frame.getRootPane());
        ((JComponent) frame.getContentPane()).setBorder(TitleBar.underline());
        // 레일 · 사이드바 · 탭 줄과 터미널을 한 줄에 — 사이드바와 터미널 영역 사이 경계를 끌어 폭을 바꾼다(#294)
        this.sidebarSplit = new SidebarSplit(rail.component(), sidebarSlot, centerArea(), this::sidebarChanged);
        frame.getContentPane().add(sidebarSplit.component(), BorderLayout.CENTER);
        frame.getContentPane().add(statusBar(), BorderLayout.SOUTH);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                closeRequested();
            }

            // 다른 창에서 폴더를 만들거나 지우거나 Claude 와 대화하고 돌아왔을 수 있다 — 오래된 확인 · 읽기만 백그라운드로 다시 한다(#186 · #215)
            @Override
            public void windowActivated(WindowEvent e) {
                missingPaths.windowActivated();
                conversations.refresh();
                // 다른 편집기에서 스킬 · 설정을 고쳤을 수 있다(FR-TK-08) — 지문이 같으면 공급자는 다시 읽지 않는다
                toolkit.recheck();
                // Claude Code 가 그사이 남긴 사용률(#326)
                usageView.refresh();
                // 돌아와서 보는 창이 입력을 기다리던 창이면 표시를 지운다(#375)
                lookedAgain();
            }
        });
        // 최소 크기를 먼저 정해야 저장된 자리가 그보다 작을 때 늘려 놓는다
        // 작업 표시줄 · Alt+Tab 아이콘(#114). 화면 배율에 맞는 크기를 OS 가 고른다
        frame.setIconImages(AppIcon.images());
        frame.setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        this.windowTracker = WindowTracker.place(
                frame,
                window,
                sidebarSlot,
                () -> ToolkitFold.ids(toolkitPanel.collapsed()),
                windowState,
                new Dimension(WIDTH, HEIGHT));
        toolkitPanel.onCollapsedChanged(windowTracker::toolkitChanged);
        chromeChanged();
    }

    // 창마다 그 창에서 도는 대화의 컨텍스트 사용률(#376). 값이 없는 창은 숨긴다. EDT
    private void contextsChanged(Map<PaneId, ContextUsage> byPane) {
        if (closing) {
            return;
        }
        panes.forEach((id, pane) -> pane.contextUsage(Optional.ofNullable(byPane.get(id))));
    }

    /** 창을 띄우고(아직 연결하지 않은 위젯이 놓인다) 첫 셸들을 띄운다. */
    void show(List<String> warnings) {
        frame.setVisible(true);
        resourceFeed = Optional.of(resourceStatus.start());
        usageFeed = Optional.of(usageView.start());
        contextFeed = Optional.of(contexts.subscribe(this::contextsChanged));
        sidebar.requestRefresh();
        if (!warnings.isEmpty()) {
            notifyRecurring(warnings);
        }
        layout.show(workspace.tab().root(), workspace.tab().zoomed(), components());
        // 창마다 명세(저장된 프로파일 · 마지막 cwd)대로 띄운다. 기동은 창마다 백그라운드라 병렬이다(NFR-02)
        for (PaneId id : panesOf(workspace)) {
            panes.get(id).start(workspace.spec(id).orElseThrow());
        }
        focused().focus();
        showStatusOf(workspace.tab().focused());
        refreshTabs();
        target(new ToolkitTarget.Signal.Focused(cwdOf(workspace.tab().focused())));
    }

    // 도구함 · 산출물 · Claude 데이터가 같은 폴더를 본다
    private void target(ToolkitTarget.Signal signal) {
        toolkit.signal(signal);
        artifacts.signal(signal);
        toolData.signal(signal);
    }

    private Optional<WorkspacePath> cwdOf(PaneId id) {
        return Optional.ofNullable(cwds.get(id));
    }

    private void rememberStartDir(Workspace source, PaneId id) {
        source.spec(id).flatMap(PaneSpec::dir).ifPresent(dir -> cwds.put(id, dir));
    }

    // 탭 순서 → 트리 순서
    private static List<PaneId> panesOf(Workspace workspace) {
        List<PaneId> all = new ArrayList<>();
        for (Tab tab : workspace.tabs()) {
            all.addAll(tab.root().panes());
        }
        return all;
    }

    /** 사이드바가 가진 대화 제목이 바뀌었다(#330) — 산출물 · Claude 데이터 화면의 대화 이름에 쓴다. EDT 에서 부른다. */
    void titlesChanged(ConversationTitles titles) {
        artifacts.titles(titles);
        toolData.titles(titles);
    }

    /** 이력 · 세션 · 환경 순서가 바뀌었다 — 사이드바를 다음 틱에 한 번 다시 그린다(#84). EDT 에서 부른다. */
    void historyChanged() {
        sidebar.requestRefresh();
    }

    /** 세션이 바뀌었다 — 잠들어 있던 WSL 에 세션이 떴을 수 있다(#353 · #360). EDT 에서 부른다. */
    void sessionsChanged() {
        toolData.retry();
    }

    /**
     * Claude Code 가 입력을 기다리는 창이 바뀌었다(#375). 머리줄 · 탭 · 사이드바 대화 줄에 표시한다. 지금 보고 있는 창(앱이 활성인 채 포커스 창)은
     * 표시하지 않고 바로 본 것으로 알린다. EDT 에서 부른다.
     */
    void awaitingChanged(Set<PaneId> next) {
        if (closing) {
            return;
        }
        Set<PaneId> before = awaiting.shown();
        Optional<PaneId> seen = awaiting.awaitingChanged(next, lookedAt());
        seen.ifPresent(this::seen);
        // 경로가 바뀔 때마다 오는 SessionsChanged 에도 불린다 — 표시가 그대로면 다시 그리지 않는다
        if (seen.isPresent() || !before.equals(awaiting.shown())) {
            showAwaiting();
        }
    }

    /** 창마다 그 창에서 도는 대화가 바뀌었다(#386) — 기다리는 창의 대화 줄을 찾는다(#375). EDT 에서 부른다. */
    void paneConversationsChanged(Map<PaneId, ConversationRef> conversations) {
        awaiting.conversationsChanged(conversations);
        if (!closing) {
            sidebar.awaitingConversations(awaiting.conversations());
        }
    }

    /** 실행 중인 대화가 돌리는 서브에이전트 · 백그라운드 명령이 바뀌었다(#378) — 사이드바 대화 줄 아래에 그린다. EDT 에서 부른다. */
    void runningTasksChanged(Map<ConversationRef, List<RunningTask>> tasks) {
        if (!closing) {
            sidebar.runningTasks(tasks);
        }
    }

    // 사용자가 지금 보는 창: 앱이 활성이고 빈 화면이 아니면 작업 공간의 포커스 창
    private Optional<PaneId> lookedAt() {
        return frame.isActive() && !vacant ? Optional.of(workspace.tab().focused()) : Optional.empty();
    }

    // 포커스가 옮겨 오거나 앱이 활성화됐다 — 보는 창이 기다리던 창이면 표시를 지우고 알린다
    private void lookedAgain() {
        if (closing) {
            return;
        }
        Optional<PaneId> seen = awaiting.looked(lookedAt());
        if (seen.isPresent()) {
            seen(seen.get());
            showAwaiting();
        }
    }

    private void seen(PaneId pane) {
        commands.awaiting().seen(pane).whenComplete((changed, failure) -> {
            if (failure != null) {
                LOG.log(System.Logger.Level.WARNING, "입력 기다림 표시를 지우다 예외가 났다", failure);
            }
        });
    }

    private void showAwaiting() {
        panes.forEach((id, pane) -> pane.awaitingInput(awaiting.pane(id)));
        refreshTabs();
        sidebar.awaitingConversations(awaiting.conversations());
    }

    /**
     * 작업 공간이 바뀌었다(#89). 사라진 창은 셸을 닫고 떼고, 새 창은 놓은 뒤 명세대로 셸을 띄운다. 포커스가 바뀌었으면 그 창으로 키보드 포커스를
     * 옮기고 상태줄을 그 창 기준으로 바꾼다. EDT 에서 부른다.
     */
    void layoutChanged(Workspace next) {
        if (closing) {
            return;
        }
        PaneDiff diff = PaneDiff.between(workspace, next);
        boolean focusMoved =
                vacant || !next.tab().focused().equals(workspace.tab().focused());
        workspace = next;
        // 빈 화면에서 새 창이 생겼다(#291) — 비운 창은 이미 닫고 뗐으니 diff 의 removed 는 건너뛴다
        if (vacant) {
            vacant = false;
            paneCards.show(paneSlot, LAYOUT_CARD);
        }
        for (PaneId id : diff.removed()) {
            PaneController removed = panes.remove(id);
            views.remove(id);
            cwds.remove(id);
            if (removed != null) {
                removed.shutdown();
            }
        }
        for (PaneId id : diff.added()) {
            panes.put(id, newPane(id));
            rememberStartDir(next, id);
        }
        layout.show(next.tab().root(), next.tab().zoomed(), components());
        for (PaneId id : diff.added()) {
            panes.get(id).start(next.spec(id).orElseThrow());
        }
        if (focusMoved || !diff.isEmpty()) {
            focused().focus();
        }
        if (focusMoved) {
            for (PaneController pane : panes.values()) {
                pane.workspaceFocusChanged();
            }
        }
        showStatusOf(next.tab().focused());
        refreshTabs();
        if (focusMoved) {
            lookedAgain();
            target(new ToolkitTarget.Signal.Focused(cwdOf(next.tab().focused())));
            // 같은 대상이면 위 신호는 묻지 않는다 — 포커스 때 다시 읽기(FR-TK-08). 대상이 바뀌어 읽는 중이면 겹쳐 묻지 않는다
            toolkit.recheck();
            toolkitPanel.actionsChanged();
        }
    }

    /**
     * 설정을 (다시) 읽었다(FR-CFG-03). 키 표를 새 재정의로 바꾸고 툴팁 · 키 도움말을 다시 쓰며, 키 설정 문제는 알림 아이콘에 알린다(#183, #391). EDT 에서
     * 부른다.
     */
    void settingsChanged(AppConfig config) {
        if (closing) {
            return;
        }
        List<KeyProblem> problems = keys.apply(config);
        Keymap keymap = keys.current();
        shortcutKeys.keymap(keymap);
        for (PaneController pane : panes.values()) {
            pane.keysChanged(keymap);
        }
        statusLeft.setToolTipText(keysTooltip(keymap));
        titleSearch.keysChanged(keymap);
        emptyView.keysChanged(keymap);
        if (vacant) {
            // 기본 셸 표시가 바뀌었을 수 있다
            loadEmptyShells(false);
        }
        if (!problems.isEmpty()) {
            notifyRecurring(problems.stream().map(KeyProblemText::of).toList());
        }
        // 글꼴 · 크기 · 줄 높이 · 스크롤백은 모든 창에 바로 쓴다(FR-CFG-02, #185). 터미널 설정이 그대로면 아무 일도 없다
        settings.apply(config.terminal()).ifPresent(fallback -> notifyRecurring(List.of(fallback.message())));
        resourceStatus.settingsChanged();
    }

    /**
     * 테마를 바꿨다(#185). 창에 놓인 부품은 이미 다시 칠했고, 창마다 지금 화면 밖에 있는 부품을 정리한다. 셸 · 위젯은 그대로다. EDT 에서
     * 부른다.
     */
    void themeChanged() {
        for (PaneController pane : panes.values()) {
            pane.themeChanged();
        }
        // 레일의 테마 버튼은 지금 깔린 테마(시스템을 따르면 OS 의 다크 · 라이트)를 해 · 달로 보인다(#302)
        rail.themeShown(FlatLaf.isLafDark());
    }

    /** 창이 활성화될 때마다 {@code action} 을 부른다 — OS 테마를 다시 읽게 한다(ADR-0018). */
    void whenActivated(Runnable action) {
        Objects.requireNonNull(action, "action");
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowActivated(WindowEvent e) {
                action.run();
            }
        });
    }

    /**
     * 마지막 창을 닫았다(#291, ADR-0016 개정) — 앱은 끝내지 않는다. 그 창의 셸을 닫아 떼고 터미널 자리에 빈 화면(셸 고르기 · 키 안내)을 보인다. 앱
     * 종료는 제목 표시줄의 닫기 · Alt+F4 · 파일 › 끝내기로만. EDT 에서 부른다.
     */
    void lastPaneClosed() {
        if (closing || vacant) {
            return;
        }
        vacant = true;
        for (PaneController pane : panes.values()) {
            pane.shutdown();
        }
        panes.clear();
        views.clear();
        cwds.clear();
        paneCards.show(paneSlot, EMPTY_CARD);
        statusLeft.setText("");
        refreshTabs();
        target(new ToolkitTarget.Signal.Focused(Optional.empty()));
        toolkitPanel.actionsChanged();
        emptyView.focus();
        loadEmptyShells(true);
    }

    // 빈 화면의 셸 버튼. 셸 목록은 블로킹될 수 있어 백그라운드에서 읽는다. focus 면 다 읽은 뒤 기본 셸 버튼으로 포커스를 옮긴다
    private void loadEmptyShells(boolean focus) {
        shellChoices(rows -> {
            if (!closing && vacant) {
                emptyView.shells(rows);
                if (focus) {
                    emptyView.focus();
                }
            }
        });
    }

    // 키보드 포커스를 터미널 자리로 — 포커스 창, 빈 화면이면 빈 화면의 셸 버튼
    private void focusTerminal() {
        if (vacant) {
            emptyView.focus();
            return;
        }
        focusedPane().ifPresent(PaneController::focus);
    }

    // 이 창의 키만 본다(대화 상자 · 다른 창 제외). prefix 모드(#193) · 레이아웃 키(#148) · 사이드바 키를 터미널보다 먼저 가로챈다
    private boolean shortcut(KeyEvent event) {
        if (closing || SwingUtilities.getWindowAncestor(event.getComponent()) != frame) {
            return false;
        }
        // 메뉴 막대가 먼저 본다: Alt 를 혼자 눌렀다 떼면 메뉴, Alt+F 처럼 함께 누르면 셸로(#273)
        Optional<KeyInput> input = KeyInput.of(event);
        if (input.isPresent()) {
            MenuKeys.Step step = menuKeys.on(input.get(), menuBar.mnemonics());
            menuKeys = step.next();
            step.menu().ifPresent(this::menuKey);
            if (step.consume()) {
                return true;
            }
        }
        // 열린 메뉴의 화살표 · Enter · Esc 는 Swing 메뉴가 받는다
        if (menuBar.active()) {
            return false;
        }
        // 머리줄을 끄는 중의 Esc 는 끌기만 취소한다 — 셸에 가지 않는다(#151)
        if (event.getID() == KeyEvent.KEY_PRESSED
                && event.getKeyCode() == KeyEvent.VK_ESCAPE
                && event.getModifiersEx() == 0
                && (layout.cancelDrag() || tabBar.cancelDrag())) {
            shortcutKeys.consumedPress();
            return true;
        }
        return switch (shortcutKeys.route(event)) {
            case KeyRoute.Pass pass -> false;
            case KeyRoute.Swallow swallow -> true;
            case KeyRoute.Run(KeyAction action) -> {
                run(action);
                yield true;
            }
        };
    }

    // Ctrl+Shift+E: 사이드바 보이기 · 숨기기(밀어 넣고 빼는 전환, FR-UI-04), Ctrl+Shift+F: 사이드바 검색, Ctrl+Shift+K: 도구함 보이기 · 숨기기,
    // Ctrl+,: 설정 창 · settings.openJson: 설정 파일(SDD §8.2, #274 — 화면에는 없고 키를 정했을 때만, #302)
    private void run(KeyAction action) {
        switch (action) {
            case LayoutAction layout -> run(layout);
            case TabAction tab -> logFailure(commands.runTab(tab));
            case KeyAction.ToggleSidebar toggle -> press(SidebarView.FOLDERS);
            case KeyAction.ToggleToolkit toggle -> press(SidebarView.TOOLKIT);
            case KeyAction.ToggleArtifacts toggle -> press(SidebarView.ARTIFACTS);
            case KeyAction.ToggleToolData toggle -> press(SidebarView.DATA);
            case KeyAction.SearchTree search -> searchFromTitle("");
            case KeyAction.ChooseShell choose -> showShellPopup();
            case KeyAction.OpenSettings open -> openSettingsWindow();
            case KeyAction.OpenSettingsFile open -> openSettingsFile();
            // 폴더 고르기 창 대신 가운데 찾기 상자로 간다 — 고른 폴더는 Enter · 더블클릭으로 연다(#273)
            case KeyAction.OpenFolder open -> searchFromTitle("");
            case KeyAction.FontBigger bigger -> settings.zoomBigger();
            case KeyAction.FontSmaller smaller -> settings.zoomSmaller();
            case KeyAction.FontReset reset -> settings.zoomReset();
            case KeyAction.CommandPalette palette -> openPalette();
            case KeyAction.ToggleStatusBar toggle -> toggleStatusBar();
            case KeyAction.PaneToNewTab toNewTab -> focusedToNewTab();
        }
    }

    // 레일 · 단축키 · 보기 메뉴(#287): 그 화면을 사이드바에 보이고, 이미 보이면 접는다
    private void press(SidebarView view) {
        sidebarSlot.press(view);
        sidebarChanged();
    }

    // 패널 머리의 «
    private void collapseSidebar() {
        sidebarSlot.hide();
        sidebarChanged();
    }

    private void openFolders() {
        if (!sidebarSlot.showing(SidebarView.FOLDERS)) {
            sidebarSlot.open(SidebarView.FOLDERS);
            sidebarChanged();
        }
    }

    private void sidebarChanged() {
        windowTracker.sidebarChanged();
        chromeChanged();
    }

    // 상태줄 켜고 끄기(보기 메뉴, #273). 저장하지 않는다 — 다시 시작하면 보인다
    private void toggleStatusBar() {
        statusBar.setVisible(!statusBar.isVisible());
        frame.getContentPane().revalidate();
    }

    // 레일 표시를 패널 상태에 맞춘다
    private void chromeChanged() {
        rail.shown(shownView());
        artifacts.shown(sidebarSlot.showing(SidebarView.ARTIFACTS));
        toolData.shown(sidebarSlot.showing(SidebarView.DATA));
    }

    private Optional<SidebarView> shownView() {
        return sidebarSlot != null && sidebarSlot.shown() ? Optional.of(sidebarSlot.view()) : Optional.empty();
    }

    // 폴더 글자를 치면(명령 > 가 아니면) 사이드바를 작업 폴더 화면으로 펼친다 — 거른 결과가 보이게(#287: 도구함 화면이었어도)
    private void folderTyped() {
        if (!closing
                && sidebarSlot != null
                && !FindQuery.of(sidebar.searchField().getText()).folderText().isBlank()) {
            openFolders();
        }
    }

    // Ctrl+Shift+P(#275): 찾기 상자를 > 로 연다 — 글자가 바뀌면 commandTyped 가 명령 목록을 띄운다
    private void openPalette() {
        titleSearch.expand();
        JTextField field = sidebar.searchField();
        if (FindQuery.of(field.getText()) instanceof FindQuery.Folders) {
            field.setText(FindQuery.COMMAND_MARK);
        }
        field.requestFocusInWindow();
    }

    // 찾기 상자의 > 뒤 글자(#275) — 명령 팔레트 목록을 열거나 다시 거른다. 폴더 트리는 거르지 않는다
    private void commandTyped(String text) {
        palette.typed(text);
    }

    /**
     * 설정 창을 연다(#274) — 이미 열려 있으면 앞으로. 설정으로 가는 길은 모두 여기로 온다: {@code Ctrl+,} · 설정 메뉴(#302) · 탭 줄 ▾ 의 "기본
     * 셸로 지정…". EDT 에서 부른다.
     */
    void openSettingsWindow() {
        settingsWindowOpener.accept(Optional.empty());
    }

    // 설정 메뉴의 터미널 색 구성표… · 키보드 단축키…(#302): 그 섹션을 보이며 연다
    private void openSettingsSection(String section) {
        settingsWindowOpener.accept(Optional.of(section));
    }

    // 보기 › 테마 ▸(#273): 설정 창과 같은 길로 appearance.theme 하나만 바로 쓴다(주석 유지, #272) — 반영은 SettingsChanged 로 온다
    private void chooseTheme(ThemeMode mode) {
        Map<ConfigPath, Optional<JsonValue>> change =
                Map.of(ConfigPath.of("appearance", "theme"), Optional.of(new JsonValue.Text(mode.name())));
        background.execute(() -> {
            Result<SettingsUseCase.SettingsChange, ConfigError> written;
            try {
                written = settingsFile.change(change);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "테마를 쓰다 예외가 났다", e);
                written = Result.err(new ConfigError.WriteFailed(e.toString()));
            }
            written.error()
                    .map(error -> Msg.SETTINGS_WINDOW_SAVE_FAILED.text(NoticeText.DEFAULT.of(error)))
                    .ifPresent(message -> ui.execute(() -> notify(List.of(message))));
        });
    }

    private void menuKey(MenuKeys.Menu menu) {
        switch (menu) {
            case MenuKeys.Menu.Highlight(int index) -> menuBar.highlight(index);
            case MenuKeys.Menu.Open(int index) -> menuBar.open(index);
            case MenuKeys.Menu.Close close -> menuBar.close();
        }
    }

    // 마우스 · Swing 의 Esc 로 메뉴가 닫혔다 — 강조 중이던 키 상태를 푼다
    private void menuSelectionChanged() {
        if (menuKeys.armed() && !menuBar.active()) {
            menuKeys = menuKeys.reset();
        }
    }

    // 메뉴를 열 때마다 지금 키 · 패널 · 설정 테마로 만든다
    private List<AppMenus.Menu> menus() {
        return AppMenus.menus(
                keys.current(),
                new AppMenus.State(
                        shownView(),
                        statusBar.isVisible(),
                        settingsFile.current().appearance().theme()));
    }

    private void menuCommand(AppMenus.Command command) {
        if (closing) {
            return;
        }
        switch (command) {
            case AppMenus.Command.Run(KeyAction action) -> run(action);
            case AppMenus.Command.Exit exit -> closeRequested();
            case AppMenus.Command.Copy copy -> focusedPane().ifPresent(PaneController::copy);
            case AppMenus.Command.Paste paste -> focusedPane().ifPresent(PaneController::paste);
            // 테마는 그 자리에서 바로 쓰고, 색 구성표는 설정 창(#274)에서 고른다
            case AppMenus.Command.Theme(ThemeMode mode) -> chooseTheme(mode);
            case AppMenus.Command.ColorSchemes schemes -> openSettingsSection("appearance");
            case AppMenus.Command.KeySettings keySettings -> openSettingsSection("keys");
            case AppMenus.Command.SidebarWider wider -> sidebarSplit.wider();
            case AppMenus.Command.SidebarNarrower narrower -> sidebarSplit.narrower();
            case AppMenus.Command.ShowNotices notices -> noticeView.toggle();
            case AppMenus.Command.ShowKeys show -> showKeys();
            case AppMenus.Command.About about -> about();
        }
    }

    // 메뉴 막대 · 팔레트 · 설정한 키의 "이 창을 새 탭으로"(#332). 탭의 유일한 창이면 옮겨도 달라지는 게 없어 이유만 알린다
    private void focusedToNewTab() {
        PaneId focused = workspace.tab().focused();
        if (vacant || !panes.containsKey(focused)) {
            return;
        }
        if (sharesTab(focused)) {
            logFailure(commands.move().moveToNewTab(focused));
        } else {
            noticeView.post(NoticeLevel.INFO, Msg.PANE_SOLE_IN_TAB.text(), Optional.empty());
        }
    }

    // 같은 탭에 다른 창이 있는가 — 있어야 새 탭으로 옮길 수 있다
    private boolean sharesTab(PaneId pane) {
        return workspace.tabs().stream()
                .map(tab -> tab.root().panes())
                .anyMatch(inTab -> inTab.contains(pane) && inTab.size() > 1);
    }

    private void showKeys() {
        JOptionPane.showMessageDialog(
                frame, new JLabel(keysTooltip(keys.current())), Msg.MENU_KEYS.text(), JOptionPane.PLAIN_MESSAGE);
    }

    private void about() {
        // OS 이름은 외부 명령(Windows: reg.exe)으로 읽을 수 있어 백그라운드에서 묻는다
        background.execute(() -> {
            OsInfo os = osInfo.get();
            ui.execute(() -> {
                if (!closing) {
                    Messages messages = Messages.of(Locale.getDefault(Locale.Category.DISPLAY));
                    ConfirmDialog.inform(
                            frame, Msg.MENU_ABOUT.text(), AboutText.lines(messages, AboutText.version(), os));
                }
            });
        });
    }

    // ▾ · 파일 › 새 탭 (셸 고르기): 셸 목록은 블로킹될 수 있어 백그라운드에서 읽는다
    private void shellChoices(Consumer<List<ShellChooser.Row>> onEdt) {
        shellActions.choices(choices -> onEdt.accept(ShellChooser.rows(choices)));
    }

    // 탭 줄 ▾(#273): 셸 목록 · 기본 셸로 지정… · Alt+클릭 안내
    private void showShellChooser(JComponent invoker) {
        shellChoices(rows -> {
            if (closing || !invoker.isShowing()) {
                return;
            }
            JPopupMenu popup = new JPopupMenu();
            addShellRows(popup, rows);
            popup.addSeparator();
            JMenuItem makeDefault = new JMenuItem(Msg.TAB_SHELLS_MAKE_DEFAULT.text());
            makeDefault.addActionListener(e -> openSettingsWindow());
            popup.add(makeDefault);
            JLabel hint = new JLabel(ShellChooser.hint());
            hint.setFont(hint.getFont().deriveFont(12f));
            Themed.foreground(hint, ColorToken.MUTED);
            hint.setBorder(Spacing.row());
            popup.add(hint);
            popup.show(invoker, 0, invoker.getHeight());
        });
    }

    private void addShellRows(Container menu, List<ShellChooser.Row> rows) {
        if (rows.isEmpty()) {
            JMenuItem none = new JMenuItem(Msg.TAB_SHELLS_NONE.text());
            none.setEnabled(false);
            menu.add(none);
            return;
        }
        for (ShellChooser.Row row : rows) {
            String label = row.isDefault()
                    ? Msg.TAB_SHELLS_DEFAULT.text(row.shell().name())
                    : row.shell().name();
            JMenuItem item = new JMenuItem(label);
            item.setToolTipText(ShellTips.connected(row.shell()));
            item.addActionListener(e -> openShell(row.shell(), ShellChooser.target(AppMenuBar.altDown(e))));
            menu.add(item);
        }
    }

    // 고른 셸(#270): 새 탭은 그 셸의 시작 경로에서, Alt+클릭은 포커스 창 오른쪽에 그 창의 경로를 바꿔
    private void openShell(ShellProfile shell, ShellChooser.Target target) {
        if (closing) {
            return;
        }
        // 빈 화면에는 나눌 창이 없다 — Alt+클릭도 새 탭으로
        switch (vacant ? ShellChooser.Target.NEW_TAB : target) {
            case NEW_TAB -> shellActions.openTab(shell);
            case SPLIT_RIGHT -> openWith(workspace.tab().focused(), OpenPlacement.RIGHT, shell);
        }
    }

    /** 메뉴 막대 항목 · 셸 하위 메뉴. */
    private final class MenuHandler implements AppMenuBar.Handler {
        @Override
        public void command(AppMenus.Command command) {
            menuCommand(command);
        }

        @Override
        public void fillShells(JMenu submenu) {
            submenu.removeAll();
            shellChoices(rows -> {
                submenu.removeAll();
                addShellRows(submenu, rows);
                submenu.getPopupMenu().pack();
            });
        }
    }

    /** 왼쪽 레일(#273). */
    private final class Rail implements ActivityRail.Actions {
        @Override
        public void press(SidebarView view) {
            MainWindow.this.press(view);
        }

        @Override
        public void theme(JComponent invoker) {
            JPopupMenu popup = new JPopupMenu();
            menuBar.fill(
                    popup,
                    AppMenus.themeChoices(settingsFile.current().appearance().theme()));
            popup.show(invoker, invoker.getWidth(), 0);
        }
    }

    // Ctrl+Shift+F 와 제목 표시줄 검색 상자(#255): 사이드바에 작업 폴더를 보이고 그 검색 칸으로 포커스 · 친 글자를 넘긴다
    private void searchFromTitle(String typed) {
        if (closing) {
            return;
        }
        openFolders();
        titleSearch.expand();
        sidebar.searchFor(typed);
    }

    /** {@link #openSettingsWindow()} 가 띄울 설정 창(#274). 조립 루트가 창을 만든 뒤 한 번 넣는다. EDT 에서 부른다. */
    void settingsWindow(Consumer<Optional<String>> open) {
        this.settingsWindowOpener = Objects.requireNonNull(open, "open");
    }

    /** 다른 창(설정 창)을 처음 띄울 때 기준으로 둘 메인 창. */
    Component frame() {
        return frame;
    }

    /**
     * 설정 파일(config.json)을 OS 기본 편집기로 연다 — {@code settings.openJson}(#274). 메뉴 · 설정 창에서는 뺐고(#302) 사용자가 키를 정해 둔
     * 경우에만 온다. 파일 만들기 ·
     * Desktop.open 은 블로킹될 수 있어 백그라운드에서. 열지 못하면 경로를 알려 직접 열게 한다(FR-CFG-03). EDT 에서 부른다.
     */
    void openSettingsFile() {
        background.execute(() -> {
            Result<Path, ConfigError> file = settingsFile.file();
            Optional<String> problem = file.fold(
                    MainWindow::open,
                    error -> Optional.of(Msg.SETTINGS_FILE_FAILED.text(NoticeText.DEFAULT.of(error))));
            problem.ifPresent(message -> ui.execute(() -> notify(List.of(message))));
        });
    }

    // 설정 · 도구함 원본(#218)을 OS 기본 편집기로 연다. 열 수 없는 OS 면 IOException — 부른 쪽이 경로를 알린다
    private static void openWithDesktop(Path file) throws IOException {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            throw new IOException("이 OS 에서 파일을 열 수 없다");
        }
        Desktop.getDesktop().open(file.toFile());
    }

    private static void copy(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
    }

    private static Optional<String> open(Path file) {
        try {
            openWithDesktop(file);
            return Optional.empty();
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "설정 파일을 OS 편집기로 열지 못했다", e);
            return Optional.of(Msg.SETTINGS_OPEN_FAILED.text(file));
        }
    }

    // 결과(이웃 없음 · 마지막 창 등)는 무시한다 — 바뀐 배치는 LayoutChanged 로, 마지막 창 닫기는 LastPaneClosed 로 온다
    private void run(LayoutAction action) {
        // 빈 화면에는 다룰 창이 없다(#291)
        if (vacant) {
            return;
        }
        logFailure(commands.run(action, workspace.tab().focused(), layout.area(), layout.gap()));
    }

    private static <E> void logFailure(CompletionStage<Result<Workspace, E>> stage) {
        stage.whenComplete((result, failure) -> {
            if (failure != null) {
                LOG.log(System.Logger.Level.WARNING, "레이아웃 · 탭 조작이 예외로 끝났다", failure);
            }
        });
    }

    // 머리줄 우클릭(#149): 셸 목록 · 기본 셸은 블로킹될 수 있어 백그라운드에서 읽고 EDT 에서 메뉴를 띄운다(#270)
    private void showMenu(PaneId id, Optional<ShellProfile> shell, Component invoker, int x, int y) {
        shellActions.choices(choices -> {
            if (closing || !panes.containsKey(id) || !invoker.isShowing()) {
                return;
            }
            List<PaneMenu.Entry> entries = PaneMenu.entries(
                    workspace.tab().root(), id, layout.area(), layout.gap(), shell, choices, keys.current());
            popup(id, entries).show(invoker, x, y);
        });
    }

    // Ctrl+Shift+Space(#270): 포커스 창 머리줄 아래에 셸 고르기 팝업 — 새 탭 · 분할 · 다시 열기 · 기본 셸 지정. 방향키로 고른다
    private void showShellPopup() {
        if (vacant) {
            showEmptyShellPopup();
            return;
        }
        PaneId id = workspace.tab().focused();
        PaneController pane = panes.get(id);
        if (closing || pane == null) {
            return;
        }
        Optional<ShellProfile> shell = pane.currentShell();
        shellActions.choices(choices -> {
            JComponent invoker = pane.component();
            if (closing || !panes.containsKey(id) || !invoker.isShowing()) {
                return;
            }
            popup(id, ShellMenu.popup(choices, shell)).show(invoker, GAP, PaneController.headerHeight());
        });
    }

    // 빈 화면의 Ctrl+Shift+Space(#291): 셸 목록 팝업 — 고르면 그 셸로 새 탭
    private void showEmptyShellPopup() {
        shellChoices(rows -> {
            JComponent invoker = emptyView.component();
            if (closing || !vacant || !invoker.isShowing()) {
                return;
            }
            JPopupMenu popup = new JPopupMenu();
            addShellRows(popup, rows);
            popup.show(invoker, GAP, GAP);
        });
    }

    private JPopupMenu popup(PaneId id, List<PaneMenu.Entry> entries) {
        JPopupMenu menu = new JPopupMenu();
        for (PaneMenu.Entry entry : entries) {
            menu.add(menuItem(id, entry));
        }
        return menu;
    }

    private JMenuItem menuItem(PaneId id, PaneMenu.Entry entry) {
        return switch (entry) {
            case PaneMenu.Item item -> {
                JMenuItem row = new JMenuItem(item.label());
                row.setEnabled(item.enabled());
                item.reason()
                        .or(() -> shellOf(item.command()).map(ShellTips::connected))
                        .ifPresent(row::setToolTipText);
                row.addActionListener(e -> execute(id, item.command()));
                yield row;
            }
            case PaneMenu.Submenu submenu -> {
                JMenu sub = new JMenu(submenu.label());
                sub.setEnabled(submenu.enabled());
                for (PaneMenu.Item item : submenu.items()) {
                    sub.add(menuItem(id, item));
                }
                yield sub;
            }
            case PaneMenu.Group group -> {
                JMenu sub = new JMenu(group.label());
                sub.setEnabled(group.enabled());
                for (PaneMenu.Submenu submenu : group.submenus()) {
                    sub.add(menuItem(id, submenu));
                }
                yield sub;
            }
        };
    }

    private static Optional<ShellProfile> shellOf(PaneMenu.Command command) {
        return switch (command) {
            case PaneMenu.Command.OpenWith(OpenPlacement placement, ShellProfile shell) -> Optional.of(shell);
            case PaneMenu.Command.ReopenWith(ShellProfile shell) -> Optional.of(shell);
            case PaneMenu.Command.MakeDefault(ShellProfile shell) -> Optional.of(shell);
            case PaneMenu.Command.Act act -> Optional.empty();
            case PaneMenu.Command.SplitBefore split -> Optional.empty();
            case PaneMenu.Command.ToNewTab toNewTab -> Optional.empty();
            case PaneMenu.Command.Nothing nothing -> Optional.empty();
        };
    }

    private void execute(PaneId id, PaneMenu.Command command) {
        switch (command) {
            case PaneMenu.Command.Act(LayoutAction action) ->
                logFailure(commands.runOn(id, action, layout.area(), layout.gap()));
            case PaneMenu.Command.SplitBefore(var orientation) -> logFailure(commands.splitBefore(id, orientation));
            case PaneMenu.Command.OpenWith(OpenPlacement placement, ShellProfile shell) ->
                openWith(id, placement, shell);
            case PaneMenu.Command.ReopenWith(ShellProfile shell) ->
                shellActions.reopen(id, shell, (pane, reopened) -> reopened(pane, shell, reopened));
            case PaneMenu.Command.MakeDefault(ShellProfile shell) -> shellActions.makeDefault(shell);
            case PaneMenu.Command.Nothing nothing -> {}
            case PaneMenu.Command.ToNewTab toNewTab ->
                logFailure(commands.move().moveToNewTab(id));
        }
    }

    // 셸 골라 열기(#270): 오른쪽 · 아래는 그 창 옆에 그 창의 경로를 바꿔, 새 탭은 그 셸의 시작 경로에서
    private void openWith(PaneId id, OpenPlacement placement, ShellProfile shell) {
        switch (placement) {
            case RIGHT -> logFailure(commands.splitWith(id, Orientation.ROW, shell));
            case DOWN -> logFailure(commands.splitWith(id, Orientation.COLUMN, shell));
            case NEW_TAB -> shellActions.openTab(shell);
        }
    }

    // 명세가 바뀐 창(#270): 그 창이 옛 셸을 닫고 새 명세의 경로에서 고른 셸을 띄운다. 그사이 닫힌 창이면 버린다
    private void reopened(PaneId id, ShellProfile shell, Reopened reopened) {
        PaneController pane = panes.get(id);
        if (!closing && pane != null) {
            pane.reopen(shell, reopened.spec().dir());
        }
    }

    // 경계선을 놓았거나 두 번 눌렀다(#150). 놓을 때 한 번만 바꾼다 — 화면 · 셸 크기는 LayoutChanged 로 따라온다
    private void resizeTo(SplitPath path, Ratio ratio) {
        commands.resize().resizeTo(path, ratio).whenComplete((result, failure) -> {
            if (failure != null) {
                LOG.log(System.Logger.Level.WARNING, "경계선 크기 조절이 예외로 끝났다", failure);
            }
        });
    }

    // 머리줄을 끌어 다른 창의 놓을 곳에 놓았다(#151). 가운데 = 교환, 변 = 그쪽으로. 화면은 LayoutChanged 로 따라온다
    private void movePane(PaneId pane, DropZone zone) {
        if (!closing && panes.containsKey(pane)) {
            logFailure(commands.move().move(pane, zone));
        }
    }

    // 탐색기에서 파일을 창 위에 놓았다(#384). 경로를 넣고 그 창에서 이어 칠 수 있게 포커스를 옮긴다
    private void pasteFiles(PaneId pane, List<Path> files) {
        PaneController target = panes.get(pane);
        if (!closing && target != null) {
            target.pasteFiles(files);
            target.focus();
        }
    }

    /** 셸 통합이 알린 경로를 그 창에 넘긴다(#82). 모르는 창이면 버린다. EDT 에서 부른다. */
    void cwdChanged(PaneId paneId, WorkspacePath cwd) {
        PaneController pane = panes.get(paneId);
        if (pane != null) {
            pane.cwdReported(cwd);
            cwds.put(paneId, cwd);
            target(new ToolkitTarget.Signal.Moved(workspace.tab().focused().equals(paneId), cwd));
        }
    }

    // 상태줄에 문장을 쓰지 않고 레일 알림 아이콘에 쌓는다(#391). 경로는 문장에서 찾는다. 사용자 동작(창 열기 · 대화 잇기 · 테마 · 설정
    // 파일 열기)의 실패라 같은 문장이어도 늘 다시 알린다
    void notify(List<String> messages) {
        for (String message : messages) {
            notice(Notice.warning(message));
        }
    }

    // 자동으로 반복되는 경고(설정을 다시 읽을 때마다 · 창 시작마다 · 저장소 이벤트) — 같은 문장은 한 번만 알린다(#391)
    void notifyRecurring(List<String> messages) {
        for (String message : messages) {
            notice(Notice.warning(message).quiet());
        }
    }

    private void notice(Notice notice) {
        LOG.log(System.Logger.Level.WARNING, "알림: {0}", notice.text());
        noticeView.post(notice);
    }

    private PaneController newPane(PaneId id) {
        PaneController pane =
                new PaneController(id, ui, background, sessions, profiles, settings, motion, new Host(id));
        for (JComponent handle : pane.dragHandles()) {
            layout.addDragHandle(handle);
        }
        pane.keysChanged(keys.current());
        return pane;
    }

    // 20열 × 5행. 칸 크기는 터미널 글꼴로, 테두리 · 머리줄 · 스크롤바 몫은 포커스 창에서 잰다(창마다 같은 꾸밈이다)
    private PaneMinimum paneMinimum() {
        Dimension cells = settings.cellArea(frame, MIN_COLUMNS, MIN_ROWS);
        Dimension chrome = focusedPane().map(PaneController::chrome).orElseGet(Dimension::new);
        return new PaneMinimum(cells.width + chrome.width, cells.height + chrome.height);
    }

    private PaneController focused() {
        return panes.get(workspace.tab().focused());
    }

    // 빈 화면(#291)이면 비어 있다
    private Optional<PaneController> focusedPane() {
        return Optional.ofNullable(panes.get(workspace.tab().focused()));
    }

    private Map<PaneId, JComponent> components() {
        Map<PaneId, JComponent> components = new LinkedHashMap<>();
        panes.forEach((id, pane) -> components.put(id, pane.component()));
        return components;
    }

    // 상태줄 왼쪽은 포커스 창 기준이다(#89)
    private void showStatusOf(PaneId id) {
        View view = views.get(id);
        if (view != null) {
            statusLeft.setText(view.status());
        }
    }

    // 탭마다 사용자 이름, 없으면 그 탭 포커스 창의 자동 이름(셸 · 폴더, #181)
    private void refreshTabs() {
        // 빈 화면의 탭 줄은 비어 있다 — + · ▾ 로 새 탭을 연다
        if (vacant) {
            tabBar.show(List.of(), -1);
            tabBar.awaiting(Set.of());
            return;
        }
        List<TabBar.Entry> entries = new ArrayList<>();
        Set<TabId> waiting = new HashSet<>();
        for (Tab each : workspace.tabs()) {
            if (awaiting.tab(each.root().panes())) {
                waiting.add(each.id());
            }
            TabTitle.Auto auto = Optional.ofNullable(views.get(each.focused()))
                    .map(View::title)
                    .orElse(UNKNOWN_TITLE);
            TabTitle title = each.name()
                    .<TabTitle>map(name -> new TabTitle.Named(name.value(), auto))
                    .orElse(auto);
            entries.add(new TabBar.Entry(each.id(), title));
        }
        tabBar.show(entries, workspace.active());
        tabBar.awaiting(waiting);
    }

    // 다른 탭 닫기와 같다 — 마지막 탭이면 LastPaneClosed 가 와서 빈 화면이 된다(#291). 앱은 끝나지 않으니 묻지 않는다
    private void closeTab(TabId id) {
        logFailure(commands.tabs().close(id));
    }

    // 셸이 여럿 떠 있으면 한꺼번에 잃지 않게 묻는다(U2). 하나면 지금처럼 바로 끝낸다
    private void closeRequested() {
        if (confirmExit()) {
            exit();
        }
    }

    // 셸이 여럿이면 확인 창. 끝내도 되면 true
    private boolean confirmExit() {
        int running =
                (int) panes.values().stream().filter(PaneController::running).count();
        if (!ExitPrompt.needed(running)) {
            return true;
        }
        // 앱 창 가운데 · 고른 배치(#302) — JOptionPane 은 버튼을 오른쪽 끝에 붙여 치우쳐 보였다
        return ConfirmDialog.ask(
                frame, Msg.EXIT_CONFIRM_TITLE.text(), Msg.EXIT_CONFIRM.text(running), ConfirmDialog.Kind.WARNING);
    }

    private void exit() {
        if (closing) {
            return;
        }
        closing = true;
        // 닫기 직전의 자리 · 최대화를 남긴다 — 프레임을 dispose 하기 전에, 종료 훅이 상태를 저장하기 전에 기록한다
        windowTracker.flush();
        resourceFeed.ifPresent(Subscription::cancel);
        usageFeed.ifPresent(Subscription::cancel);
        noticeView.close();
        contextFeed.ifPresent(Subscription::cancel);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(shortcuts);
        MenuSelectionManager.defaultManager().removeChangeListener(menuWatcher);
        List<CompletableFuture<?>> exits = new ArrayList<>();
        for (PaneController pane : panes.values()) {
            exits.add(pane.shutdown().toCompletableFuture());
        }
        CompletionStage<?> exited = CompletableFuture.allOf(exits.toArray(CompletableFuture[]::new));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(EXIT_WAIT_SECONDS);
        frame.dispose();
        // 비데몬 스레드: 마지막 창이 사라져도 이 대기가 끝나기 전에 JVM 이 멈추지 않는다. 셸이 끝나는 동안 이력을 저장한다
        Thread.ofPlatform()
                .daemon(false)
                .name("tanager-exit")
                .start(() -> ExitSequence.run(onShutdown, exited, deadline, () -> System.exit(0)));
    }

    /** 창 하나가 마지막으로 알린 탭 자동 이름 · 상태줄 왼쪽 글자. */
    private record View(TabTitle.Auto title, String status) {}

    // 창이 아직 아무것도 알리지 않았을 때의 자동 이름
    private static final TabTitle.Auto UNKNOWN_TITLE = new TabTitle.Auto("Tanager", Optional.empty());

    /** 창 하나의 알림을 받는다. 상태줄은 포커스 창 것만 보인다. */
    private final class Host implements PaneController.Host {
        private final PaneId id;

        Host(PaneId id) {
            this.id = id;
        }

        @Override
        public void viewChanged(TabTitle.Auto tabTitle, String status) {
            // 빈 화면(#291)에서는 닫은 창이 늦게 알려도 버린다 — 상태줄 · 탭 줄은 비어 있다
            if (vacant) {
                return;
            }
            views.put(id, new View(tabTitle, status));
            if (workspace.tab().focused().equals(id)) {
                showStatusOf(id);
                // 포커스 창의 셸이 뜨거나 끝났을 수 있다 — "터미널에 입력"을 켜고 끈다(#218)
                toolkitPanel.actionsChanged();
            }
            // 숨은 탭의 포커스 창도 그 탭 이름이다
            refreshTabs();
        }

        @Override
        public void notify(List<Notice> messages) {
            // 창 시작 알림 — 자동 반복이고 경로는 구조화돼 온다(StartNotices)
            messages.forEach(MainWindow.this::notice);
        }

        // 끝난 창의 Esc: 작업 공간에서 닫는다. 마지막 창이면 LastPaneClosed 가 와서 빈 화면이 된다(#291)
        @Override
        public void removed() {
            commands.close().close(id);
        }

        // 머리줄 버튼 · 더블클릭(#149): 그 창에 포커스한 뒤 키보드와 같은 유스케이스
        @Override
        public void layoutRequested(LayoutAction action) {
            if (!closing && panes.containsKey(id)) {
                logFailure(commands.runOn(id, action, layout.area(), layout.gap()));
            }
        }

        @Override
        public void menuRequested(Optional<ShellProfile> shell, Component invoker, int x, int y) {
            if (!closing && panes.containsKey(id)) {
                showMenu(id, shell, invoker, x, y);
            }
        }

        @Override
        public boolean focused() {
            return workspace.tab().focused().equals(id);
        }

        @Override
        public PaneMeter meter() {
            return measurement.pane(id);
        }

        @Override
        public Optional<String> filesText(List<Path> files, ShellProfile shell) {
            return filePaste.text(files, shell);
        }

        @Override
        public void focusGained() {
            if (!closing && !workspace.tab().focused().equals(id) && panes.containsKey(id)) {
                commands.focus().focus(id);
            }
        }
    }

    /** 산출물 · Claude 데이터 줄의 열기 · 경로 복사(#330) · 바뀐 내용 보기(#374). 열기는 {@link FileOpening} 판정대로 OS 에 넘긴다. */
    private final class FileActions implements FileTreePanel.Actions {
        private final Function<WorkspacePath, Optional<Path>> hostPath;
        private final Consumer<FileNode.Target> compare;

        FileActions(Function<WorkspacePath, Optional<Path>> hostPath, Consumer<FileNode.Target> compare) {
            this.hostPath = hostPath;
            this.compare = compare;
        }

        @Override
        public void compare(FileNode.Target target) {
            compare.accept(target);
        }

        @Override
        public void open(FileNode.Target target) {
            String shown = target.path().path();
            Optional<FileOpening.Plan> plan = hostPath.apply(target.path()).map(host -> FileOpening.plan(target, host));
            if (plan.isEmpty()) {
                FileOpenNotice.of(FileOpenNotice.Outcome.FAILED, shown).ifPresent(MainWindow.this::notice);
                return;
            }
            background.execute(() -> {
                FileOpenNotice.Outcome outcome = openOnHost(plan.get());
                FileOpenNotice.of(outcome, shown).ifPresent(notice -> ui.execute(() -> notice(notice)));
            });
        }

        // OS 로 연다 — 파일 대신 폴더를 열었는가 · 열지 못했는가
        private FileOpenNotice.Outcome openOnHost(FileOpening.Plan plan) {
            try {
                openWithDesktop(plan.target());
                return plan.folderInstead() ? FileOpenNotice.Outcome.FOLDER_INSTEAD : FileOpenNotice.Outcome.OPENED;
            } catch (IOException | RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "산출물을 OS 로 열지 못했다", e);
                return FileOpenNotice.Outcome.FAILED;
            }
        }

        @Override
        public void copy(FileNode.Target target) {
            MainWindow.copy(target.path().path());
            noticeView.flash(Msg.NOTICES_COPIED.text());
        }
    }

    /** 도구함의 "터미널에 입력"이 보낼 곳 — 부를 때마다 지금 포커스 창이다(#218). */
    private final class FocusedTerminal implements ToolkitCommands.Terminal {
        @Override
        public Optional<ShellEnvironment> running() {
            return closing ? Optional.empty() : focusedPane().flatMap(PaneController::runningEnvironment);
        }

        @Override
        public void send(byte[] bytes) {
            if (!closing) {
                focusedPane().ifPresent(pane -> pane.send(bytes));
            }
        }

        @Override
        public void focus() {
            if (!closing) {
                focusTerminal();
            }
        }
    }

    /** 탭 막대의 조작(#181). 바꾸는 일은 유스케이스로 하고 화면은 LayoutChanged 로 따라온다. */
    private final class Tabs implements TabBar.Actions {
        @Override
        public void select(TabId tab) {
            if (!closing) {
                logFailure(commands.tabs().select(tab));
            }
        }

        @Override
        public void close(TabId tab) {
            if (!closing) {
                closeTab(tab);
            }
        }

        @Override
        public void rename(TabId tab, Optional<String> name) {
            if (!closing) {
                logFailure(commands.tabs().rename(tab, name));
            }
        }

        @Override
        public void move(TabId tab, int toIndex) {
            if (!closing) {
                logFailure(commands.tabs().move(tab, toIndex));
            }
        }

        @Override
        public void create() {
            if (!closing) {
                logFailure(commands.tabs().create());
            }
        }

        @Override
        public void movePane(PaneId pane, TabId tab) {
            if (!closing && panes.containsKey(pane)) {
                logFailure(commands.move().moveToTab(pane, tab));
            }
        }

        @Override
        public void movePaneToNewTab(PaneId pane) {
            if (!closing && panes.containsKey(pane)) {
                logFailure(commands.move().moveToNewTab(pane));
            }
        }

        // 이름 칸이 키보드 포커스를 가져갔다 — 포커스 창으로 돌려준다
        @Override
        public void editingEnded() {
            if (!closing) {
                focusTerminal();
            }
        }

        @Override
        public void chooseShell(JComponent invoker) {
            if (!closing) {
                showShellChooser(invoker);
            }
        }
    }

    /** 창 머리줄을 제목 표시줄 탭 위로 끌어 온다(FR-LAY-12). 창이 든 탭은 대상이 아니다. */
    private final class TabDrop implements LayoutView.OutsideDrop {
        @Override
        public boolean hover(PaneId pane, Point screen) {
            return workspace
                    .tabOf(pane)
                    .map(from -> tabBar.hoverPane(screen, from, sharesTab(pane)))
                    .orElse(false);
        }

        @Override
        public boolean drop(PaneId pane, Point screen) {
            return workspace
                    .tabOf(pane)
                    .map(from -> tabBar.dropPane(pane, screen, from, sharesTab(pane)))
                    .orElse(false);
        }

        @Override
        public void end() {
            tabBar.endPaneHover();
        }
    }

    // 탭 줄(34, #273)을 터미널 영역 위에 둔다. 바탕은 tabRow 별칭(탭 막대가 칠한다), 아래 1px border
    private JPanel centerArea() {
        JPanel tabRow = new JPanel(new BorderLayout());
        tabRow.setOpaque(false);
        tabRow.setBorder(Themed.line(0, 0, 1, 0, ColorToken.BORDER));
        tabRow.add(tabBar.component(), BorderLayout.CENTER);
        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.add(tabRow, BorderLayout.NORTH);
        center.add(paneArea(), BorderLayout.CENTER);
        return center;
    }

    private JPanel paneArea() {
        JPanel area = new JPanel(new BorderLayout());
        Themed.background(area, ColorToken.WINDOW);
        area.setBorder(new EmptyBorder(GAP, GAP, GAP, GAP));
        paneSlot.setOpaque(false);
        paneSlot.add(layout.component(), LAYOUT_CARD);
        paneSlot.add(emptyView.component(), EMPTY_CARD);
        area.add(paneSlot, BorderLayout.CENTER);
        return area;
    }

    // 오른쪽은 리소스 항목(#188). 알림 문장은 레일 알림 아이콘으로 옮겼다(#391). 왼쪽 글자는 가운데 칸에 두어 좁으면 말줄임으로 줄어든다.
    // 리소스는 한 줄이다 — [Windows] 묶음 │ [WSL 배포판] 묶음(#290)
    private JPanel statusBar() {
        JPanel bar = statusBar;
        Themed.background(bar, ColorToken.HEADER);
        bar.setPreferredSize(new Dimension(0, STATUS_HEIGHT));
        bar.setBorder(BorderFactory.createCompoundBorder(
                Themed.line(1, 0, 0, 0, ColorToken.BORDER), new EmptyBorder(0, 10, 0, 10)));
        Themed.foreground(statusLeft, ColorToken.MUTED);
        statusLeft.setToolTipText(keysTooltip(keys.current()));
        JPanel right = new JPanel();
        right.setLayout(new BoxLayout(right, BoxLayout.X_AXIS));
        right.setOpaque(false);
        right.add(resourceStatus.component());
        bar.add(prefixIndicator.component(), BorderLayout.WEST);
        bar.add(statusLeft, BorderLayout.CENTER);
        bar.add(right, BorderLayout.EAST);
        resourceStatus.installMenu(bar);
        bar.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                fitResources();
            }
        });
        return bar;
    }

    // 폭이 모자라면 리소스 항목만 숨긴다 — CPU 는 남는다(StatusFit). 배치 전(폭 0)에는 판정하지 않는다
    private void fitResources() {
        if (statusBar.getWidth() == 0) {
            return;
        }
        Insets insets = statusBar.getInsets();
        int width = statusBar.getWidth() - insets.left - insets.right;
        resourceStatus.fitWithin(width - STATUS_LEFT_RESERVE);
    }

    // 키 도움말(#148): 상태줄 왼쪽에 마우스를 올리면 보인다. 지금 쓰는 키(재정의 반영, #183)다
    private static String keysTooltip(Keymap keymap) {
        StringBuilder html = new StringBuilder("<html>");
        appendKeys(html, Msg.LAYOUT_KEYS_TITLE, KeyHelp.rows(keymap));
        appendKeys(html, Msg.KEYS_TABS_TITLE, KeyHelp.tabRows(keymap));
        appendKeys(html, Msg.KEYS_OTHER_TITLE, KeyHelp.appRows(keymap));
        appendKeys(html, Msg.KEYS_CHROME_TITLE, KeyHelp.chromeRows(keymap));
        return html.append("</html>").toString();
    }

    private static void appendKeys(StringBuilder html, Msg title, List<KeyHelp.Row> rows) {
        html.append("<b>").append(Html.escape(title.text())).append("</b><table cellspacing='0' cellpadding='0'>");
        // 동작 이름과 키 사이는 팝업 행 좌우 여백만큼(#306 — 표 기본 간격 2px 에 기대지 않는다). Swing HTML 의 pt 는 화면 px 와 1:1
        String gap = "<td style='padding: 1pt " + Spacing.ROW_X.px() + "pt 1pt 0'>";
        for (KeyHelp.Row row : rows) {
            html.append("<tr>")
                    .append(gap)
                    .append(Html.escape(row.action()))
                    .append("</td><td>")
                    .append(Html.escape(row.keys()))
                    .append("</td></tr>");
        }
        html.append("</table>");
    }
}
