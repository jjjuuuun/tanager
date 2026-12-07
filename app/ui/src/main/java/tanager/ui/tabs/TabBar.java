package tanager.ui.tabs;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import javax.swing.UIManager;
import javax.swing.border.AbstractBorder;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.TabId;
import tanager.domain.workspace.TabName;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Animator;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;

/**
 * 터미널 영역 위 탭 줄(#181 · #273, FR-LAY-07 · 09 · 12, ADR-0006 개정 시안 A · 창 구성 A). 상태를 갖지 않고 {@link #show} 로 받은 탭을 그린다 — 바꾸는 일은
 * {@link Actions} 로 넘기고 결과는 다음 {@link #show} 로 돌아온다. EDT 에서만 만진다.
 *
 * <ul>
 *   <li>클릭 = 고르기, 가운데 클릭 · × = 닫기, 더블클릭 = 제자리 이름 칸(Enter 확정 · Esc 취소 · 비우면 자동 이름), + = 새 탭.
 *   <li>{@value TabStrip#ARROW}px ‹ › · 휠 = 탭 하나씩 스크롤(넘칠 때만). 활성 탭은 늘 보이게 스크롤한다.
 *   <li>{@value #DRAG_THRESHOLD}px 넘게 끌면 순서 바꾸기 — 탭 사이 막대가 끼울 자리이고, 놓을 때 한 번 옮긴다. Esc 는 {@link #cancelDrag}.
 *   <li>창 머리줄을 끌어 오면({@link #hoverPane}) 대상 탭이나 새 탭이 생길 자리를 강조하고, 놓으면({@link #dropPane}) 그 탭으로 · + 부터
 *       막대 오른쪽 끝까지면 새 탭으로 옮긴다(#332). 탭과 탭 사이는 받지 않는다.
 *   <li>+ 는 기본 셸로 새 탭, ▾ 는 셸 목록({@link Actions#chooseShell})이다.
 * </ul>
 */
public final class TabBar {
    /** 탭 줄 높이(터미널 영역 위, #273). */
    public static final int HEIGHT = 34;
    /** 순서 바꾸기가 시작되는 끌기 거리. */
    static final int DRAG_THRESHOLD = 4;

    // 탭 면은 30 — 줄 아래 면에 붙는다(ADR-0006 개정 창 구성 A "탭 줄")
    private static final int TAB_TOP = 4;
    private static final int TAB_HEIGHT = HEIGHT - TAB_TOP;
    private static final int BUTTON_HEIGHT = 28;
    private static final int BUTTON_TOP = TAB_TOP + (TAB_HEIGHT - BUTTON_HEIGHT) / 2;
    private static final int EDITOR_HEIGHT = 24;
    private static final int ACCENT_INSET = 4;
    private static final int ACCENT_LINE = 2;
    private static final int INSERT_BAR = 2;
    private static final int CLOSE_ICON = 12;
    private static final float TARGET_STROKE = 1.5f;
    private static final float DRAGGED_ALPHA = 0.45f;
    // 기다림 점(#375): 탭 왼쪽 여백(TabStrip.PAD_LEFT) 안, 글자 앞
    private static final int AWAITING_DOT = 6;
    private static final int AWAITING_INSET = 3;
    private static final String ACTIVE_FACE = "Tanager.tab.active";
    private static final String HOVER_FACE = "Tanager.tab.hover";
    private static final String ROW_FACE = "Tanager.tabRow.background";

    /** 탭 막대가 부르는 조작. 모두 EDT 에서 불린다. */
    public interface Actions {
        /** 탭을 골랐다. */
        void select(TabId tab);

        /** 탭을 닫는다(가운데 클릭 · ×). 마지막 탭의 확인은 받는 쪽 몫이다. */
        void close(TabId tab);

        /** 이름을 바꾼다. 비면 자동 이름으로 돌아간다. */
        void rename(TabId tab, Optional<String> name);

