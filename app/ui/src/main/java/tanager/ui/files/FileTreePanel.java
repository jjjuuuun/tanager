package tanager.ui.files;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.ToolTipManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeExpansionListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeCellRenderer;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import tanager.ui.chrome.ChromeButton;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Motion;
import tanager.ui.motion.Spin;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;
import tanager.ui.toolkit.ToolkitIcon;

/**
 * 사이드바의 파일 화면(산출물 · Claude 데이터, #330): 머리(제목 · ↻ · «) / 트리 / 아래 상태 한 줄. 줄마다 경로 · 크기 · 시각만 보이고 내용은 보이지 않는다.
 * 두 번 누르기 · Enter = 열기, 우클릭 = (바뀐 내용 보기 · #374) 열기 · 경로 복사. 다시 읽는 동안 펼침 · 선택을 지킨다. 아직 줄이 없는데 읽는
 * 중이면 그 글자를 아래 한 줄 대신 목록 자리에 둔다 — 빈 목록처럼 보이지 않게(#387). EDT 에서만 만진다.
 */
public final class FileTreePanel {
    private static final int HEADER_HEIGHT = 32;
    private static final int ROW_HEIGHT = 24;
    private static final int PAD = 10;
    private static final int MIN_ROW_WIDTH = 80;

    /** 줄에서 하는 일. */
    public interface Actions {
        /** 파일 · 폴더를 연다. */
        void open(FileNode.Target target);

        /** 그 환경의 경로를 클립보드에 넣는다. */
        void copy(FileNode.Target target);

        /** 바뀐 내용을 보인다(#374). {@link FileNode.Target#change()} 가 있는 줄에서만 부른다. */
        void compare(FileNode.Target target);
    }

    private final JPanel panel = new JPanel(new BorderLayout());
    private final JLabel title = new JLabel();
    private final ToolkitIcon refreshIcon = new ToolkitIcon(ToolkitIcon.Shape.REFRESH, ColorToken.MUTED, 14);
    private final JButton refresh = new JButton(refreshIcon);
    private final ChromeButton collapse =
            new ChromeButton(ChromeIcon.Shape.COLLAPSE_LEFT, 16, new Dimension(24, 24), ChromeButton.Mark.NONE);
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode("");
    private final DefaultTreeModel model = new DefaultTreeModel(root);
    private final JTree tree = new JTree(model) {
        @Override
        public String getToolTipText(MouseEvent event) {
            TreePath path = getPathForLocation(event.getX(), event.getY());
            return nodeOf(path)
                    .map(FileNode::tooltip)
                    .filter(tip -> !tip.isEmpty())
                    .map(FileTreePanel::plainTooltip)
                    .orElse(null);
        }
    };
    private final JLabel status = new JLabel();
    // 처음 읽는 동안 목록 자리의 글자(#387)
    private final JLabel placeholder = new JLabel();
    private final Spin spin;
    private final Actions actions;
    private final Set<List<String>> collapsed = new HashSet<>();
    private final Set<List<String>> expanded = new HashSet<>();
    private final boolean openGroups;
    private boolean restoring;
    private List<FileNode> shown = List.of();
    private int laidOutWidth;
    private Runnable onRefresh = () -> {};
    private Runnable onCollapse = () -> {};

    /** @param openGroups 맨 위 묶음을 처음에 펼쳐 보이는가 */
    public FileTreePanel(String titleText, boolean openGroups, Supplier<Motion> motion, Actions actions) {
        this.actions = Objects.requireNonNull(actions, "actions");
        this.openGroups = openGroups;
        this.spin = new Spin(motion, new Spin.Face() {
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
        title.setText(titleText);
        panel.add(header(), BorderLayout.NORTH);
        setUpTree();
        JScrollPane scroll = new JScrollPane(
                tree, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        Themed.background(scroll.getViewport(), ColorToken.SIDEBAR);
        placeholder.setBorder(new EmptyBorder(8, PAD, 8, PAD));
        Themed.foreground(placeholder, ColorToken.MUTED);
        placeholder.setVisible(false);
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.add(placeholder, BorderLayout.NORTH);
        body.add(scroll, BorderLayout.CENTER);
        panel.add(body, BorderLayout.CENTER);
        status.setBorder(new EmptyBorder(6, PAD, 6, PAD));
        Themed.foreground(status, ColorToken.MUTED);
        panel.add(status, BorderLayout.SOUTH);
        panel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                // 트리는 줄 크기를 기억한다 — 사이드바 폭을 바꾸면 새 폭으로 다시 놓는다
                if (panel.getWidth() != laidOutWidth) {
                    laidOutWidth = panel.getWidth();
                    rebuild();
                }
            }
        });
    }

