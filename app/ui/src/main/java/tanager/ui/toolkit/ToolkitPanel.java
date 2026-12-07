package tanager.ui.toolkit;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import tanager.application.port.in.QueryToolkitUseCase;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.OutdatedTool;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitView;
import tanager.domain.toolkit.ToolkitWarning;
import tanager.ui.chrome.ChromeButton;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Animator;
import tanager.ui.motion.Motion;
import tanager.ui.motion.Spin;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;
import tanager.ui.toolkit.ToolkitController.ToolkitScreen;
import tanager.ui.toolkit.ToolkitRows.Row;

/**
 * 도구함 패널 ④(ADR-0006 개정 #203 — 도구함 C, #217). 위에서부터 머리줄(도구함 · 폴더 + 새로고침) · 2px 진행 막대 · 공급자 칩(둘 이상일 때) · 거르기
 * 칸(Ctrl+F) · 경고 띠 · 범위 그룹(Local · Global, #324) 안의 접는 종류 섹션 목록. 상세는 줄 아래에서 펼친다(한 번에 하나). 목록 모양은
 * {@link ToolkitRows}, 상세 글자는 {@link ToolkitDetail} 이 정하고 이 클래스는 그리기만 한다. 비밀값은 도메인에 없어 그릴 수 없다.
 *
 * <p>EDT 에서만 쓴다. 상태는 화면 상태({@link ToolkitRows.State})뿐이고 도구함 내용은 {@link #show} 로 받는다.
 */
public final class ToolkitPanel {
    /** 줄 높이(ADR-0006 개정 #203). */
    static final int HEADER_HEIGHT = 32;

    static final int ITEM_HEIGHT = 26;
    static final int SECTION_HEIGHT = 28;
    static final int FILTER_HEIGHT = 28;
    static final int WARNING_HEIGHT = 30;
    static final int CHIP_ROW_HEIGHT = 28;
    static final int CHIP_MIN_WIDTH = 48;
    static final int SECTION_INDENT = 8;
    /** 그룹 안의 종류 섹션은 그룹 머리({@link #SECTION_INDENT})보다 한 단계 안이다(#324). */
    static final int NESTED_SECTION_INDENT = 16;

    static final int ITEM_INDENT = 32;
    static final int PROGRESS_HEIGHT = 2;
    /** 경로 복사 버튼이 ✓ · 복사됨으로 있는 시간(#312). */
    static final Duration COPIED_FOR = Duration.ofMillis(1200);

    private static final int SKELETON_ROWS = 6;
    private static final int SPIN_MILLIS = 50;
    private static final float SMALL_FONT = 12f;
    private static final String FOCUS_FILTER = "tanager.toolkit.focusFilter";
    private static final String TYPE_EXPANDED = "tanager.toolkit.typeExpanded";
    private static final String COPY_EXPANDED = "tanager.toolkit.copyExpanded";
    // 줄 컴포넌트에 단 "흐리게 그림" 표시(테스트가 읽는다)
    private static final String MUTED_KEY = "tanager.toolkit.muted";

    private final QueryToolkitUseCase query;
    private final Supplier<Motion> motion;
    private final InstantSource clock;
    private final ZoneId zone;
    private final ToolkitController.Delay delay;
    private final JPanel panel = new JPanel(new BorderLayout());
    private final JLabel title = new JLabel(Msg.TOOLKIT_TITLE.text());
    private final ToolkitIcon refreshIcon = new ToolkitIcon(ToolkitIcon.Shape.REFRESH, ColorToken.MUTED, 14);
    private final JButton refresh = new JButton(refreshIcon);
    // 패널 머리 « 접기 — 왼쪽 사이드바를 접는다(#273 · #287, ADR-0006 개정 2026-12-01)
    private final ChromeButton collapse =
            new ChromeButton(ChromeIcon.Shape.COLLAPSE_LEFT, 14, new Dimension(24, 24), ChromeButton.Mark.NONE);
    private Runnable onCollapse = () -> {};
    private final ProgressLine progress = new ProgressLine();
    // 그 환경의 AI 도구가 최소 버전보다 낮다(#392)
    private final OutdatedBanner outdated = new OutdatedBanner();
    private final JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
    private final JTextField filter = new JTextField();
    private final JPanel filterRow = new JPanel(new BorderLayout());
    private final JButton warning = new JButton();
    private final RowsPanel rows = new RowsPanel();
    private final JScrollPane scroll = new JScrollPane(rows);
    private final JPanel message = new JPanel();
    private final JLabel messageText = new JLabel();
    private final JLabel messageDetail = new JLabel();
    private final JButton reread = new JButton(Msg.TOOLKIT_REREAD.text());
    private final JPanel body = new JPanel(new BorderLayout());
    private final Timer spinner = new Timer(SPIN_MILLIS, e -> spin());
    // 새로고침 ↻ 가 한 바퀴 돈다(#308) — 누르면 바로, 진행 표시가 뜨면 끝날 때까지
    private final Spin refreshSpin;
    private ToolkitRows.State state;
    private ToolkitScreen screen = ToolkitScreen.NONE;
    private List<Row> shown = List.of();
    private final List<JComponent> rowComponents = new ArrayList<>();
    private Optional<ToolkitDetail> openDetail = Optional.empty();
    private Optional<DetailClip> openClip = Optional.empty();
    // 지난 그리기에서 펼쳐 있던 항목 — 새로 펼친 것만 전환한다
    private Optional<ToolkitItem> revealed = Optional.empty();
    private ActionLayout actionLayout = ActionLayout.ICONS;
    private ToolkitActions actions = ToolkitActions.NONE;
    private Runnable onRefresh = () -> {};
    private Runnable onCollapsedChanged = () -> {};
    private double spin;
    // 경로 복사의 ✓ 표시(#312): 복사한 항목 · 누를 때마다 올리는 세대(지난 타이머를 가린다) · 지금 상세의 복사 버튼
    private Optional<ToolkitItem> copied = Optional.empty();
    private long copiedGeneration;
    private Optional<JButton> copyButton = Optional.empty();

