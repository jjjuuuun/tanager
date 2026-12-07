package tanager.ui.sidebar;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.ToolTipManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import tanager.application.port.in.ConversationReads;
import tanager.application.port.in.ManageHistoryUseCase;
import tanager.application.port.in.OpenChoices;
import tanager.application.port.in.QueryHistoryTreeUseCase;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.history.Alias;
import tanager.domain.history.ConversationLabel;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.EnvironmentNode;
import tanager.domain.history.HistoryError;
import tanager.domain.history.HistoryTree;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.PastConversation;
import tanager.domain.history.PinnedEntry;
import tanager.domain.history.RunningTask;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.TreeNode;
import tanager.domain.history.VisitSource;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ConversationScope;
import tanager.ui.chrome.ChromeButton;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Delay;
import tanager.ui.motion.Loading;
import tanager.ui.motion.Loop;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 시안 D 의 왼쪽 사이드바(#84, FR-HIS-02 · 03 · 04). 위는 '고정됨', 아래는 환경 → 폴더 → 대화. 이력 · 대화 · 환경 순서가 바뀌면 다시
 * 투영하되 펼침 · 선택은 경로 · 대화 ID 로 이어 간다({@link ExpansionState}). 모든 메서드는 EDT 에서 부른다.
 *
 * <p>이전 대화(FR-TK-09, #219 · #322): 폴더 바로 아래에 최근 20개 + "더 보기 · 20", 그다음 하위 폴더. 열린 셸 창은 트리에 보이지 않고, 지금 이
 * 앱의 창에서 실행 중인 대화 줄 앞에만 초록 점이 있다. 폴더별 보일 수는 앱이 떠 있는 동안만 기억한다(사이드바 펼침과 같이 state.json 에 저장하지 않는다). 대화 더블클릭 · Enter 는 그 폴더에서 새 창으로 이어서
 * 하기다.
 *
 * <p>대화를 처음 읽는 중(#387): 그 환경 줄과 Claude 를 쓴 폴더 줄 오른쪽에 대화 수 대신 도는 표시(애니메이션을 끄면 글자)를 두고, 10초가 넘으면
 * '아직 읽는 중'으로 바꾼다. 다 읽으면 대화 수로 돌아간다.
 */
public final class SidebarPanel {
    /** 기본 폭. 메인 창은 저장된 폭(#180, {@code SidebarSlot})으로 바꿔 놓는다. */
    public static final int DEFAULT_WIDTH = 280;
    /** 검색 결과가 없을 때 보이는 글자. */
    static final String NO_MATCH = Msg.SIDEBAR_NO_MATCH.text();

    /** 고른 항목의 기록 삭제(Delete). */
    static final String FORGET_KEY = "tanager.sidebar.forget";

    private static final String MENU_KEY = "tanager.sidebar.menu";
    private static final System.Logger LOG = System.getLogger(SidebarPanel.class.getName());
    private static final String ESCAPE = "tanager.sidebar.escape";
    private static final String TO_TREE = "tanager.sidebar.toTree";
    private static final String OPEN_KEY = "tanager.sidebar.open";
    private static final String RENAME_KEY = "tanager.sidebar.rename";
    // 시안 B 의 줄 높이
    private static final int ROW_HEIGHT = 26;
    // 패널 머리 높이와 « 버튼(24×24)
    private static final int HEADER_HEIGHT = 32;
    private static final int COLLAPSE_SIZE = 24;
    private static final int TASK_TICK_MS = 1000;

    private final QueryHistoryTreeUseCase query;
    private final ManageHistoryUseCase manage;
    private final Executor ui;
    private final SidebarInteractions interactions;
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode();
    private final DefaultTreeModel model = new DefaultTreeModel(root);
    private final JTree tree = new WideTree(model);
    private final JPanel panel = new JPanel(new BorderLayout());
    private final Map<NodeKey, DefaultMutableTreeNode> nodes = new HashMap<>();
    // 폴더 찾기 칸. 사이드바 안에는 놓지 않는다 — 제목 표시줄 가운데 찾기 상자가 품는다(#273)
    private final JTextField search = new JTextField();
    private final JLabel title = new JLabel(Msg.SIDEBAR_TITLE.text());
    private final ChromeButton collapse = new ChromeButton(
            ChromeIcon.Shape.COLLAPSE_LEFT, 14, new Dimension(COLLAPSE_SIZE, COLLAPSE_SIZE), ChromeButton.Mark.NONE);
    private final JLabel empty = new JLabel(NO_MATCH);
    // 폴더별 보일 대화 수("더 보기"로 늘린 것)와, 다시 그린 트리에서 더 보기를 누르면 보일 수
    private final Map<WorkspacePath, Integer> shownConversations = new HashMap<>();
    private final Map<WorkspacePath, Integer> nextPage = new HashMap<>();
    // 보관한 대화를 보이는 폴더(#377 "보관한 대화 보기"). 저장하지 않는다
    private final Set<WorkspacePath> showArchived = new HashSet<>();
    private Optional<ExpansionState> beforeSearch = Optional.empty();
    private Runnable leave = () -> {};
    private Runnable onCollapse = () -> {};
    private SidebarOpener opener = SidebarOpener.NONE;
    private SidebarConversations conversations = SidebarConversations.NONE;
    private InstantSource clock = InstantSource.system();
    private ZoneId zone = ZoneId.systemDefault();
    private final Locale locale = Locale.getDefault(Locale.Category.DISPLAY);
    private Consumer<ConversationScope> onSelect = _ -> {};
    // 대화를 처음 읽는 중 표시(#387): 움직임 설정 · '아직 읽는 중' 타이머 · 읽는 중인 것 · 도는 각도
    private Supplier<Motion> motion = () -> new Motion(Duration.ZERO, false);
    private Delay delay = Delay.NEVER;
    private ConversationReads reads = ConversationReads.NONE;
    private final Loop spin;
    private double turn;
    // 실행 중인 대화가 돌리는 일(#378)과, 일 줄의 경과 시간을 1초마다 다시 그리는 타이머(일이 있을 때만 돈다)
    private Map<ConversationRef, List<RunningTask>> tasks = Map.of();
    private final Timer taskTick = new Timer(TASK_TICK_MS, e -> repaintTasks());
    // 트리가 창에 붙어 있는가 — 붙어 있을 때만 타이머를 돌린다(테스트는 바꿔 끼운다)
    private BooleanSupplier attached;
    // 다시 투영하며 선택을 되살리는 중 — 사용자가 고른 것이 아니라 알리지 않는다
    private boolean restoring;
    private boolean pending;
    private boolean drawn;
    private boolean searching;
    private boolean showHidden;

    /** @param ui 다시 그리기를 미룰 실행기(EDT 다음 틱) */
    public SidebarPanel(QueryHistoryTreeUseCase query, ManageHistoryUseCase manage, Executor ui) {
        this(query, manage, ui, Optional.empty());
    }

    /** 클립보드 · 대화 상자를 바꿔 끼운다(테스트용). */
    SidebarPanel(
            QueryHistoryTreeUseCase query, ManageHistoryUseCase manage, Executor ui, SidebarInteractions interactions) {
        this(query, manage, ui, Optional.of(interactions));
    }

    private SidebarPanel(
            QueryHistoryTreeUseCase query,
            ManageHistoryUseCase manage,
            Executor ui,
            Optional<SidebarInteractions> interactions) {
        this.query = Objects.requireNonNull(query, "query");
        this.manage = Objects.requireNonNull(manage, "manage");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.interactions = interactions.orElseGet(() -> new SwingInteractions(panel));
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        // 줄 높이를 고정하고 큰 모델로 두어 줄 폭을 늘 지금 트리 폭으로 다시 잰다 — 폭을 바꿔도 말줄임 · 오른쪽 날짜가 따라간다
        tree.setRowHeight(ROW_HEIGHT);
        tree.setLargeModel(true);
        // 애니메이션을 끄면 Loop 는 돌지 않고 렌더러가 글자로 그린다. 보이는 준비 중 줄만 다시 그린다
        this.spin = new Loop(() -> motion.get(), fraction -> {
            turn = fraction;
            repaintPending();
        });
        tree.setCellRenderer(new SidebarRenderer(() -> turn, () -> clock.instant(), Messages.of(locale)));
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        Themed.background(tree, ColorToken.SIDEBAR);
        ToolTipManager.sharedInstance().registerComponent(tree);
        JScrollPane scroll = new JScrollPane(tree);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        Themed.background(scroll.getViewport(), ColorToken.SIDEBAR);
        Themed.background(panel, ColorToken.SIDEBAR);
        panel.setBorder(Themed.line(0, 0, 0, 1, ColorToken.BORDER));
        panel.setPreferredSize(new Dimension(DEFAULT_WIDTH, 0));
        layoutSearch();
        bindMenu();
        bindOpen();
        bindDrag();
        // 창에 붙거나 떨어질 때 경과 시간 타이머를 맞춘다(#378)
        attached = tree::isDisplayable;
        tree.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.DISPLAYABILITY_CHANGED) != 0) {
                attachmentChanged();
            }
        });
        tree.addTreeSelectionListener(e -> {
            if (!restoring) {
                selectedItem().flatMap(SidebarPanel::scopeOf).ifPresent(onSelect);
            }
        });
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.add(empty, BorderLayout.NORTH);
        body.add(scroll, BorderLayout.CENTER);
        panel.add(header(), BorderLayout.NORTH);
        panel.add(body, BorderLayout.CENTER);
    }

    // 패널 머리: "작업 폴더" + « 접기(ADR-0006 개정 창 구성 A "패널 접기 · 펴기")
    private JPanel header() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setPreferredSize(new Dimension(0, HEADER_HEIGHT));
        header.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 6));
        Themed.foreground(title, ColorToken.MUTED);
        header.add(title, BorderLayout.CENTER);
        collapse.setToolTipText(Msg.PANEL_COLLAPSE.text());
        collapse.addActionListener(e -> onCollapse.run());
        JPanel right = new JPanel(new java.awt.GridBagLayout());
        right.setOpaque(false);
        right.add(collapse);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    /** 패널 머리의 « 를 누르면 부른다(사이드바 접기). */
    public void onCollapse(Runnable action) {
        this.onCollapse = Objects.requireNonNull(action, "action");
    }

    /** 폴더 찾기 칸. 제목 표시줄 가운데 찾기 상자가 화면에 놓는다(#273). */
    public JTextField searchField() {
        return search;
    }

    // > 로 시작하면 명령이라 폴더는 거르지 않는다
    private String folderText() {
        return FindQuery.of(search.getText()).folderText();
    }

    /** 검색칸으로 포커스(Ctrl+Shift+F, #85). 검색어는 모두 고른다. */
    public void focusSearch() {
        search.requestFocusInWindow();
        search.selectAll();
    }

    /**
     * 제목 표시줄 검색 상자가 넘긴 글자로 검색한다(#255). 빈 글자(누르기)면 {@link #focusSearch} 와 같고, 글자는 친 것처럼 고른 부분을 바꾸거나
     * 커서 자리에 넣는다 — 그래서 누른 뒤의 첫 글자가 지난 검색어를 덮는다.
     */
    public void searchFor(String typed) {
        Objects.requireNonNull(typed, "typed");
        if (typed.isEmpty()) {
            focusSearch();
            return;
        }
        search.requestFocusInWindow();
        search.replaceSelection(typed);
    }

    /** 검색어가 빈 채로 Esc 를 누르면 부른다(터미널로 포커스, #85). */
    public void onLeave(Runnable action) {
        this.leave = Objects.requireNonNull(action, "action");
    }

    /**
     * 검색칸의 Esc: 검색어가 있으면 비우고 검색 전 펼침 상태로 돌아가고, 비어 있으면 {@link #onLeave} 의 동작을 한다. 검색어는 저장하지
     * 않는다.
     */
    void escape() {
        if (search.getText().isEmpty()) {
            leave.run();
            return;
        }
        search.setText("");
        refresh();
    }

    // 입력마다 다시 거른다(2000개 기준 수 ms, 한 틱에 한 번으로 합친다). ↓ 는 트리의 첫 결과로
    private void layoutSearch() {
        search.putClientProperty("JTextField.placeholderText", Msg.SIDEBAR_SEARCH_PLACEHOLDER.text());
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                requestRefresh();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                requestRefresh();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                requestRefresh();
            }
        });
        search.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ESCAPE"), ESCAPE);
        search.getActionMap().put(ESCAPE, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                escape();
            }
        });
        search.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("DOWN"), TO_TREE);
        search.getActionMap().put(TO_TREE, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (tree.getRowCount() > 0) {
                    tree.setSelectionRow(firstMatchRow());
                    tree.requestFocusInWindow();
                }
            }
        });
        Themed.foreground(empty, ColorToken.MUTED);
        empty.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        empty.setVisible(false);
    }

    private int firstMatchRow() {
        for (int row = 0; row < tree.getRowCount(); row++) {
            Object node = ((DefaultMutableTreeNode) tree.getPathForRow(row).getLastPathComponent()).getUserObject();
            if (node instanceof SidebarItem item && item.matched()) {
                return row;
            }
        }
        return 0;
    }

    /** 메인 창에 넣을 컴포넌트. */
    public JComponent component() {
        return panel;
    }

    /**
     * Claude Code 가 입력을 기다리는 창에서 도는 대화들(#375). 대화 줄의 초록 점 옆에 경고색 점을 찍는다 — 트리를 다시 투영하지 않고 다시 그리기만 한다
     * (줄 폭은 늘 트리 폭이라 점이 늘어도 자리가 모자라지 않는다). EDT 에서 부른다.
     */
    public void awaitingConversations(Set<ConversationRef> conversations) {
        Objects.requireNonNull(conversations, "conversations");
        if (tree.getCellRenderer() instanceof SidebarRenderer renderer) {
            renderer.awaiting(conversations);
            tree.repaint();
        }
    }

    /**
     * 실행 중인 대화가 돌리는 서브에이전트 · 백그라운드 명령이 바뀌었다(#378). 실행 중(초록 점)인 대화 줄 바로 아래에 일 줄을 놓도록 다시 투영하고, 일이 있는
     * 동안 경과 시간을 1초마다 다시 그린다. EDT 에서 부른다.
     */
    public void runningTasks(Map<ConversationRef, List<RunningTask>> next) {
        Objects.requireNonNull(next, "next");
        Map<ConversationRef, List<RunningTask>> copy = new HashMap<>();
        next.forEach((ref, list) -> copy.put(ref, List.copyOf(list)));
        tasks = Map.copyOf(copy);
        tick();
        requestRefresh();
    }

    /** 창에 붙거나 떨어졌다(트리의 계층 변화). EDT. */
    void attachmentChanged() {
        tick();
    }

    /** 붙어 있는가를 바꿔 끼운다(테스트용 — 화면 없이 붙음 · 뗌을 흉내). */
    void attachedBy(BooleanSupplier attached) {
        this.attached = Objects.requireNonNull(attached, "attached");
    }

    // 일이 있고 화면에 붙어 있을 때만 1초 타이머를 돌린다 — 떼어 낸 패널이 타이머로 남지 않게
    private void tick() {
        if (tasks.isEmpty() || !attached.getAsBoolean()) {
            taskTick.stop();
        } else if (!taskTick.isRunning()) {
            taskTick.start();
        }
    }

    /** 경과 시간을 다시 그리는 1초 타이머가 도는가(테스트용). */
    boolean ticking() {
        return taskTick.isRunning();
    }

    // 보이는 일 줄만 다시 그린다 — 줄 모양은 그대로고 경과 시간 글자만 바뀐다
    private void repaintTasks() {
        if (!attached.getAsBoolean()) {
            taskTick.stop();
            return;
        }
        for (int row = 0; row < tree.getRowCount(); row++) {
            Object node = ((DefaultMutableTreeNode) tree.getPathForRow(row).getLastPathComponent()).getUserObject();
            if (node instanceof SidebarItem item && item.kind() == SidebarItem.Kind.TASK) {
                Optional.ofNullable(tree.getRowBounds(row)).ifPresent(tree::repaint);
            }
        }
    }

    /** 다시 투영을 다음 EDT 틱에 한 번 한다. 그 사이의 요청은 합친다(이벤트가 몰려도 한 번). */
    public void requestRefresh() {
        if (pending) {
            return;
        }
        pending = true;
        ui.execute(() -> {
            pending = false;
            refresh();
        });
    }

    /**
     * 지금 바로 다시 투영한다. 처음에는 환경 노드와 '고정됨'을 펼친다. 검색 중에는 전부 펼치고, 검색이 끝나면 검색 전 펼침 상태로 돌아간다.
     */
    void refresh() {
        restoring = true;
        try {
            reproject();
        } finally {
            restoring = false;
        }
    }

    private void reproject() {
        ExpansionState before = capture();
        String text = folderText();
        boolean nowSearching = !text.isBlank();
        if (nowSearching && !searching) {
            beforeSearch = Optional.of(before);
        }
        HistoryTree next = query.tree(text, showHidden, Map.copyOf(shownConversations), Set.copyOf(showArchived));
        rebuild(next, nowSearching);
        model.reload();
        ExpansionState.Restored restored;
        if (!drawn) {
            restored = initial(next);
        } else if (nowSearching) {
            // 전부 편다 — 맞은 대화가 보이게
            restored = new ExpansionState.Restored(
                    Nodes.keys(next, true), before.restoreIn(next).selected());
        } else if (searching) {
            restored = beforeSearch.orElse(before).restoreIn(next);
            beforeSearch = Optional.empty();
        } else {
            restored = before.restoreIn(next);
        }
        drawn = true;
        searching = nowSearching;
        empty.setVisible(nowSearching && !hasMatch(next));
        for (NodeKey key : Nodes.keys(next, nowSearching)) {
            if (restored.expanded().contains(key)) {
                tree.expandPath(pathOf(key));
            }
        }
        // 검색 중에는 맞지 않은 대화의 줄이 없다
        restored.selected()
                .filter(nodes::containsKey)
                .ifPresentOrElse(key -> tree.setSelectionPath(pathOf(key)), tree::clearSelection);
    }

    /**
     * 사용자가 폴더 · 대화를 고르면 그 폴더(대화면 ID 도, #353)를 알린다 — 도구함 · 산출물 · Claude 데이터의 대상(#217). 환경 · '고정됨' 머리는 알리지 않는다. 다시 투영하며 선택을 되살릴 때도 알리지 않는다. EDT 에서 부른다.
     */
    public void onSelect(Consumer<ConversationScope> listener) {
        this.onSelect = Objects.requireNonNull(listener, "listener");
    }

    // 고른 노드가 가리키는 폴더 · 대화
    private static Optional<ConversationScope> scopeOf(SidebarItem item) {
        return item.target().flatMap(target -> switch (target) {
            case MenuTarget.Folder folder -> Optional.of(ConversationScope.of(folder.path()));
            case MenuTarget.Conversation c ->
                Optional.of(new ConversationScope(
                        c.conversation().cwd(), Optional.of(c.conversation().id())));
            case MenuTarget.Environment _ -> Optional.empty();
        });
    }

    /** 창을 여는 길을 붙인다(#91). 메인 창이 만든 뒤 한 번 부른다. EDT 에서 부른다. */
    public void opener(SidebarOpener next) {
        this.opener = Objects.requireNonNull(next, "next");
    }

    /** 이전 대화를 이어 하는 길을 붙인다(#219). 메인 창이 만든 뒤 한 번 부른다. EDT 에서 부른다. */
    public void conversations(SidebarConversations next) {
        this.conversations = Objects.requireNonNull(next, "next");
    }

    /** 준비 중 표시의 움직임 설정과 '아직 읽는 중' 타이머를 붙인다(#387). 메인 창이 만든 뒤 한 번 부른다. EDT 에서 부른다. */
    public void loading(Supplier<Motion> nextMotion, Delay nextDelay) {
        this.motion = Objects.requireNonNull(nextMotion, "nextMotion");
        this.delay = Objects.requireNonNull(nextDelay, "nextDelay");
    }

    /** 대화를 처음 읽는 중인 것이 바뀌었다(#387). 다시 그리고, 10초가 지날 때 한 번 더 그린다. EDT 에서 부른다. */
    public void conversationReads(ConversationReads next) {
        Objects.requireNonNull(next, "next");
        Instant now = clock.instant();
        // 새로 시작한 읽기에만 건다 — 같은 값을 다시 받아도 타이머가 늘지 않게
        for (Map.Entry<ImportOrigin, Instant> entry : next.loading().entrySet()) {
            Duration left = Loading.untilSlow(entry.getValue(), now);
            if (!entry.getValue().equals(reads.loading().get(entry.getKey())) && !left.isZero()) {
                delay.after(left, this::requestRefresh);
            }
        }
        this.reads = next;
        requestRefresh();
    }

    // 그 환경의 대화를 처음 읽는 중이면 보일 모양
    private Optional<Loading.Look> loadingIn(ShellEnvironment env) {
        return reads.since(env).map(since -> Loading.look(Loading.stage(since, clock.instant()), motion.get()));
    }

    /** 대화 날짜를 잴 시계 · 시간대(테스트용). */
    void clock(InstantSource nextClock, ZoneId nextZone) {
        this.clock = Objects.requireNonNull(nextClock, "nextClock");
        this.zone = Objects.requireNonNull(nextZone, "nextZone");
    }

    /** {@code item} 에서 열기 메뉴의 {@code entry} 를 한다(#91). EDT 에서 부른다. */
    void open(MenuItem entry, SidebarItem item) {
        if (!entry.enabled() || item.target().isEmpty()) {
            return;
        }
        MenuTarget target = item.target().orElseThrow();
        switch (entry.action()) {
            case OPEN_RIGHT -> openBeside(target, OpenPlacement.RIGHT);
            case OPEN_DOWN -> openBeside(target, OpenPlacement.DOWN);
            case OPEN_WITH -> folderOf(target).ifPresent(p -> opener.open(p, entry.profile(), Optional.empty()));
            case NEW_PANE -> {
                if (target instanceof MenuTarget.Environment(var env, boolean hidden)) {
                    opener.openHome(env);
                }
            }
            case OPEN_NEW_TAB ->
                conversationOf(target).ifPresent(c -> conversations.resume(c, Optional.of(OpenPlacement.NEW_TAB)));
            case CONTINUE_HERE ->
                claudeFolderOf(target)
                        .ifPresent(
                                path -> conversations.continueLatest(path, VisitSource.CLAUDE_CODE, Optional.empty()));
            default -> perform(entry.action(), item);
        }
    }

    // "여기서 claude --continue" 를 보이는 폴더(OpenMenu 와 같은 조건)
    private static Optional<WorkspacePath> claudeFolderOf(MenuTarget target) {
        return switch (target) {
            case MenuTarget.Folder folder ->
                folder.visit().filter(v -> v.usedBy(VisitSource.CLAUDE_CODE)).map(v -> folder.path());
            case MenuTarget.Environment _, MenuTarget.Conversation _ -> Optional.empty();
        };
    }

    private static Optional<PastConversation> conversationOf(MenuTarget target) {
        return target instanceof MenuTarget.Conversation c ? Optional.of(c.conversation()) : Optional.empty();
    }

    // 폴더는 포커스 창 옆에 그 경로를, 대화는 그 자리에서 이어서 한다
    private void openBeside(MenuTarget target, OpenPlacement placement) {
        switch (target) {
            case MenuTarget.Folder folder -> opener.open(folder.path(), Optional.empty(), Optional.of(placement));
            case MenuTarget.Conversation c -> conversations.resume(c.conversation(), Optional.of(placement));
            case MenuTarget.Environment _ -> {}
        }
    }

    private static Optional<WorkspacePath> folderOf(MenuTarget target) {
        return target instanceof MenuTarget.Folder folder ? Optional.of(folder.path()) : Optional.empty();
    }

    // 폴더 더블클릭 · Enter = 설정 자리에 기본 셸로 열기(§8.4). 더블클릭은 펼치기 대신 열기다 — 펼치기는 화살표 · 손잡이.
    // 대화 더블클릭 · Enter = 설정 자리에서 이어서 하기, 더 보기 한 번 누르기 · Enter = 20개 더(#219)
    private void bindOpen() {
        tree.setToggleClickCount(0);
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                Optional<SidebarItem> clicked = Optional.ofNullable(tree.getPathForLocation(e.getX(), e.getY()))
                        .map(path -> ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject())
                        .filter(SidebarItem.class::isInstance)
                        .map(SidebarItem.class::cast);
                if (e.getClickCount() == 1) {
                    clicked.ifPresent(SidebarPanel.this::showMore);
                } else if (e.getClickCount() == 2) {
                    clicked.ifPresent(SidebarPanel.this::openFolder);
                    clicked.ifPresent(SidebarPanel.this::resume);
                }
            }
        });
        tree.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), OPEN_KEY);
        tree.getActionMap().put(OPEN_KEY, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                selectedItem().ifPresent(item -> {
                    openFolder(item);
                    resume(item);
                    showMore(item);
                });
            }
        });
    }

    // 폴더를 창 영역으로 끌어 그 자리에 연다(#151). 더블클릭 · Enter · 메뉴는 그대로다. JTree 는 화면이 없으면 끌기를 켤 수 없다
    // (HeadlessException) — 테스트는 내보내는 값만 본다
    private void bindDrag() {
        tree.setTransferHandler(new FolderDragSource(Optional.ofNullable(tree.getTransferHandler())));
        if (!GraphicsEnvironment.isHeadless()) {
            tree.setDragEnabled(true);
        }
    }

    private void openFolder(SidebarItem item) {
        item.target()
                .flatMap(SidebarPanel::folderOf)
                .ifPresent(p -> opener.open(p, Optional.empty(), Optional.empty()));
    }

    private void resume(SidebarItem item) {
        item.target().flatMap(SidebarPanel::conversationOf).ifPresent(c -> conversations.resume(c, Optional.empty()));
    }

    // 더 보기: 그 폴더의 보일 수를 20 늘리고 바로 다시 그린다. 폴더는 펼친 채다
    private void showMore(SidebarItem item) {
        if (item.key() instanceof NodeKey.MoreConversations(WorkspacePath folder) && nextPage.containsKey(folder)) {
            shownConversations.put(folder, nextPage.get(folder));
            refresh();
        }
    }

    /** {@code item} 에서 메뉴의 {@code action} 을 한다(#86). 비활성 동작은 하지 않는다. EDT 에서 부른다. */
    void perform(MenuAction action, SidebarItem item) {
        Optional<MenuTarget> target = item.target();
        boolean enabled = target.map(FolderMenu::items).orElse(List.of()).stream()
                .anyMatch(menu -> menu.action() == action && menu.enabled());
        if (!enabled) {
            return;
        }
        switch (action) {
            case COPY_PATH -> pathOf(target.orElseThrow()).ifPresent(path -> interactions.copy(path.path()));
            case COPY_SUMMARY ->
                conversationOf(target.orElseThrow())
                        .flatMap(PastConversation::title)
                        .ifPresent(interactions::copy);
            case PIN, UNPIN -> visitOf(item).ifPresent(v -> report(manage.pin(v.path(), action == MenuAction.PIN)));
            case ALIAS ->
                visitOf(item)
                        .ifPresent(v -> interactions
                                .editAlias(v.alias().map(Alias::value))
                                .ifPresent(alias -> report(manage.alias(v.path(), alias))));
            case HIDE, UNHIDE -> visitOf(item).ifPresent(v -> report(manage.hide(v.path(), action == MenuAction.HIDE)));
            case FORGET ->
                visitOf(item)
                        .filter(v -> !FolderMenu.needsConfirm(v) || interactions.confirmForget(item.label()))
                        .ifPresent(v -> report(manage.forget(v.path())));
            case TOGGLE_HIDDEN -> {
                showHidden = !showHidden;
                refresh();
            }
            case RENAME_CONVERSATION -> conversationTarget(target.orElseThrow()).ifPresent(this::rename);
            case ARCHIVE, UNARCHIVE ->
                conversationTarget(target.orElseThrow())
                        .ifPresent(c -> reportLabel(
                                manage.archiveConversation(c.conversation().key(), action == MenuAction.ARCHIVE)));
            case TOGGLE_ARCHIVED -> {
                if (target.orElseThrow() instanceof MenuTarget.Folder folder) {
                    if (!showArchived.remove(folder.path())) {
                        showArchived.add(folder.path());
                    }
                    refresh();
                }
            }
            case EXPAND_ALL, COLLAPSE_ALL -> expandAll(item.key(), action == MenuAction.EXPAND_ALL);
            // 열기 동작은 open(MenuItem, …) 이 한다 — FolderMenu 항목이 아니라 여기까지 오지 않는다
            case OPEN_RIGHT, OPEN_DOWN, OPEN_WITH, NEW_PANE, OPEN_NEW_TAB, CONTINUE_HERE -> {}
        }
    }

    private static Optional<MenuTarget.Conversation> conversationTarget(MenuTarget target) {
        return target instanceof MenuTarget.Conversation c ? Optional.of(c) : Optional.empty();
    }

    // 입력칸에는 Tanager 이름, 없으면 Claude Code /rename 이름을 먼저 보인다(#377). /rename 이름을 그대로 두고 확인하면 Tanager 이름을
    // 지운다 — 같은 글자를 저장해 두면 나중에 Claude Code 에서 바꾼 이름이 가려진다
    private void rename(MenuTarget.Conversation target) {
        PastConversation c = target.conversation();
        interactions
                .editConversationName(target.name().or(c::customTitle))
                .map(name ->
                        name.map(String::strip).filter(n -> !c.customTitle().equals(Optional.of(n))))
                .ifPresent(name -> reportLabel(manage.renameConversation(c.key(), name)));
    }

    private static Optional<WorkspacePath> pathOf(MenuTarget target) {
        return switch (target) {
            case MenuTarget.Folder folder -> Optional.of(folder.path());
            case MenuTarget.Conversation c -> Optional.of(c.conversation().cwd());
            case MenuTarget.Environment _ -> Optional.empty();
        };
    }

    private static Optional<VisitedDirectory> visitOf(SidebarItem item) {
        return item.target()
                .filter(MenuTarget.Folder.class::isInstance)
                .flatMap(target -> ((MenuTarget.Folder) target).visit());
    }

    // 바뀐 이력은 HistoryChanged 로 트리에 다시 그려진다. 거부(그사이 지워짐 등)는 남기기만 한다
    private static void report(CompletionStage<Result<VisitedDirectory, HistoryError>> reply) {
        reply.whenComplete((result, failure) -> {
            if (failure != null) {
                LOG.log(System.Logger.Level.WARNING, "이력을 바꾸지 못했다", failure);
            } else {
                result.error().ifPresent(error -> LOG.log(System.Logger.Level.INFO, "이력 변경 거부: {0}", error));
            }
        });
    }

    // 바뀐 표시 정보는 HistoryChanged 로 트리에 다시 그려진다. 거부(그사이 대화가 사라짐 등)는 남기기만 한다 — 내용은 로그에 싣지 않는다
    private static void reportLabel(CompletionStage<Result<ConversationLabel, HistoryError>> reply) {
        reply.whenComplete((result, failure) -> {
            if (failure != null) {
                LOG.log(System.Logger.Level.WARNING, "대화 표시 정보를 바꾸지 못했다", failure);
            } else {
                result.error()
                        .ifPresent(error -> LOG.log(
                                System.Logger.Level.INFO,
                                "대화 표시 정보 변경 거부: {0}",
                                error.getClass().getSimpleName()));
            }
        });
    }

    private void expandAll(NodeKey key, boolean expand) {
        DefaultMutableTreeNode top = nodes.get(key);
        java.util.Enumeration<javax.swing.tree.TreeNode> all = top.depthFirstEnumeration();
        List<TreePath> paths = new java.util.ArrayList<>();
        while (all.hasMoreElements()) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) all.nextElement();
            if (!node.isLeaf()) {
                paths.add(new TreePath(node.getPath()));
            }
        }
        // 펼칠 때는 위에서 아래로, 접을 때는 아래에서 위로
        if (expand) {
            java.util.Collections.reverse(paths);
            paths.forEach(tree::expandPath);
        } else {
            paths.forEach(tree::collapsePath);
        }
    }

    // 마우스 오른쪽 · 메뉴 키 · Shift+F10 으로 메뉴, Delete 로 기록 삭제(§8.4)
    private void bindMenu() {
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popupIfTrigger(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popupIfTrigger(e);
            }
        });
        tree.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("CONTEXT_MENU"), MENU_KEY);
        tree.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("shift F10"), MENU_KEY);
        tree.getActionMap().put(MENU_KEY, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                Optional.ofNullable(tree.getSelectionPath()).ifPresent(path -> {
                    Rectangle bounds = tree.getPathBounds(path);
                    showMenu(path, bounds.x, bounds.y + bounds.height);
                });
            }
        });
        // F2: 대화는 이름 바꾸기, 폴더는 별칭(#377). JTree 기본 F2(편집 시작)는 편집하지 않는 트리라 쓰지 않는다
        tree.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("F2"), RENAME_KEY);
        tree.getActionMap().put(RENAME_KEY, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                selectedItem().ifPresent(item -> {
                    perform(MenuAction.RENAME_CONVERSATION, item);
                    perform(MenuAction.ALIAS, item);
                });
            }
        });
        tree.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("DELETE"), FORGET_KEY);
        tree.getActionMap().put(FORGET_KEY, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                selectedItem().ifPresent(item -> perform(MenuAction.FORGET, item));
            }
        });
    }

    private void popupIfTrigger(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        Optional.ofNullable(tree.getPathForLocation(e.getX(), e.getY())).ifPresent(path -> {
            tree.setSelectionPath(path);
            showMenu(path, e.getX(), e.getY());
        });
    }

    private void showMenu(TreePath path, int x, int y) {
        Object user = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        if (!(user instanceof SidebarItem item) || item.target().isEmpty()) {
            return;
        }
        MenuTarget target = item.target().orElseThrow();
        // 폴더의 열기 후보는 셸 목록 · 설정 · 경로 변환이 필요해 EDT 밖에서 구한 뒤 띄운다
        if (target instanceof MenuTarget.Folder folder) {
            opener.choices(folder.path(), choices -> popup(item, OpenMenu.entries(target, choices), x, y));
        } else {
            popup(item, OpenMenu.entries(target, new OpenChoices(Optional.empty(), List.of())), x, y);
        }
    }

    private void popup(SidebarItem item, List<MenuEntry> opens, int x, int y) {
        JPopupMenu menu = new JPopupMenu();
        for (MenuEntry entry : opens) {
            menu.add(component(entry, item));
        }
        List<MenuItem> others = FolderMenu.items(item.target().orElseThrow());
        if (!opens.isEmpty() && !others.isEmpty()) {
            menu.addSeparator();
        }
        for (MenuItem entry : others) {
            menu.add(component(entry, item));
        }
        if (menu.getComponentCount() > 0 && tree.isShowing()) {
            menu.show(tree, x, y);
        }
    }

    private javax.swing.JMenuItem component(MenuEntry entry, SidebarItem item) {
        return switch (entry) {
            case MenuItem one -> {
                JMenuItem row = new JMenuItem(one.label());
                row.setEnabled(one.enabled());
                row.addActionListener(event -> open(one, item));
                yield row;
            }
            case Submenu sub -> {
                javax.swing.JMenu menu = new javax.swing.JMenu(sub.label());
                menu.setEnabled(sub.enabled());
                sub.reason().ifPresent(menu::setToolTipText);
                for (MenuItem one : sub.items()) {
                    menu.add(component(one, item));
                }
                yield menu;
            }
        };
    }

    private Optional<SidebarItem> selectedItem() {
        return Optional.ofNullable(tree.getSelectionPath())
                .map(path -> ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject())
                .filter(SidebarItem.class::isInstance)
                .map(SidebarItem.class::cast);
    }

    /** 준비 중 원호가 도는 중인가(테스트용). */
    boolean loadingTurning() {
        return spin.running();
    }

    /** 준비 중 표시가 붙은 줄 번호(위에서 아래로). */
    List<Integer> pendingRows() {
        List<Integer> rows = new ArrayList<>();
        for (int row = 0; row < tree.getRowCount(); row++) {
            Object node = ((DefaultMutableTreeNode) tree.getPathForRow(row).getLastPathComponent()).getUserObject();
            if (node instanceof SidebarItem item && item.decoration() instanceof SidebarItem.Decoration.Pending) {
                rows.add(row);
            }
        }
        return rows;
    }

    // 원호 한 프레임: 화면에 없으면 건너뛰고, 보이는 준비 중 줄의 칸만 다시 그린다
    private void repaintPending() {
        if (!tree.isShowing()) {
            return;
        }
        Rectangle visible = tree.getVisibleRect();
        for (int row : pendingRows()) {
            Rectangle bounds = tree.getRowBounds(row);
            if (bounds != null && bounds.intersects(visible)) {
                tree.repaint(bounds);
            }
        }
    }

    /** 트리(테스트용). */
    JTree tree() {
        return tree;
    }

    /** 패널 머리의 « (테스트용). */
    ChromeButton collapseButton() {
        return collapse;
    }

    /** 패널 머리 제목(테스트용). */
    JLabel title() {
        return title;
    }

    /** 결과 없음 글자(테스트용). */
    JLabel emptyState() {
        return empty;
    }

    private ExpansionState capture() {
        Set<NodeKey> expanded = new java.util.HashSet<>();
        for (Map.Entry<NodeKey, DefaultMutableTreeNode> entry : nodes.entrySet()) {
            if (tree.isExpanded(new TreePath(entry.getValue().getPath()))) {
                expanded.add(entry.getKey());
            }
        }
        Optional<NodeKey> selected = Optional.ofNullable(tree.getSelectionPath())
                .map(path -> ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject())
                .filter(SidebarItem.class::isInstance)
                .map(item -> ((SidebarItem) item).key());
        return new ExpansionState(expanded, selected);
    }

    // 맞은 것이 없어도 환경 노드는 남을 수 있다 — 맞은 노드(대화 요약에 맞은 대화 포함, #214)가 있는지로 본다
    private static boolean hasMatch(HistoryTree tree) {
        if (tree.pinned().stream().anyMatch(PinnedEntry::matched)) {
            return true;
        }
        return tree.environments().stream().anyMatch(env -> hasMatch(env.children()));
    }

    private static boolean hasMatch(List<TreeNode> nodes) {
        for (TreeNode node : nodes) {
            boolean matched = switch (node) {
                case TreeNode.Folder folder -> folder.matched() || hasMatch(folder.children());
                case TreeNode.Conversation conversation -> conversation.matched();
                case TreeNode.MoreConversations _ -> false;
            };
            if (matched) {
                return true;
            }
        }
        return false;
    }

    private static ExpansionState.Restored initial(HistoryTree tree) {
        Set<NodeKey> open = new java.util.HashSet<>();
        if (!tree.pinned().isEmpty()) {
            open.add(new NodeKey.PinnedSection());
        }
        for (EnvironmentNode env : tree.environments()) {
            open.add(new NodeKey.Environment(env.env()));
        }
        return new ExpansionState.Restored(open, Optional.empty());
    }

    private TreePath pathOf(NodeKey key) {
        return new TreePath(nodes.get(key).getPath());
    }

    private void rebuild(HistoryTree next, boolean searching) {
        root.removeAllChildren();
        nodes.clear();
        nextPage.clear();
        if (!next.pinned().isEmpty()) {
            DefaultMutableTreeNode section = add(
                    root,
                    new SidebarItem(
                            new NodeKey.PinnedSection(),
                            SidebarText.PINNED_SECTION,
                            Optional.empty(),
                            Optional.empty(),
                            SidebarItem.Kind.PINNED_SECTION,
                            false,
                            Optional.empty(),
                            false,
                            false));
            for (PinnedEntry pinned : next.pinned()) {
                add(
                        section,
                        new SidebarItem(
                                new NodeKey.Pinned(pinned.entry().path()),
                                pinned.label(),
                                Optional.empty(),
                                Optional.of(SidebarText.folderTooltip(
                                        pinned.entry().path(), Optional.of(pinned.entry()), zone, pinned.missing())),
                                SidebarItem.Kind.PINNED,
                                pinned.matched(),
                                Optional.of(new MenuTarget.Folder(pinned.entry().path(), Optional.of(pinned.entry()))),
                                false,
                                pinned.missing()));
            }
        }
        boolean spinning = false;
        for (EnvironmentNode env : next.environments()) {
            Optional<Loading.Look> loading = loadingIn(env.env());
            spinning |= loading.map(Loading.Look::spins).orElse(false);
            DefaultMutableTreeNode envNode = add(
                    root,
                    new SidebarItem(
                            new NodeKey.Environment(env.env()),
                            SidebarText.environment(env.env()),
                            Optional.empty(),
                            loading.map(look ->
                                    SidebarText.loadingTooltip(SidebarText.environment(env.env()), look.stage())),
                            SidebarItem.Kind.ENVIRONMENT,
                            false,
                            Optional.of(new MenuTarget.Environment(env.env(), showHidden)),
                            false,
                            false,
                            loading.<SidebarItem.Decoration>map(SidebarItem.Decoration.Pending::new)
                                    .orElseGet(SidebarItem.Decoration.None::new)));
            addAll(envNode, env.children(), searching, loading);
        }
        if (spinning) {
            spin.start();
        } else {
            spin.stop();
        }
    }

    // 폴더의 자식은 대화 → 더 보기 → 하위 폴더 순이다(#322 — Nodes.keys 와 같은 순서)
    // loading: 이 환경의 대화를 처음 읽는 중이면 그 모양 — Claude 를 쓴 폴더는 대화 수 대신 그것을 보인다(#387)
    private void addAll(
            DefaultMutableTreeNode parent, List<TreeNode> children, boolean searching, Optional<Loading.Look> loading) {
        for (TreeNode child : children) {
            switch (child) {
                case TreeNode.Folder folder -> {
                    boolean claude = usedByClaude(folder);
                    Optional<Loading.Look> waiting = claude ? loading : Optional.empty();
                    String plain = SidebarText.claudeTooltip(
                            SidebarText.folderTooltip(folder.path(), folder.visit(), zone, folder.missing()), claude);
                    String tooltip = waiting.map(look -> SidebarText.loadingTooltip(plain, look.stage()))
                            .orElse(plain);
                    DefaultMutableTreeNode node = add(
                            parent,
                            new SidebarItem(
                                    Nodes.keyOf(folder),
                                    folder.label(),
                                    SidebarText.secondary(folder.visit().flatMap(v -> v.alias())),
                                    Optional.of(tooltip),
                                    SidebarItem.Kind.FOLDER,
                                    folder.matched(),
                                    Optional.of(new MenuTarget.Folder(
                                            folder.path(),
                                            folder.visit(),
                                            folder.archived(),
                                            showArchived.contains(folder.path()))),
                                    folder.visit().map(v -> v.hidden()).orElse(false),
                                    folder.missing(),
                                    decoration(claude, waiting, folder.conversations())));
                    addConversations(node, ConversationRows.of(folder, searching), searching);
                    addAll(node, Nodes.folders(folder), searching, loading);
                }
                // 폴더가 맡는다 — addConversations
                case TreeNode.Conversation _, TreeNode.MoreConversations _ -> {}
            }
        }
    }

    private static SidebarItem.Decoration decoration(
            boolean claude, Optional<Loading.Look> waiting, int conversations) {
        if (waiting.isPresent()) {
            return new SidebarItem.Decoration.Pending(waiting.get());
        }
        return claude ? new SidebarItem.Decoration.ClaudeUse(conversations) : new SidebarItem.Decoration.None();
    }

    // 폴더 줄의 Claude 사용 표시: 이력 출처가 claude-code 이거나 대화가 붙었다
    private static boolean usedByClaude(TreeNode.Folder folder) {
        return folder.conversations() > 0
                || folder.visit().map(v -> v.usedBy(VisitSource.CLAUDE_CODE)).orElse(false);
    }

    // 폴더 바로 아래의 대화 줄 · 더 보기(#322). 검색 중에는 맞은 대화만이다
    private void addConversations(
            DefaultMutableTreeNode folderNode, ConversationRows conversations, boolean searching) {
        String text = folderText();
        for (TreeNode.Conversation row : conversations.rows()) {
            PastConversation c = row.conversation();
            String summary = ConversationText.label(row);
            add(
                    folderNode,
                    new SidebarItem(
                            Nodes.keyOf(row),
                            summary,
                            Optional.empty(),
                            Optional.of(SidebarText.conversationTooltip(row, zone, locale)),
                            SidebarItem.Kind.CONVERSATION,
                            row.matched(),
                            Optional.of(
                                    new MenuTarget.Conversation(c, row.name().map(Alias::value), row.archived())),
                            row.archived(),
                            false,
                            new SidebarItem.Decoration.Dated(
                                    ConversationDates.compact(c.lastActive(), clock.instant(), zone),
                                    searching && row.matched()
                                            ? ConversationText.find(summary, text)
                                            : Optional.empty(),
                                    row.running())));
            // 실행 중인 대화만 — 끝난 대화의 일이 늦게 남아 있어도 그리지 않는다(#378)
            if (row.running()) {
                for (SidebarItem task : TaskRows.of(c.ref(), tasks.getOrDefault(c.ref(), List.of()), zone, locale)) {
                    add(folderNode, task);
                }
            }
        }
        conversations.more().ifPresent(count -> {
            nextPage.put(conversations.folder(), conversations.shownAfterMore());
            add(
                    folderNode,
                    new SidebarItem(
                            new NodeKey.MoreConversations(conversations.folder()),
                            Msg.SIDEBAR_CONVERSATIONS_MORE.text(count),
                            Optional.empty(),
                            Optional.empty(),
                            SidebarItem.Kind.MORE_CONVERSATIONS,
                            false,
                            Optional.empty(),
                            false,
                            false));
        });
    }

    private DefaultMutableTreeNode add(DefaultMutableTreeNode parent, SidebarItem item) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(item);
        parent.add(node);
        nodes.put(item.key(), node);
        return node;
    }

    /** 늘 뷰포트 폭을 쓰는 트리 — 줄은 그 폭 안에서 말줄임하고 날짜 · 대화 수를 오른쪽 끝에 둔다(가로 스크롤 없음). */
    private static final class WideTree extends JTree {
        WideTree(DefaultTreeModel model) {
            super(model);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }
    }
}