    private JComponent header() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(0, PAD, 0, 4));
        header.setPreferredSize(new Dimension(0, HEADER_HEIGHT));
        Themed.foreground(title, ColorToken.TEXT);
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        refresh.setFocusable(false);
        refresh.setContentAreaFilled(false);
        refresh.setBorderPainted(false);
        refresh.setToolTipText(Msg.TOOLKIT_REFRESH.text());
        refresh.addActionListener(e -> onRefresh.run());
        collapse.setToolTipText(Msg.PANEL_COLLAPSE.text());
        collapse.addActionListener(e -> onCollapse.run());
        JPanel buttons = new JPanel(new GridBagLayout());
        buttons.setOpaque(false);
        buttons.add(refresh);
        buttons.add(collapse);
        header.add(title, BorderLayout.CENTER);
        header.add(buttons, BorderLayout.EAST);
        return header;
    }

    private void setUpTree() {
        Themed.background(tree, ColorToken.SIDEBAR);
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setRowHeight(ROW_HEIGHT);
        tree.setCellRenderer(new Row());
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        ToolTipManager.sharedInstance().registerComponent(tree);
        tree.addTreeExpansionListener(new TreeExpansionListener() {
            @Override
            public void treeExpanded(TreeExpansionEvent event) {
                remember(event.getPath(), true);
            }

            @Override
            public void treeCollapsed(TreeExpansionEvent event) {
                remember(event.getPath(), false);
            }
        });
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && e.getButton() == MouseEvent.BUTTON1) {
                    nodeOf(tree.getPathForLocation(e.getX(), e.getY())).ifPresent(FileTreePanel.this::open);
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }
        });
        tree.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
        tree.getActionMap().put("open", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                nodeOf(tree.getSelectionPath()).ifPresent(FileTreePanel.this::open);
            }
        });
    }

    /** 사이드바에 놓을 컴포넌트. */
    public JComponent component() {
        return panel;
    }

    /** ↻ 를 눌렀을 때. */
    public void onRefresh(Runnable action) {
        this.onRefresh = Objects.requireNonNull(action, "action");
    }

    /** 머리의 « 를 눌렀을 때. */
    public void onCollapse(Runnable action) {
        this.onCollapse = Objects.requireNonNull(action, "action");
    }

    /** 제목을 바꾼다(고른 폴더 · 대화 이름). */
    public void title(String text, String tooltip) {
        title.setText(text);
        title.setToolTipText(tooltip.isEmpty() ? null : plainTooltip(tooltip));
    }

    // 툴팁은 대화 이름(사용자가 쓴 글, #408) · 파일 이름으로 시작한다 — 한 줄이어도 escape 한 <html> 로 감싸 태그로 읽히지 않게 한다
    private static String plainTooltip(String text) {
        return Html.tooltip(List.of(text));
    }

    /**
     * 줄을 바꾼다. 펼침 · 선택은 id 로 잇는다.
     *
     * @param statusText 아래 한 줄
     * @param reading 아직 읽는 중인가 — ↻ 가 돈다
     */
    public void show(List<FileNode> nodes, String statusText, boolean reading) {
        shown = List.copyOf(nodes);
        rebuild();
        boolean waiting = reading && shown.isEmpty();
        placeholder.setText(waiting ? statusText : "");
        placeholder.setVisible(waiting && !statusText.isEmpty());
        status.setText(waiting ? "" : statusText);
        if (reading) {
            spin.start();
        } else {
            spin.finish();
        }
    }

    private void rebuild() {
        Optional<List<String>> selected =
                Optional.ofNullable(tree.getSelectionPath()).map(FileTreePanel::ids);
        restoring = true;
        try {
            root.removeAllChildren();
            for (FileNode node : shown) {
                root.add(tree(node));
            }
            model.reload();
            restore(new TreePath(root), List.of(), selected);
        } finally {
            restoring = false;
        }
    }

    private static DefaultMutableTreeNode tree(FileNode node) {
        DefaultMutableTreeNode built = new DefaultMutableTreeNode(node);
        for (FileNode child : node.children()) {
            built.add(tree(child));
        }
        return built;
    }

    private void restore(TreePath parent, List<String> parentIds, Optional<List<String>> selected) {
        DefaultMutableTreeNode at = (DefaultMutableTreeNode) parent.getLastPathComponent();
        for (int i = 0; i < at.getChildCount(); i++) {
            TreePath path = parent.pathByAddingChild(at.getChildAt(i));
            List<String> ids = new ArrayList<>(parentIds);
            FileNode node = nodeOf(path).orElseThrow();
            ids.add(node.id());
            boolean openFirst = (openGroups && ids.size() == 1) || node.look() == FileNode.Look.OPEN;
            boolean open = expanded.contains(ids) || (openFirst && !collapsed.contains(ids));
            if (open) {
                tree.expandPath(path);
            }
            if (selected.equals(Optional.of(ids))) {
                tree.setSelectionPath(path);
            }
            restore(path, ids, selected);
            if (!open && !node.children().isEmpty()) {
                // 자식을 펼치면 접어 둔 부모까지 열린다 — 자식의 상태는 남기고 다시 접는다(#360)
                tree.collapsePath(path);
            }
        }
    }

    private void remember(TreePath path, boolean open) {
        if (restoring) {
            return;
        }
        List<String> ids = ids(path);
        if (open) {
            expanded.add(ids);
            collapsed.remove(ids);
        } else {
            expanded.remove(ids);
            collapsed.add(ids);
        }
    }

    private static List<String> ids(TreePath path) {
        List<String> ids = new ArrayList<>();
        for (Object part : path.getPath()) {
            if (((DefaultMutableTreeNode) part).getUserObject() instanceof FileNode node) {
                ids.add(node.id());
            }
        }
        return ids;
    }

    private static Optional<FileNode> nodeOf(TreePath path) {
        return Optional.ofNullable(path)
                .map(p -> ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject())
                .filter(FileNode.class::isInstance)
                .map(FileNode.class::cast);
    }

    private void open(FileNode node) {
        node.target().filter(FileNode.Target::exists).ifPresent(actions::open);
    }

    private void popup(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        TreePath path = tree.getPathForLocation(e.getX(), e.getY());
        Optional<FileNode.Target> target = nodeOf(path).flatMap(FileNode::target);
        if (target.isEmpty()) {
            return;
        }
        tree.setSelectionPath(path);
        menu(target.get()).show(tree, e.getX(), e.getY());
    }

    JPopupMenu menu(FileNode.Target target) {
        JPopupMenu menu = new JPopupMenu();
        if (target.change().isPresent()) {
            JMenuItem compare = new JMenuItem(Msg.ARTIFACTS_VIEW_CHANGES.text());
            compare.addActionListener(e -> actions.compare(target));
            menu.add(compare);
        }
        JMenuItem open = new JMenuItem(
                (target.opens() == FileNode.Opens.FILE ? Msg.TOOLKIT_ACTION_OPEN : Msg.FILES_OPEN_FOLDER).text());
        open.setEnabled(target.exists());
        open.addActionListener(e -> actions.open(target));
        JMenuItem copy = new JMenuItem(Msg.MENU_COPY_PATH.text());
        copy.addActionListener(e -> actions.copy(target));
        menu.add(open);
        menu.add(copy);
        return menu;
    }

    /** 줄: 왼쪽 이름(넘치면 …) · 오른쪽 흐린 크기 · 시각. */
    private final class Row extends JPanel implements TreeCellRenderer {
        private final JLabel name = new JLabel();
        private final JLabel detail = new JLabel();

        Row() {
            super(new BorderLayout(8, 0));
            setOpaque(false);
            // 대화 제목 · 파일 이름은 남이 쓴 글이다 — <html> 로 시작해도 글자 그대로
            name.putClientProperty("html.disable", Boolean.TRUE);
            add(name, BorderLayout.CENTER);
            add(detail, BorderLayout.EAST);
        }

        @Override
        public Component getTreeCellRendererComponent(
                JTree owner, Object value, boolean selected, boolean open, boolean leaf, int row, boolean focused) {
            Optional<FileNode> node = Optional.ofNullable(((DefaultMutableTreeNode) value).getUserObject())
                    .filter(FileNode.class::isInstance)
                    .map(FileNode.class::cast);
            name.setText(node.map(FileNode::label).orElse(""));
            detail.setText(node.map(FileNode::detail).orElse(""));
            Themed.foreground(name, node.map(FileNode::dim).orElse(false) ? ColorToken.MUTED : ColorToken.TEXT);
            Themed.foreground(detail, ColorToken.MUTED);
            boolean strong = node.map(FileNode::look)
                    .filter(look -> look == FileNode.Look.STRONG)
                    .isPresent();
            name.setFont(detail.getFont().deriveFont(strong ? Font.BOLD : Font.PLAIN));
            // 보이는 폭에 맞춘다 — 긴 이름은 … 로 줄고 크기 · 시각은 늘 보인다
            int depth = ((DefaultMutableTreeNode) value).getLevel();
            int left = INDENT * depth;
            int width = Math.max(MIN_ROW_WIDTH, owner.getVisibleRect().width - left - PAD);
            setPreferredSize(new Dimension(width, ROW_HEIGHT));
            return this;
        }
    }

    // 화살표와 들여쓰기 한 단
    private static final int INDENT = 20;

    // ---- 테스트 ----

    List<String> visibleRows() {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < tree.getRowCount(); i++) {
            rows.add(nodeOf(tree.getPathForRow(i)).map(FileNode::label).orElse(""));
        }
        return rows;
    }

    JTree tree() {
        return tree;
    }

    String titleText() {
        return title.getText();
    }

    String titleTooltip() {
        return title.getToolTipText();
    }

    String statusText() {
        return status.getText();
    }

    /** 목록 자리의 글자. 보이지 않으면 빈 글자. */
    String placeholderText() {
        return placeholder.isVisible() ? placeholder.getText() : "";
    }

    boolean reading() {
        return spin.active();
    }

    JButton refreshButton() {
        return refresh;
    }
}