    /**
     * @param query 가린 항목 · 수정 시각을 묻는다(순수 · 빠름 — EDT 에서 부른다)
     * @param motion 상세 펼침 · 도는 표시의 움직임. 끄면 바로 바뀌고 돌지 않는다
     * @param collapsed 저장된 접은 그룹 · 섹션
     */
    public ToolkitPanel(
            QueryToolkitUseCase query,
            Supplier<Motion> motion,
            Set<ToolkitFold> collapsed,
            InstantSource clock,
            ZoneId zone) {
        this(query, motion, collapsed, clock, zone, ToolkitPanel::swingDelay);
    }

    /**
     * 타이머를 고르는 생성자.
     *
     * @param delay 경로 복사 ✓ 표시를 되돌리는 일회용 타이머(테스트는 손으로 돌린다)
     */
    ToolkitPanel(
            QueryToolkitUseCase query,
            Supplier<Motion> motion,
            Set<ToolkitFold> collapsed,
            InstantSource clock,
            ZoneId zone,
            ToolkitController.Delay delay) {
        this.delay = Objects.requireNonNull(delay, "delay");
        this.query = Objects.requireNonNull(query, "query");
        this.motion = Objects.requireNonNull(motion, "motion");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.zone = Objects.requireNonNull(zone, "zone");
        this.state = ToolkitRows.State.initial(collapsed);
        this.refreshSpin = new Spin(motion, new Spin.Face() {
            @Override
            public void turn(double fraction) {
                refreshIcon.turn(fraction);
                refresh.repaint();
            }

            @Override
            public void highlight(boolean on) {
                refreshIcon.color(on ? ColorToken.ACCENT : ColorToken.MUTED);
                refresh.repaint();
            }
        });
        Themed.background(panel, ColorToken.SIDEBAR);
        // 왼쪽 사이드바 자리(#287)라 작업 폴더와 같이 오른쪽 경계 선 — 끌어 폭을 바꾸는 곳(#294)
        panel.setBorder(Themed.line(0, 0, 0, 1, ColorToken.BORDER));
        panel.add(top(), BorderLayout.NORTH);
        body.setOpaque(false);
        panel.add(body, BorderLayout.CENTER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        Themed.background(scroll.getViewport(), ColorToken.SIDEBAR);
        layoutMessage();
        bindKeys();
        panel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                // 폭에 따라 동작 버튼 · 설명이 바뀐다 — 모양이 바뀔 때만 다시 그린다
                ActionLayout next = ActionLayout.of(panel.getWidth());
                if (next != actionLayout) {
                    actionLayout = next;
                    renderRows();
                }
            }
        });
        render();
    }

    /** 메인 창에 놓을 컴포넌트. */
    public JComponent component() {
        return panel;
    }

    /** 새로고침 · 다시 읽기를 눌렀을 때. */
    public void onRefresh(Runnable action) {
        this.onRefresh = Objects.requireNonNull(action, "action");
    }

    /** 패널 머리의 « 를 누르면 부른다(사이드바 접기, #273 · #287). */
    public void onCollapse(Runnable action) {
        this.onCollapse = Objects.requireNonNull(action, "action");
    }

    /** 패널 머리의 « (테스트용). */
    ChromeButton collapseButton() {
        return collapse;
    }

    /** 그룹 · 섹션을 접거나 폈을 때(저장할 때). */
    public void onCollapsedChanged(Runnable action) {
        this.onCollapsedChanged = Objects.requireNonNull(action, "action");
    }

    /** 동작 버튼이 할 일(#218). 기본 {@link ToolkitActions#NONE} 이면 버튼이 꺼져 있다. */
    public void actions(ToolkitActions next) {
        this.actions = Objects.requireNonNull(next, "next");
        renderRows();
    }

    /**
     * 동작을 할 수 있는지가 바뀌었을 수 있다(포커스 창 · 그 셸의 상태, #218). 펼친 상세가 있으면 버튼을 다시 그린다. EDT 에서 부른다.
     */
    public void actionsChanged() {
        if (state.expanded().isPresent()) {
            renderRows();
        }
    }

    /** 접은 그룹 · 섹션(저장할 것). */
    public Set<ToolkitFold> collapsed() {
        return state.collapsed();
    }

    /** 거르기 칸으로 간다(Ctrl+F). */
    public void focusFilter() {
        filter.requestFocusInWindow();
        filter.selectAll();
    }

    /** 도구함 위의 최소 버전 안내(#392). 비면 숨는다. EDT 에서 부른다. */
    public void outdated(List<OutdatedTool> tools) {
        outdated.show(tools);
        panel.revalidate();
        panel.repaint();
    }

    /** 컨트롤러가 정한 화면을 그린다. */
    public void show(ToolkitScreen next) {
        Objects.requireNonNull(next, "next");
        if (!next.view().map(ToolkitView::path).equals(screen.view().map(ToolkitView::path))) {
            // 다른 경로의 목록이면 칩 · 펼친 상세는 이어 가지 않는다(거르기 · 접기는 남는다)
            state = new ToolkitRows.State(state.collapsed(), state.filter(), Optional.empty(), Optional.empty());
        }
        screen = next;
        render();
    }

    // ---- 그리기 ----

    private JComponent top() {
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JPanel header = fixed(new JPanel(new BorderLayout()), HEADER_HEIGHT);
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(0, SECTION_INDENT + 2, 0, 4));
        Themed.foreground(title, ColorToken.TEXT);
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        header.add(title, BorderLayout.CENTER);
        flat(refresh);
        refresh.setToolTipText(Msg.TOOLKIT_REFRESH.text());
        refresh.addActionListener(e -> refreshClicked());
        collapse.setToolTipText(Msg.PANEL_COLLAPSE.text());
        collapse.addActionListener(e -> onCollapse.run());
        JPanel buttons = new JPanel(new java.awt.GridBagLayout());
        buttons.setOpaque(false);
        buttons.add(refresh);
        buttons.add(collapse);
        header.add(buttons, BorderLayout.EAST);
        top.add(header);
        top.add(progress);
        top.add(outdated.component());
        chips.setOpaque(false);
        fixed(chips, CHIP_ROW_HEIGHT);
        top.add(chips);
        filter.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, Msg.TOOLKIT_FILTER_PLACEHOLDER.text());
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                filterChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filterChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filterChanged();
            }
        });
        filterRow.setOpaque(false);
        filterRow.setBorder(new EmptyBorder(0, SECTION_INDENT, 2, SECTION_INDENT));
        filterRow.add(filter, BorderLayout.CENTER);
        fixed(filterRow, FILTER_HEIGHT + 2);
        top.add(filterRow);
        flat(warning);
        warning.setHorizontalAlignment(SwingConstants.LEFT);
        warning.setIcon(new ToolkitIcon(ToolkitIcon.Shape.WARN, ColorToken.WARN, 12));
        warning.setIconTextGap(6);
        Themed.background(warning, ColorToken.HEADER);
        Themed.foreground(warning, ColorToken.TEXT);
        warning.setOpaque(true);
        warning.setBorder(new EmptyBorder(0, SECTION_INDENT + 2, 0, SECTION_INDENT));
        warning.addActionListener(e -> showWarnings());
        fixed(warning, WARNING_HEIGHT);
        top.add(warning);
        for (Component child : top.getComponents()) {
            ((JComponent) child).setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        return top;
    }

    private void layoutMessage() {
        message.setOpaque(false);
        message.setLayout(new BoxLayout(message, BoxLayout.Y_AXIS));
        message.setBorder(new EmptyBorder(24, 16, 16, 16));
        Themed.foreground(messageText, ColorToken.TEXT);
        Themed.foreground(messageDetail, ColorToken.MUTED);
        reread.addActionListener(e -> refreshClicked());
        for (JComponent part : List.<JComponent>of(messageText, messageDetail, reread)) {
            part.setAlignmentX(Component.CENTER_ALIGNMENT);
        }
        message.add(messageText);
        message.add(Box.createVerticalStrut(4));
        message.add(messageDetail);
        message.add(Box.createVerticalStrut(12));
        message.add(reread);
    }

    private void bindKeys() {
        panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK), FOCUS_FILTER);
        panel.getActionMap().put(FOCUS_FILTER, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                focusFilter();
            }
        });
        // 목록에 포커스가 있을 때만(FR-LAY-09): Enter = 펼친 항목을 터미널에 입력, Ctrl+C = 경로 복사. 터미널의 Ctrl+C 와 겹치지 않는다
        rows.setFocusable(true);
        rows.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), TYPE_EXPANDED);
        rows.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_C, KeyEvent.CTRL_DOWN_MASK), COPY_EXPANDED);
        rows.getActionMap().put(TYPE_EXPANDED, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                state.expanded().filter(actions::canType).ifPresent(actions::typeIntoTerminal);
            }
        });
        rows.getActionMap().put(COPY_EXPANDED, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (actions != ToolkitActions.NONE) {
                    state.expanded().ifPresent(ToolkitPanel.this::copy);
                }
            }
        });
    }

    private void render() {
        title.setText(screen.target()
                .map(path -> Msg.TOOLKIT_TITLE_PATH.text(folderName(path)))
                .orElseGet(Msg.TOOLKIT_TITLE::text));
        title.setToolTipText(screen.target().map(WorkspacePath::path).orElse(null));
        boolean spinning = screen.progress();
        progress.setVisible(spinning);
        refresh.setToolTipText(
                spinning
                        ? (screen.slow() ? Msg.LOADING_SLOW : Msg.TOOLKIT_LOADING).text()
                        : Msg.TOOLKIT_REFRESH.text());
        if (spinning && !motion.get().instant()) {
            spinner.start();
        } else {
            spinner.stop();
            progress.at(0);
        }
        if (spinning) {
            refreshSpin.start();
        } else if (!screen.loading()) {
            refreshSpin.finish();
        }
        Optional<ToolkitView> view = screen.view();
        boolean empty = view.map(v -> v.items().isEmpty()).orElse(false);
        boolean listing = view.isPresent() && !empty;
        renderChips(listing ? ToolkitRows.chips(view.get()) : List.of());
        filterRow.setVisible(listing);
        List<ToolkitWarning> warnings =
                listing ? ToolkitRows.visible(view.get(), state).warnings() : List.of();
        warning.setVisible(!warnings.isEmpty());
        warning.setText(Msg.TOOLKIT_WARNINGS.text(warnings.size()));
        body.removeAll();
        if (screen.target().isEmpty()) {
            showMessage(Msg.TOOLKIT_NO_TARGET.text(), "", false);
        } else if (view.isEmpty()) {
            // 처음 읽는 중 — 빈 목록처럼 보이지 않게 글자를 둔다(#387). 진행 표시와 같이 150ms 뒤에 보인다(깜빡임 방지)
            JComponent filler = spinning ? new Skeleton() : new JPanel();
            filler.setOpaque(false);
            body.add(filler, BorderLayout.CENTER);
            if (spinning) {
                showMessage((screen.slow() ? Msg.LOADING_SLOW : Msg.LOADING_LIST).text(), "", false);
            }
        } else if (empty) {
            showMessage(
                    Msg.TOOLKIT_EMPTY.text(),
                    Msg.TOOLKIT_EMPTY_WHERE.text(view.get().path().path()),
                    true);
        } else {
            body.add(scroll, BorderLayout.CENTER);
        }
        renderRows();
        panel.revalidate();
        panel.repaint();
    }

    private void showMessage(String text, String detail, boolean withReread) {
        messageText.setText(text);
        messageDetail.setText(detail);
        messageDetail.setVisible(!detail.isEmpty());
        reread.setVisible(withReread);
        body.add(message, BorderLayout.NORTH);
    }

    private void renderChips(List<ToolkitRows.Chip> next) {
        chips.removeAll();
        chips.setVisible(!next.isEmpty());
        for (ToolkitRows.Chip chip : next) {
            JButton button = new JButton(Msg.TOOLKIT_CHIP.text(chip.provider().value(), chip.count()));
            boolean selected = state.provider().equals(Optional.of(chip.provider()));
            button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
            button.setBorder(BorderFactory.createCompoundBorder(
                    Themed.line(1, 1, 1, 1, selected ? ColorToken.ACCENT : ColorToken.BORDER),
                    new EmptyBorder(2, 8, 2, 8)));
            button.setContentAreaFilled(false);
            button.setFocusable(false);
            Themed.foreground(button, selected ? ColorToken.TEXT : ColorToken.MUTED);
            button.setMinimumSize(new Dimension(CHIP_MIN_WIDTH, CHIP_ROW_HEIGHT - 6));
            Dimension preferred = button.getPreferredSize();
            button.setPreferredSize(new Dimension(Math.max(CHIP_MIN_WIDTH, preferred.width), CHIP_ROW_HEIGHT - 6));
            button.setToolTipText(chip.provider().value());
            ProviderId id = chip.provider();
            button.addActionListener(e -> {
                state = state.toggleProvider(id);
                render();
            });
            chips.add(button);
        }
    }

    private void renderRows() {
        rows.removeAll();
        rowComponents.clear();
        openDetail = Optional.empty();
        openClip = Optional.empty();
        copyButton = Optional.empty();
        Optional<ToolkitView> view = screen.view().filter(v -> !v.items().isEmpty());
        if (view.isEmpty()) {
            shown = List.of();
            revealed = Optional.empty();
            return;
        }
        ToolkitView current = view.get();
        boolean stale = screen.progress();
        shown = ToolkitRows.of(current, state, item -> query.winnerOf(current, item));
        for (Row row : shown) {
            JComponent component = switch (row) {
                case Row.Group group -> groupRow(group, stale);
                case Row.Header header -> headerRow(header, stale);
                case Row.Item item -> itemRow(item, stale);
                case Row.NoMatch _ -> noMatchRow();
            };
            rowComponents.add(component);
            rows.add(component);
            if (row instanceof Row.Item item && item.expanded()) {
                rows.add(detail(current, item.item()));
            }
        }
        revealed = state.expanded();
        rows.revalidate();
        rows.repaint();
    }

    private JComponent groupRow(Row.Group group, boolean stale) {
        JLabel name = new JLabel(group.group().label());
        JPanel row =
                foldRow(name, SECTION_INDENT, group.count(), group.collapsed(), stale, ToolkitFold.of(group.group()));
        // 띠 바탕으로 그룹과 섹션 머리를 가른다
        Themed.background(row, ColorToken.HEADER);
        row.setOpaque(true);
        row.setToolTipText(group.group().hint());
        return row;
    }

    private JComponent headerRow(Row.Header header, boolean stale) {
        JLabel name = new JLabel(header.section().label());
        name.setIcon(ToolkitIcon.of(header.section()));
        name.setIconTextGap(6);
        return foldRow(
                name,
                NESTED_SECTION_INDENT,
                header.count(),
                header.collapsed(),
                stale,
                ToolkitFold.of(header.group(), header.section()));
    }

    /** 접고 펴는 머리 줄: 펼침 표시 · 이름 · 항목 수. */
    private JPanel foldRow(JLabel name, int indent, int items, boolean collapsed, boolean stale, ToolkitFold fold) {
        JPanel row = fixed(new JPanel(new BorderLayout(6, 0)), SECTION_HEIGHT);
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(0, indent, 0, SECTION_INDENT + 2));
        Themed.foreground(name, stale ? ColorToken.MUTED : ColorToken.TEXT);
        name.setFont(name.getFont().deriveFont(Font.BOLD));
        JLabel chevron = new JLabel(new ToolkitIcon(
                collapsed ? ToolkitIcon.Shape.CHEVRON_RIGHT : ToolkitIcon.Shape.CHEVRON_DOWN, ColorToken.MUTED, 12));
        JLabel count = new JLabel(Integer.toString(items));
        Themed.foreground(count, ColorToken.MUTED);
        row.add(chevron, BorderLayout.WEST);
        row.add(name, BorderLayout.CENTER);
        row.add(count, BorderLayout.EAST);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                toggleFold(fold);
            }
        });
        return row;
    }

    private JComponent itemRow(Row.Item line, boolean stale) {
        ToolkitItem item = line.item();
        boolean muted = stale || item.shadowed() || !item.origin().available();
        JPanel row = fixed(new JPanel(new BorderLayout(6, 0)), ITEM_HEIGHT);
        Themed.background(row, ColorToken.SELECT);
        row.setOpaque(line.expanded());
        row.setBorder(new EmptyBorder(0, SECTION_INDENT, 0, SECTION_INDENT + 2));
        JLabel chevron = new JLabel(new ToolkitIcon(
                line.expanded() ? ToolkitIcon.Shape.CHEVRON_DOWN : ToolkitIcon.Shape.CHEVRON_RIGHT,
                ColorToken.MUTED,
                12));
        // 펼침 표시가 이름 바로 앞에 온다 — 들여쓰기에서 펼침 표시 12 를 뺀 만큼 민다
        chevron.setBorder(new EmptyBorder(0, ITEM_INDENT - SECTION_INDENT - 12, 0, 0));
        JLabel name = new JLabel(item.name());
        Themed.foreground(name, muted ? ColorToken.MUTED : ColorToken.TEXT);
        JPanel center = new JPanel(new BorderLayout(6, 0));
        center.setOpaque(false);
        center.add(name, BorderLayout.WEST);
        if (ActionLayout.showsDescription(panel.getWidth())
                && item.description().isPresent()) {
            JLabel description = new JLabel(item.description().get());
            Themed.foreground(description, ColorToken.MUTED);
            // 이름은 줄이지 않고 설명부터 말줄임
            center.add(description, BorderLayout.CENTER);
        }
        row.add(chevron, BorderLayout.WEST);
        row.add(center, BorderLayout.CENTER);
        line.badge().label().ifPresent(text -> row.add(new BadgeLabel(text), BorderLayout.EAST));
        row.setToolTipText(tooltip(item));
        row.putClientProperty(MUTED_KEY, muted);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                toggleItem(item);
                // 펼친 뒤 Enter · Ctrl+C 가 이 목록으로 오게
                rows.requestFocusInWindow();
            }
        });
        return row;
    }

    private static String tooltip(ToolkitItem item) {
        // 설명이 길면(스킬 설명은 수백 자) 한 줄 툴팁이 화면 밖까지 늘어난다 — 기준 폭에서 낱말 사이로 줄을 바꾼다(#306)
        return Html.tooltip(item.description().map(d -> item.name() + " — " + d).orElse(item.name()));
    }

    private JComponent noMatchRow() {
        JLabel none = new JLabel(Msg.TOOLKIT_NO_MATCH.text());
        Themed.foreground(none, ColorToken.MUTED);
        none.setBorder(new EmptyBorder(8, ITEM_INDENT, 8, 8));
        return fixed(wrap(none), ITEM_HEIGHT + 16);
    }

    private JComponent detail(ToolkitView view, ToolkitItem item) {
        ToolkitDetail detail = ToolkitDetail.of(
                item, query.winnerOf(view, item), query.modified(view.path(), item.source()), clock.instant(), zone);
        openDetail = Optional.of(detail);
        JPanel inner = new JPanel();
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        Themed.background(inner, ColorToken.SELECT);
        inner.setBorder(BorderFactory.createCompoundBorder(
                Themed.line(0, 2, 0, 0, ColorToken.ACCENT), new EmptyBorder(6, ITEM_INDENT - 2, 8, SECTION_INDENT)));
        JLabel heading = new JLabel(detail.title());
        Themed.foreground(heading, ColorToken.TEXT);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        inner.add(heading);
        detail.description().ifPresent(text -> inner.add(wrapped(text, ColorToken.MUTED)));
        inner.add(field(Msg.TOOLKIT_DETAIL_SCOPE.text(), detail.scope()));
        inner.add(field(Msg.TOOLKIT_DETAIL_SOURCE.text(), detail.source()));
        detail.shadowedBy().ifPresent(text -> inner.add(field(Msg.TOOLKIT_DETAIL_SHADOWED.text(), text)));
        for (ToolkitDetail.Line line : detail.attributes()) {
            inner.add(field(line.key(), line.value()));
        }
        detail.maskedNote().ifPresent(note -> inner.add(wrapped(note, ColorToken.MUTED)));
        detail.modified().ifPresent(text -> inner.add(field(Msg.TOOLKIT_DETAIL_MODIFIED.text(), text)));
        inner.add(Box.createVerticalStrut(6));
        inner.add(actionRow(item, detail));
        for (Component child : inner.getComponents()) {
            ((JComponent) child).setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        DetailClip clip = new DetailClip(inner);
        openClip = Optional.of(clip);
        boolean fresh = !revealed.equals(Optional.of(item));
        if (fresh) {
            clip.reveal(0);
            new Animator(motion, 0, clip::reveal).animateTo(1);
        }
        return clip;
    }

    private JComponent actionRow(ToolkitItem item, ToolkitDetail detail) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        row.setOpaque(false);
        boolean enabled = actions != ToolkitActions.NONE;
        String name = item.name();
        if (detail.typeable()) {
            String label = switch (actionLayout) {
                case COMPACT -> Msg.TOOLKIT_ACTION_TYPE_SHORT.text();
                case ICONS -> Msg.TOOLKIT_ACTION_TYPE.text(name);
                case TEXT -> Msg.TOOLKIT_ACTION_TYPE_LONG.text(name);
            };
            JButton type = new JButton(label);
            type.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
            Themed.foreground(type, ColorToken.ACCENT);
            type.setToolTipText(Msg.TOOLKIT_ACTION_TYPE_LONG.text(name));
            type.setEnabled(actions.canType(item));
            type.addActionListener(e -> actions.typeIntoTerminal(item));
            row.add(type);
        }
        row.add(actionButton(
                Msg.TOOLKIT_ACTION_OPEN, ToolkitIcon.Shape.OPEN_FILE, enabled, () -> actions.openFile(item)));
        JButton copyAction = actionButton(Msg.TOOLKIT_ACTION_COPY, ToolkitIcon.Shape.COPY, enabled, () -> copy(item));
        showCopied(copyAction, copied.equals(Optional.of(item)));
        copyButton = Optional.of(copyAction);
        row.add(copyAction);
        return row;
    }

    // 상태 표시라 애니메이션 설정과 상관없이 바로 바꾼다. 다시 누르면 시간을 새로 잰다 — 지난 타이머는 세대가 달라 아무것도 하지 않는다
    private void copy(ToolkitItem item) {
        actions.copyPath(item);
        copied = Optional.of(item);
        long armed = ++copiedGeneration;
        copyButton.ifPresent(button -> showCopied(button, true));
        delay.after(COPIED_FOR, () -> copiedEnded(armed));
    }

    private void copiedEnded(long armed) {
        if (armed != copiedGeneration) {
            return;
        }
        copied = Optional.empty();
        copyButton.ifPresent(button -> showCopied(button, false));
    }

    private void showCopied(JButton button, boolean on) {
        Msg label = on ? Msg.TOOLKIT_ACTION_COPIED : Msg.TOOLKIT_ACTION_COPY;
        button.setToolTipText(label.text());
        if (actionLayout == ActionLayout.TEXT) {
            button.setText(label.text());
        } else {
            button.setIcon(
                    on
                            ? new ToolkitIcon(ToolkitIcon.Shape.CHECK, ColorToken.OK, 14)
                            : new ToolkitIcon(ToolkitIcon.Shape.COPY, ColorToken.MUTED, 14));
        }
    }

    private static void swingDelay(Duration delay, Runnable task) {
        Timer timer = new Timer((int) Math.max(1, delay.toMillis()), e -> task.run());
        timer.setRepeats(false);
        timer.start();
    }

    private JButton actionButton(Msg label, ToolkitIcon.Shape icon, boolean enabled, Runnable action) {
        JButton button = actionLayout == ActionLayout.TEXT
                ? new JButton(label.text())
                : new JButton(new ToolkitIcon(icon, ColorToken.MUTED, 14));
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_ROUND_RECT);
        button.setToolTipText(label.text());
        button.setEnabled(enabled);
        button.addActionListener(e -> action.run());
        return button;
    }

    private static JComponent field(String key, String value) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        JLabel name = new JLabel(key);
        Themed.foreground(name, ColorToken.MUTED);
        JLabel text = new JLabel(value);
        Themed.foreground(text, ColorToken.TEXT);
        text.setToolTipText(value);
        row.add(name, BorderLayout.WEST);
        row.add(text, BorderLayout.CENTER);
        row.setBorder(new EmptyBorder(2, 0, 0, 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private static JComponent wrapped(String text, ColorToken color) {
        JTextArea area = new JTextArea(text);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setRows(Math.min(3, Math.max(1, text.length() / 30 + 1)));
        area.setFont(UIManager.getFont("Label.font"));
        area.setBorder(new EmptyBorder(2, 0, 2, 0));
        Themed.foreground(area, color);
        return area;
    }

    private static JPanel wrap(JComponent component) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.add(component, BorderLayout.CENTER);
        return wrapper;
    }

    private static <C extends JComponent> C fixed(C component, int height) {
        component.setPreferredSize(new Dimension(component.getPreferredSize().width, height));
        component.setMinimumSize(new Dimension(0, height));
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return component;
    }

    private static void flat(JButton button) {
        button.setFocusable(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
    }

    private static String folderName(WorkspacePath path) {
        List<String> segments = path.segments();
        return segments.isEmpty() ? path.path() : segments.getLast();
    }

    // ---- 사용자 조작 ----

    private void filterChanged() {
        state = state.withFilter(filter.getText());
        renderRows();
    }

    private void toggleFold(ToolkitFold fold) {
        state = state.toggleCollapsed(fold);
        renderRows();
        onCollapsedChanged.run();
    }

    private void toggleItem(ToolkitItem item) {
        state = state.toggleExpanded(item);
        renderRows();
    }

    private void showWarnings() {
        JPopupMenu menu = new JPopupMenu();
        for (ToolkitWarning each :
                screen.view().map(v -> ToolkitRows.visible(v, state).warnings()).orElse(List.of())) {
            JMenuItem line = new JMenuItem(ToolkitWarnings.text(each));
            line.setEnabled(false);
            menu.add(line);
        }
        menu.show(warning, 0, warning.getHeight());
    }

    private void spin() {
        spin = (spin + SPIN_MILLIS / 1000.0) % 1.0;
        progress.at(spin);
        progress.repaint();
    }

    // 새로고침 · 다시 읽기: 누르면 ↻ 가 바로 돈다. 도는 중에 또 누르면 다시 읽지 않는다. 대상이 없거나 조회가 바로 끝나 읽는 중이 아니면 이
    // 바퀴만 돌고 멈춘다
    private void refreshClicked() {
        if (!refreshSpin.start()) {
            return;
        }
        onRefresh.run();
        if (!screen.loading()) {
            refreshSpin.finish();
        }
    }

    // ---- 테스트용 ----

    List<Row> rows() {
        return shown;
    }

    String title() {
        return title.getText();
    }

    boolean chipsVisible() {
        return chips.isVisible();
    }

    int chipCount() {
        return chips.getComponentCount();
    }

    void clickChip(int index) {
        ((JButton) chips.getComponent(index)).doClick();
    }

    boolean outdatedVisible() {
        return outdated.visible();
    }

    boolean warningVisible() {
        return warning.isVisible();
    }

    String warningText() {
        return warning.getText();
    }

    boolean emptyVisible() {
        return message.getParent() == body && reread.isVisible();
    }

    boolean filterVisible() {
        return filterRow.isVisible();
    }

    void clickReread() {
        reread.doClick();
    }

    void clickHeader(ToolkitFold fold) {
        toggleFold(fold);
    }

    /** {@link #rows()} 의 {@code index} 번째 줄의 툴팁. */
    String rowTooltip(int index) {
        return rowComponents.get(index).getToolTipText();
    }

    void clickItem(ToolkitItem item) {
        toggleItem(item);
    }

    /** 펼친 상세의 동작 버튼 중 툴팁이 {@code tooltip} 인 것을 누른다. */
    void clickAction(String tooltip) {
        shownAction(tooltip).doClick();
    }

    /** 툴팁이 {@code tooltip} 인 동작 버튼의 아이콘. 그런 버튼이 없거나 글자 버튼이면 empty. */
    Optional<ToolkitIcon> actionIcon(String tooltip) {
        List<JButton> found = new ArrayList<>();
        openClip.ifPresent(clip -> collectButtons(clip, tooltip, found));
        return found.stream()
                .findFirst()
                .map(JButton::getIcon)
                .filter(ToolkitIcon.class::isInstance)
                .map(ToolkitIcon.class::cast);
    }

    boolean actionEnabled(String tooltip) {
        return shownAction(tooltip).isEnabled();
    }

    private JButton shownAction(String tooltip) {
        List<JButton> found = new ArrayList<>();
        openClip.ifPresent(clip -> collectButtons(clip, tooltip, found));
        return found.stream().findFirst().orElseThrow(() -> new IllegalStateException("동작 버튼 없음: " + tooltip));
    }

    private static void collectButtons(Component component, String tooltip, List<JButton> out) {
        if (component instanceof JButton button && tooltip.equals(button.getToolTipText())) {
            out.add(button);
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                collectButtons(child, tooltip, out);
            }
        }
    }

    /** 목록에 포커스가 있을 때의 키 {@code key}(예 {@code "ENTER"}). */
    void pressInList(String key) {
        Object name =
                rows.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(KeyStroke.getKeyStroke(key));
        rows.getActionMap().get(name).actionPerformed(null);
    }

    void typeFilter(String text) {
        filter.setText(text);
    }

    Optional<ToolkitDetail> openDetail() {
        return openDetail;
    }

    /** 펼친 상세에 보이는 글자 전부. */
    String detailText() {
        StringBuilder text = new StringBuilder();
        openClip.ifPresent(clip -> collectText(clip, text));
        return text.toString();
    }

    private static void collectText(Component component, StringBuilder out) {
        if (component instanceof JLabel label && label.getText() != null) {
            out.append(label.getText()).append('\n');
        }
        if (component instanceof JTextArea area) {
            out.append(area.getText()).append('\n');
        }
        if (component instanceof JButton button && button.getText() != null) {
            out.append(button.getText()).append('\n');
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                collectText(child, out);
            }
        }
    }

    /** {@link #rows()} 의 {@code index} 번째 줄을 흐리게(muted) 그리는가. */
    boolean mutedRow(int index) {
        return Boolean.TRUE.equals(rowComponents.get(index).getClientProperty(MUTED_KEY));
    }

    boolean skeletonVisible() {
        for (Component part : body.getComponents()) {
            if (part instanceof Skeleton) {
                return true;
            }
        }
        return false;
    }

    /** 처음 읽는 중에 목록 자리에 보이는 글자. 없으면 빈 글자(#387). */
    String loadingText() {
        boolean shown =
                message.getParent() == body && screen.loading() && screen.view().isEmpty();
        return shown ? messageText.getText() : "";
    }

    boolean progressVisible() {
        return progress.isVisible();
    }

    /** 진행 표시가 도는 중인가(스피너 타이머). */
    boolean spinning() {
        return spinner.isRunning();
    }

    /** 머리줄 ↻ (테스트용). */
    JButton refreshButton() {
        return refresh;
    }

    /** ↻ 가 도는(애니메이션을 껐으면 강조한) 중인가. */
    boolean refreshTurning() {
        return refreshSpin.active();
    }

    /** ↻ 의 지금 각도(0..1 바퀴). */
    double refreshAngle() {
        return refreshIcon.turn();
    }

    /** ↻ 를 강조색으로 그리는가. */
    boolean refreshHighlighted() {
        return refreshIcon.color() == ColorToken.ACCENT;
    }

    // ---- 부품 ----

    /** 줄들을 위에서부터 쌓는다. 폭은 보이는 칸에 맞춘다(가로 스크롤 없음). */
    private static final class RowsPanel extends JPanel implements Scrollable {
        RowsPanel() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
        }

        @Override
        public Component add(Component component) {
            ((JComponent) component).setAlignmentX(Component.LEFT_ALIGNMENT);
            return super.add(component);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return ITEM_HEIGHT;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(ITEM_HEIGHT, visible.height - ITEM_HEIGHT);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** 상세를 펼치는 자리 — 안쪽은 늘 다 놓고 보이는 높이만 비율로 바꾼다(글자가 눌려 겹치지 않게). */
    private static final class DetailClip extends JComponent {
        private final JComponent inner;
        private double fraction = 1;

        DetailClip(JComponent inner) {
            this.inner = inner;
            add(inner);
        }

        void reveal(double next) {
            fraction = next;
            revalidate();
            repaint();
        }

        private int fullHeight() {
            int width = Math.max(1, getWidth());
            inner.setSize(width, Short.MAX_VALUE);
            return inner.getPreferredSize().height;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(inner.getPreferredSize().width, (int) Math.round(fullHeight() * fraction));
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        public void doLayout() {
            inner.setBounds(0, 0, getWidth(), fullHeight());
        }
    }

    /** 2글자 범위 배지(12px, header 바탕, 둥근 모서리). */
    private static final class BadgeLabel extends JLabel {
        BadgeLabel(String text) {
            super(text);
            setFont(getFont().deriveFont(SMALL_FONT));
            Themed.foreground(this, ColorToken.MUTED);
            Themed.background(this, ColorToken.HEADER);
            setBorder(new EmptyBorder(0, 6, 0, 6));
            setHorizontalAlignment(SwingConstants.CENTER);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                int height = Math.min(getHeight(), getFontMetrics(getFont()).getHeight() + 2);
                int arc = UIManager.getInt("Tanager.pane.arc");
                g2.fillRoundRect(0, (getHeight() - height) / 2, getWidth(), height, arc, arc);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    /** 머리줄 아래 2px 진행 막대. 움직이면 강조색 조각이 지나간다. */
    private static final class ProgressLine extends JComponent {
        private double at;

        ProgressLine() {
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(0, PROGRESS_HEIGHT));
            setMinimumSize(new Dimension(0, PROGRESS_HEIGHT));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, PROGRESS_HEIGHT));
            setVisible(false);
        }

        void at(double fraction) {
            at = fraction;
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(ThemeColors.get(ColorToken.BORDER));
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(ThemeColors.get(ColorToken.ACCENT));
            int segment = Math.max(24, getWidth() / 3);
            int x = (int) Math.round((getWidth() + segment) * at) - segment;
            g.fillRect(x, 0, segment, getHeight());
        }
    }

    /** 캐시 없이 처음 읽는 동안의 뼈대 줄. */
    private static final class Skeleton extends JComponent {
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ThemeColors.get(ColorToken.SELECT));
                int arc = UIManager.getInt("Tanager.pane.arc");
                for (int i = 0; i < SKELETON_ROWS; i++) {
                    int indent = i % 3 == 0 ? SECTION_INDENT : ITEM_INDENT;
                    int width = Math.max(40, (getWidth() - indent - SECTION_INDENT) * (i % 3 == 0 ? 50 : 75) / 100);
                    int y = SECTION_INDENT + i * ITEM_HEIGHT + 7;
                    g2.fillRoundRect(indent, y, width, ITEM_HEIGHT - 14, arc, arc);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