        /** 탭을 {@code toIndex}(0 부터) 자리로 옮긴다. */
        void move(TabId tab, int toIndex);

        /** + 를 눌렀다. */
        void create();

        /** 창 머리줄을 탭 위에 놓았다. */
        void movePane(PaneId pane, TabId tab);

        /** 창 머리줄을 + 나 그 오른쪽 여백에 놓았다. */
        void movePaneToNewTab(PaneId pane);

        /** 이름 칸을 닫았다(확정 · 취소) — 키보드 포커스를 터미널로 돌려줄 때다. */
        void editingEnded();

        /** ▾ 를 눌렀다 — {@code invoker} 아래에 셸 목록을 연다(#273). */
        void chooseShell(JComponent invoker);
    }

    /** 탭 하나. */
    public record Entry(TabId id, TabTitle title) {
        public Entry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(title, "title");
        }
    }

    /** 누른 탭. {@code onClose} 면 × 를 눌렀다. */
    private record Press(int index, int x, boolean onClose) {}

    /** 이름 칸을 띄운 탭과 처음 글자. */
    private record Editing(TabId tab, String original, JTextField field) {}

    private final Actions actions;
    private final Strip strip = new Strip();
    private final JButton left = button("‹", Msg.TAB_SCROLL_LEFT);
    private final JButton right = button("›", Msg.TAB_SCROLL_RIGHT);
    private final JButton plus = button("+", Msg.TAB_NEW);
    private final JButton shells = shellsButton(Msg.TAB_SHELLS);
    private final Animator scroll;
    private List<Entry> tabs = List.of();
    private int active;
    private int offset;
    private Optional<Integer> hover = Optional.empty();
    private boolean hoverClose;
    private Optional<Press> press = Optional.empty();
    private boolean dragging;
    private Optional<Integer> insert = Optional.empty();
    private Optional<Integer> paneTarget = Optional.empty();
    private Optional<Editing> editing = Optional.empty();
    private Set<TabId> awaiting = Set.of();

    /** @param motion 스크롤 전환(FR-UI-04). 전환을 시작할 때마다 읽는다 */
    public TabBar(Actions actions, Supplier<Motion> motion) {
        this.actions = Objects.requireNonNull(actions, "actions");
        this.scroll = new Animator(Objects.requireNonNull(motion, "motion"), 0, value -> {
            offset = (int) Math.round(value);
            strip.revalidate();
            strip.repaint();
        });
        // 탭 줄 바탕(새 별칭, #273)은 Strip.getBackground 가 그릴 때마다 읽는다
        strip.setOpaque(true);
        strip.setLayout(null);
        strip.setFont(UIManager.getFont("Label.font"));
        strip.add(left);
        strip.add(right);
        strip.add(plus);
        strip.add(shells);
        left.addActionListener(e -> scrollBy(-1));
        right.addActionListener(e -> scrollBy(1));
        plus.addActionListener(e -> actions.create());
        shells.addActionListener(e -> actions.chooseShell(shells));
        MouseAdapter mouse = new Mouse();
        strip.addMouseListener(mouse);
        strip.addMouseMotionListener(mouse);
        strip.addMouseWheelListener(mouse);
        ToolTipManager.sharedInstance().registerComponent(strip);
    }

    /** 제목 표시줄에 놓을 컴포넌트. */
    public JComponent component() {
        return strip;
    }

    /**
     * 탭들을 그린다. {@code active} 가 바뀌었거나 탭이 바뀌면 활성 탭이 보이게 스크롤한다. 이름 칸을 띄운 탭이 사라졌으면 칸을 닫는다(바꾸지 않음).
     */
    public void show(List<Entry> next, int nextActive) {
        Objects.requireNonNull(next, "next");
        boolean changed = !next.equals(tabs) || nextActive != active;
        tabs = List.copyOf(next);
        active = nextActive;
        if (editing.isPresent() && indexOf(editing.get().tab()).isEmpty()) {
            cancelEditing();
        }
        press = press.filter(p -> p.index() < tabs.size());
        if (press.isEmpty()) {
            dragging = false;
            insert = Optional.empty();
        }
        hover = hover.filter(i -> i < tabs.size());
        paneTarget = paneTarget.filter(i -> i <= tabs.size());
        strip.revalidate();
        if (changed && strip.getWidth() > 0) {
            scroll.animateTo(row().reveal(active, offset));
        }
        strip.repaint();
    }

    /** Claude Code 가 입력을 기다리는 창이 든 탭들(#375) — 글자 앞에 경고색 점을 찍는다. */
    public void awaiting(Set<TabId> tabs) {
        Set<TabId> next = Set.copyOf(tabs);
        if (!next.equals(awaiting)) {
            awaiting = next;
            strip.repaint();
        }
    }

    /** {@code index} 번째 탭의 기다림 점 가운데(막대 좌표, 테스트용). */
    Point awaitingDot(int index) {
        TabStrip.Row row = row();
        int x = row.viewportX() + row.slots().get(index).x() - offset;
        return new Point(x + AWAITING_INSET + AWAITING_DOT / 2, TAB_TOP + TAB_HEIGHT / 2);
    }

    /** 순서 바꾸기를 취소한다(Esc). 누르거나 끄는 중이었으면 true — 그때만 Esc 를 가로챈다. */
    public boolean cancelDrag() {
        if (press.isEmpty()) {
            return false;
        }
        resetPress();
        strip.repaint();
        return true;
    }

    /**
     * 창 머리줄을 화면 좌표 {@code screen} 위로 끄는 중(FR-LAY-12). 다른 탭 · + 와 그 오른쪽 여백(▾ 포함) 위면 강조하고 true. 창이 든 탭 {@code
     * from} 위 · 탭 사이 · 막대 밖이면 false.
     *
     * @param newTab 새 탭으로 옮길 수 있는지 — 탭의 유일한 창이면 옮겨도 달라지는 게 없어 + 와 여백이 받지 않는다
     */
    public boolean hoverPane(Point screen, TabId from, boolean newTab) {
        Optional<Integer> next = paneTargetAt(screen, from, newTab);
        if (!next.equals(paneTarget)) {
            paneTarget = next;
            strip.repaint();
        }
        return next.isPresent();
    }

    /** {@code pane} 을 {@code screen} 에 놓았다. {@link #hoverPane} 이 받는 자리면 그 탭으로 · 새 탭으로 옮기고 true. */
    public boolean dropPane(PaneId pane, Point screen, TabId from, boolean newTab) {
        Objects.requireNonNull(pane, "pane");
        Optional<Integer> target = paneTargetAt(screen, from, newTab);
        endPaneHover();
        if (target.isEmpty()) {
            return false;
        }
        int index = target.get();
        if (index == tabs.size()) {
            actions.movePaneToNewTab(pane);
        } else {
            actions.movePane(pane, tabs.get(index).id());
        }
        return true;
    }

    /** 창 머리줄 끌기가 끝났다 — 강조를 지운다. */
    public void endPaneHover() {
        if (paneTarget.isPresent()) {
            paneTarget = Optional.empty();
            strip.repaint();
        }
    }

    /** 지금 폭의 배치(테스트 · 그리기). */
    TabStrip.Row row() {
        return TabStrip.layout(labels(), strip.getWidth(), this::textWidth);
    }

    private List<TabStrip.Label> labels() {
        List<TabStrip.Label> labels = new ArrayList<>();
        for (Entry entry : tabs) {
            labels.add(TabStrip.Label.of(entry.title()));
        }
        return labels;
    }

    /** 스크롤 위치(내용 좌표). */
    int offset() {
        return offset;
    }

    /** 순서 바꾸기 중 끼울 자리. */
    Optional<Integer> insertMarker() {
        return dragging ? insert : Optional.empty();
    }

    /** 창 머리줄을 끌어 온 대상(탭 번호, 탭 수 = 새 탭). */
    Optional<Integer> paneTarget() {
        return paneTarget;
    }

    /** 끌어 온 창을 놓으면 새 탭이 생길 자리(막대 좌표): + 자리에서 최소 탭 폭, 막대가 모자라면 끝까지. */
    Optional<Rectangle> newTabMarker() {
        if (!paneTarget.equals(Optional.of(tabs.size()))) {
            return Optional.empty();
        }
        int x = row().plusX();
        return Optional.of(new Rectangle(x, TAB_TOP, Math.min(TabStrip.MIN_WIDTH, strip.getWidth() - x), TAB_HEIGHT));
    }

    /** 떠 있는 이름 칸. */
    Optional<JTextField> editor() {
        return editing.map(Editing::field);
    }

    JButton plusButton() {
        return plus;
    }

    /** ▾ (테스트용). */
    JButton shellsButton() {
        return shells;
    }

    JButton leftArrow() {
        return left;
    }

    JButton rightArrow() {
        return right;
    }

    private int textWidth(String text, boolean strong) {
        return strip.getFontMetrics(font(strong)).stringWidth(text);
    }

    private Font font(boolean strong) {
        Font base = strip.getFont();
        return strong ? base.deriveFont(Font.BOLD) : base;
    }

    private Optional<Integer> indexOf(TabId id) {
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).id().equals(id)) {
                return Optional.of(i);
            }
        }
        return Optional.empty();
    }

    private Optional<Integer> paneTargetAt(Point screen, TabId from, boolean newTab) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(from, "from");
        Point p = new Point(screen);
        SwingUtilities.convertPointFromScreen(p, strip);
        if (!strip.contains(p)) {
            return Optional.empty();
        }
        // + 부터 막대 오른쪽 끝까지가 새 탭이다 — 탭이 넘치면 + · ▾ 만 남는다
        if (p.x >= row().plusX()) {
            return newTab ? Optional.of(tabs.size()) : Optional.empty();
        }
        return row().hit(p.x, offset).filter(i -> !tabs.get(i).id().equals(from));
    }

    private void scrollBy(int direction) {
        scroll.animateTo(row().step(offset, direction));
    }

    private void resetPress() {
        press = Optional.empty();
        dragging = false;
        insert = Optional.empty();
    }

    // ---- 이름 칸 ----

    private void startEditing(int index) {
        commitEditing();
        Entry entry = tabs.get(index);
        String original = entry.title().text();
        JTextField field = new JTextField();
        ((AbstractDocument) field.getDocument()).setDocumentFilter(new NameLimit());
        field.setText(original);
        field.setToolTipText(Msg.TAB_RENAME_HINT.text());
        Themed.background(field, ColorToken.TERM);
        Themed.foreground(field, ColorToken.TEXT);
        field.setBorder(new CompoundBorder(new AccentOutline(), new EmptyBorder(0, 6, 0, 6)));
        field.addActionListener(e -> commitEditing());
        field.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "tanager.tab.cancelRename");
        field.getActionMap().put("tanager.tab.cancelRename", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancelEditing();
            }
        });
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                if (!e.isTemporary()) {
                    commitEditing();
                }
            }
        });
        editing = Optional.of(new Editing(entry.id(), original, field));
        strip.add(field, 0);
        strip.revalidate();
        strip.doLayout();
        field.selectAll();
        field.requestFocusInWindow();
        strip.repaint();
    }

    // 글자를 바꾸지 않았으면 아무것도 하지 않는다 — 자동 이름을 그대로 Enter 하면 사용자 이름으로 굳지 않게
    private void commitEditing() {
        if (editing.isEmpty()) {
            return;
        }
        Editing done = editing.get();
        String text = done.field().getText().strip();
        closeEditor(done);
        if (text.isEmpty()) {
            actions.rename(done.tab(), Optional.empty());
        } else if (!text.equals(done.original())) {
            actions.rename(done.tab(), Optional.of(text));
        }
        actions.editingEnded();
    }

    private void cancelEditing() {
        editing.ifPresent(done -> {
            closeEditor(done);
            actions.editingEnded();
        });
    }

    // 먼저 비워 둔다 — 칸을 떼면 포커스를 잃어 commitEditing 이 다시 불린다
    private void closeEditor(Editing done) {
        editing = Optional.empty();
        strip.remove(done.field());
        strip.revalidate();
        strip.repaint();
    }

    /** 이름 칸은 탭 이름 최대 길이(코드 포인트)까지만 받는다 — 넘치는 글자는 버린다. */
    private static final class NameLimit extends DocumentFilter {
        @Override
        public void insertString(FilterBypass fb, int offset, String text, AttributeSet attrs)
                throws BadLocationException {
            replace(fb, offset, 0, text, attrs);
        }

        @Override
        public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                throws BadLocationException {
            String current = fb.getDocument().getText(0, fb.getDocument().getLength());
            String kept = current.substring(0, offset) + current.substring(offset + length);
            int room = TabName.MAX_LENGTH - kept.codePointCount(0, kept.length());
            String inserted = text == null ? "" : text;
            if (inserted.codePointCount(0, inserted.length()) > room) {
                inserted = room <= 0 ? "" : inserted.substring(0, inserted.offsetByCodePoints(0, room));
            }
            fb.replace(offset, length, inserted, attrs);
        }
    }

    /** 이름 칸 테두리: 1px 강조색, 모서리는 창과 같은 반지름. */
    private static final class AccentOutline extends AbstractBorder {
        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                int arc = UIManager.getInt("Tanager.pane.arc");
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ThemeColors.get(ColorToken.ACCENT));
                g2.drawRoundRect(x, y, width - 1, height - 1, arc, arc);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(1, 1, 1, 1);
        }
    }

    // ---- 버튼 ----

    // ▾ 는 글꼴의 삼각형 대신 그린 꺾쇠(#273). 포커스를 받지 않는다
    private static JButton shellsButton(Msg tooltip) {
        JButton button = new JButton(new ChromeIcon(ChromeIcon.Shape.CHEVRON_DOWN, 14));
        button.setToolTipText(tooltip.text());
        button.setFocusable(false);
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.setMargin(new Insets(0, 0, 0, 0));
        return button;
    }

    // 포커스를 받지 않아 눌러도 키보드 포커스가 터미널에 남는다
    private static JButton button(String glyph, Msg tooltip) {
        JButton button = new JButton(glyph);
        button.setToolTipText(tooltip.text());
        button.setFocusable(false);
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.setMargin(new Insets(0, 0, 0, 0));
        return button;
    }

    /** 탭을 그리고 마우스를 받는 막대. 자식은 ‹ › + 와 이름 칸이다. */
    private final class Strip extends JComponent {
        // UI 위임자가 없는 JComponent 라 updateUI 가 색을 다시 깔지 않는다 — 만들 때 한 번 칠해 두면 테마를 바꿔도 옛 바탕이 남았다(#296)
        @Override
        public Color getBackground() {
            Color face = UIManager.getColor(ROW_FACE);
            return face != null ? face : super.getBackground();
        }

        @Override
        public Dimension getPreferredSize() {
            int width = TabStrip.layout(labels(), Integer.MAX_VALUE, TabBar.this::textWidth)
                    .preferredWidth();
            return new Dimension(width, TabBar.HEIGHT);
        }

        // 넘쳐도 탭 하나와 ‹ › + 는 들어가게
        @Override
        public Dimension getMinimumSize() {
            return new Dimension(
                    TabStrip.ARROW * 2 + TabStrip.MIN_WIDTH + TabStrip.PLUS_GAP + TabStrip.PLUS + TabStrip.SHELLS,
                    TabBar.HEIGHT);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        public void doLayout() {
            TabStrip.Row row = row();
            int clamped = row.clamp(offset);
            if (clamped != offset) {
                scroll.jumpTo(clamped);
            }
            left.setVisible(row.overflow());
            right.setVisible(row.overflow());
            left.setBounds(0, BUTTON_TOP, TabStrip.ARROW, BUTTON_HEIGHT);
            right.setBounds(row.rightArrowX(), BUTTON_TOP, TabStrip.ARROW, BUTTON_HEIGHT);
            plus.setBounds(row.plusX(), BUTTON_TOP, TabStrip.PLUS, BUTTON_HEIGHT);
            shells.setBounds(row.shellsX(), BUTTON_TOP, TabStrip.SHELLS, BUTTON_HEIGHT);
            editing.ifPresent(edit -> indexOf(edit.tab()).ifPresent(index -> {
                TabStrip.Slot slot = row.slots().get(index);
                edit.field()
                        .setBounds(
                                row.viewportX() + slot.x() - offset,
                                TAB_TOP + (TAB_HEIGHT - EDITOR_HEIGHT) / 2,
                                row.editorWidth(index),
                                EDITOR_HEIGHT);
            }));
        }

        // Swing 의 툴팁 API 는 없음을 null 로 받는다
        @Override
        public String getToolTipText(MouseEvent event) {
            TabStrip.Row row = row();
            Optional<Integer> index = row.hit(event.getX(), offset);
            if (index.isEmpty()) {
                return null;
            }
            int i = index.get();
            if (row.onClose(i, event.getX(), offset)) {
                return Msg.TAB_CLOSE.text();
            }
            TabBar.Entry tab = tabs.get(i);
            Optional<String> tooltip = tab.title().tooltip(row.slots().get(i).truncated());
            if (awaiting.contains(tab.id())) {
                // 점의 색만으로 알리지 않는다(#375)
                return Msg.TAB_AWAITING_INPUT.text(tooltip.orElse(tab.title().text()));
            }
            return tooltip.orElse(null);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
                // 불투명이라 Swing 은 뒤를 칠하지 않는다 — 비워 두면 + · ▾ (투명 버튼) 자리에 다른 화면 조각이 비친다(#287)
                g2.setColor(getBackground());
                g2.fillRect(0, 0, getWidth(), getHeight());
                TabStrip.Row row = row();
                newTabMarker().ifPresent(slot -> paintNewTab(g2, slot));
                g2.clipRect(row.viewportX(), 0, row.viewportWidth(), getHeight());
                for (TabStrip.Slot slot : row.slots()) {
                    paintTab(g2, row, slot);
                }
                paintInsertBar(g2, row);
            } finally {
                g2.dispose();
            }
        }

        private void paintTab(Graphics2D g, TabStrip.Row row, TabStrip.Slot slot) {
            int i = slot.index();
            int x = row.viewportX() + slot.x() - offset;
            if (x + slot.width() < row.viewportX() || x > row.viewportX() + row.viewportWidth()) {
                return;
            }
            Graphics2D tab = (Graphics2D) g.create();
            try {
                if (dragging && press.map(Press::index).orElse(-1) == i) {
                    tab.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, DRAGGED_ALPHA));
                }
                int arc = UIManager.getInt("Component.arc");
                Optional<Color> face = face(i);
                if (face.isPresent()) {
                    tab.setColor(face.get());
                    // 아래 모서리는 각지게 — 높이를 모서리만큼 늘려 막대 밖으로 잘리게 한다
                    tab.fillRoundRect(x, TAB_TOP, slot.width(), TAB_HEIGHT + arc, arc, arc);
                }
                if (paneTarget.equals(Optional.of(i))) {
                    tab.setColor(ThemeColors.get(ColorToken.ACCENT));
                    tab.setStroke(new BasicStroke(TARGET_STROKE));
                    tab.drawRoundRect(x + 1, TAB_TOP + 1, slot.width() - 2, TAB_HEIGHT + arc, arc, arc);
                }
                if (i == active) {
                    tab.setColor(ThemeColors.get(ColorToken.ACCENT));
                    tab.fillRect(x + ACCENT_INSET, TAB_TOP, slot.width() - 2 * ACCENT_INSET, ACCENT_LINE);
                }
                if (awaiting.contains(tabs.get(i).id())) {
                    tab.setColor(ThemeColors.get(ColorToken.WARN));
                    tab.fillOval(
                            x + AWAITING_INSET, TAB_TOP + (TAB_HEIGHT - AWAITING_DOT) / 2, AWAITING_DOT, AWAITING_DOT);
                }
                boolean editingThis = editing.flatMap(e -> indexOf(e.tab())).equals(Optional.of(i));
                if (!editingThis) {
                    paintText(tab, slot, x, i == active || hover.equals(Optional.of(i)));
                    if (i == active || hover.equals(Optional.of(i))) {
                        paintClose(tab, slot, x, hover.equals(Optional.of(i)) && hoverClose);
                    }
                }
            } finally {
                tab.dispose();
            }
        }

        private Optional<Color> face(int i) {
            if (paneTarget.equals(Optional.of(i))) {
                return Optional.of(ThemeColors.get(ColorToken.SELECT));
            }
            if (i == active) {
                return Optional.ofNullable(UIManager.getColor(ACTIVE_FACE));
            }
            if (hover.equals(Optional.of(i))) {
                return Optional.ofNullable(UIManager.getColor(HOVER_FACE));
            }
            return Optional.empty();
        }

        // 셸 부분은 보조색, 나머지는 활성 · 마우스 올린 탭만 본문색(사용자 이름은 굵게 한 톤)
        private void paintText(Graphics2D g, TabStrip.Slot slot, int x, boolean emphasized) {
            TabTitle title = tabs.get(slot.index()).title();
            Font font = font(title.strong());
            FontMetrics metrics = getFontMetrics(font);
            g.setFont(font);
            int baseline = TAB_TOP + (TAB_HEIGHT + metrics.getAscent() - metrics.getDescent()) / 2;
            String shown = slot.shown();
            int muted = Math.min(title.mutedLength(), shown.length());
            int textX = x + TabStrip.PAD_LEFT;
            g.setColor(ThemeColors.get(ColorToken.MUTED));
            g.drawString(shown.substring(0, muted), textX, baseline);
            g.setColor(ThemeColors.get(emphasized ? ColorToken.TEXT : ColorToken.MUTED));
            g.drawString(shown.substring(muted), textX + metrics.stringWidth(shown.substring(0, muted)), baseline);
        }

        private void paintClose(Graphics2D g, TabStrip.Slot slot, int x, boolean hot) {
            int boxX = x + slot.width() - TabStrip.PAD_RIGHT - TabStrip.CLOSE_BOX;
            int cx = boxX + TabStrip.CLOSE_BOX / 2;
            int cy = TAB_TOP + TAB_HEIGHT / 2;
            int half = CLOSE_ICON / 2 - 2;
            g.setColor(ThemeColors.get(hot ? ColorToken.TEXT : ColorToken.MUTED));
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine(cx - half, cy - half, cx + half, cy + half);
            g.drawLine(cx - half, cy + half, cx + half, cy - half);
        }

        // 끼울 자리: 탭 사이 간격 가운데의 2px 강조색 막대
        private void paintInsertBar(Graphics2D g, TabStrip.Row row) {
            Optional<Integer> at = insertMarker();
            if (at.isEmpty() || row.slots().isEmpty()) {
                return;
            }
            int index = at.get();
            int content = index < row.slots().size()
                    ? row.slots().get(index).x() - TabStrip.GAP / 2
                    : row.contentWidth() + TabStrip.GAP / 2;
            int x = row.viewportX() + content - offset - INSERT_BAR / 2;
            g.setColor(ThemeColors.get(ColorToken.ACCENT));
            g.fillRect(x, TAB_TOP, INSERT_BAR, TAB_HEIGHT);
        }

        // 새 탭이 생길 자리를 대상 탭과 같은 모양으로 강조한다. + · ▾ 는 그 위에 그려진다
        private void paintNewTab(Graphics2D g, Rectangle r) {
            int arc = UIManager.getInt("Component.arc");
            g.setColor(ThemeColors.get(ColorToken.SELECT));
            g.fillRoundRect(r.x, r.y, r.width, r.height + arc, arc, arc);
            g.setColor(ThemeColors.get(ColorToken.ACCENT));
            g.setStroke(new BasicStroke(TARGET_STROKE));
            g.drawRoundRect(r.x + 1, r.y + 1, r.width - 2, r.height + arc, arc, arc);
        }
    }

    private final class Mouse extends MouseAdapter {
        @Override
        public void mouseMoved(MouseEvent e) {
            TabStrip.Row row = row();
            Optional<Integer> next = row.hit(e.getX(), offset);
            boolean nextClose = next.map(i -> row.onClose(i, e.getX(), offset)).orElse(false);
            if (!next.equals(hover) || nextClose != hoverClose) {
                hover = next;
                hoverClose = nextClose;
                strip.repaint();
            }
        }

        @Override
        public void mouseExited(MouseEvent e) {
            if (hover.isPresent()) {
                hover = Optional.empty();
                hoverClose = false;
                strip.repaint();
            }
        }

        @Override
        public void mousePressed(MouseEvent e) {
            commitEditing();
            if (!SwingUtilities.isLeftMouseButton(e)) {
                return;
            }
            TabStrip.Row row = row();
            Optional<Integer> index = row.hit(e.getX(), offset);
            if (index.isEmpty()) {
                return;
            }
            int i = index.get();
            boolean onClose = row.onClose(i, e.getX(), offset);
            press = Optional.of(new Press(i, e.getX(), onClose));
            // 더블클릭의 두 번째 누름은 다시 고르지 않는다 — 첫 누름의 고르기가 아직 화면에 오지 않았을 수 있다
            if (!onClose && i != active && e.getClickCount() <= 1) {
                actions.select(tabs.get(i).id());
            }
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            if (press.isEmpty() || press.get().onClose()) {
                return;
            }
            if (!dragging && Math.abs(e.getX() - press.get().x()) > DRAG_THRESHOLD) {
                dragging = true;
            }
            if (dragging) {
                insert = Optional.of(row().dropIndex(e.getX(), offset));
                strip.repaint();
            }
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            if (press.isEmpty() || !SwingUtilities.isLeftMouseButton(e)) {
                return;
            }
            Press done = press.get();
            boolean moved = dragging;
            Optional<Integer> at = insert;
            resetPress();
            strip.repaint();
            if (moved && at.isPresent()) {
                int to = TabStrip.moveTarget(done.index(), at.get());
                if (to != done.index()) {
                    actions.move(tabs.get(done.index()).id(), to);
                }
            } else if (done.onClose() && row().onClose(done.index(), e.getX(), offset)) {
                actions.close(tabs.get(done.index()).id());
            }
        }

        @Override
        public void mouseClicked(MouseEvent e) {
            TabStrip.Row row = row();
            Optional<Integer> index = row.hit(e.getX(), offset);
            if (index.isEmpty()) {
                return;
            }
            int i = index.get();
            if (SwingUtilities.isMiddleMouseButton(e)) {
                actions.close(tabs.get(i).id());
            } else if (SwingUtilities.isLeftMouseButton(e)
                    && e.getClickCount() == 2
                    && !row.onClose(i, e.getX(), offset)) {
                startEditing(i);
            }
        }

        @Override
        public void mouseWheelMoved(MouseWheelEvent e) {
            if (e.getWheelRotation() != 0 && row().overflow()) {
                scrollBy(Integer.signum(e.getWheelRotation()));
            }
        }
    }
}
