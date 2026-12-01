package tanager.ui.palette;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.Point;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.LookAndFeel;
import javax.swing.Popup;
import javax.swing.PopupFactory;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import tanager.ui.i18n.Msg;
import tanager.ui.sidebar.FindQuery;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Spacing;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;

/**
 * 명령 팔레트(#275, ADR-0006 개정 창 구성 A "찾기 상자 (한 곳)"). 가운데 찾기 상자의 글자가 {@code >} 로 시작하면 상자 아래에 명령 목록(최대
 * {@value #MAX_ROWS} 줄, 넘치면 스크롤)을 띄운다. ↑ ↓ 로 고르고 Enter · 클릭으로 실행, Esc 로 닫는다. 명령은 기여자들({@link CommandContributor})이
 * 열 때마다 만든다. 목록이 닫혀 있으면 찾기 칸의 원래 키(사이드바의 Esc · ↓)가 그대로 일한다. EDT 에서만 만진다.
 */
public final class CommandPalette {
    /** 한 번에 보이는 줄 수. */
    static final int MAX_ROWS = 12;

    private final JTextField field;
    private final List<CommandContributor> contributors;
    private final Runnable leave;
    private final DefaultListModel<PaletteCommand> model = new DefaultListModel<>();
    private final JList<PaletteCommand> list = new JList<>(model);
    private final JLabel empty = new JLabel(Msg.PALETTE_EMPTY.text());
    private final JPanel content = new JPanel(new BorderLayout());
    private final JScrollPane scroll = new JScrollPane(list);
    private final Row row = new Row();
    private List<PaletteCommand> all = List.of();
    private List<String> recent = List.of();
    private Optional<Popup> popup = Optional.empty();
    private LookAndFeel styledWith = UIManager.getLookAndFeel();
    private boolean open;

    /**
     * @param field 가운데 찾기 상자의 칸
     * @param contributors 명령을 내는 곳들(앞의 것이 같은 id 를 이긴다)
     * @param leave 명령을 실행하기 전에 부른다 — 포커스를 터미널로 돌려 둔다(명령이 포커스를 옮기면 그쪽이 이긴다)
     */
    public CommandPalette(JTextField field, List<CommandContributor> contributors, Runnable leave) {
        this.field = Objects.requireNonNull(field, "field");
        this.contributors = List.copyOf(contributors);
        this.leave = Objects.requireNonNull(leave, "leave");
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // 키보드 포커스는 찾기 칸에 남는다 — ↑ ↓ Enter 는 칸이 받아 목록을 움직인다
        list.setFocusable(false);
        list.setCellRenderer(row);
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int index = list.locationToIndex(e.getPoint());
                if (index >= 0) {
                    list.setSelectedIndex(index);
                    runSelected();
                }
            }
        });
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setFocusable(false);
        // 팝업 위아래 여백(#306) — 첫 줄 · 마지막 줄이 테두리에 붙지 않게. 목록 바탕으로 칠해지도록 목록에 준다
        list.setBorder(new EmptyBorder(Spacing.POPUP_Y.px(), 0, Spacing.POPUP_Y.px(), 0));
        Themed.foreground(empty, ColorToken.MUTED);
        empty.setBorder(Spacing.popupLine());
        content.setBorder(Themed.line(1, 1, 1, 1, ColorToken.BORDER));
        bind("UP", () -> move(-1), false);
        bind("DOWN", () -> move(1), false);
        bind("ENTER", this::runSelected, false);
        bind("ESCAPE", this::close, true);
        // > 를 지워 폴더 찾기로 돌아가면 닫는다(> 뒤 글자는 찾기 상자가 typed 로 넘긴다)
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                closeUnlessCommand();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                closeUnlessCommand();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                closeUnlessCommand();
            }
        });
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                Component to = e.getOppositeComponent();
                if (to == null || !SwingUtilities.isDescendingFrom(to, content)) {
                    close();
                }
            }
        });
    }

    /** 찾기 상자의 {@code >} 뒤 글자가 {@code text} 로 바뀌었다 — 목록을 열거나 다시 거른다. */
    public void typed(String text) {
        Objects.requireNonNull(text, "text");
        if (!open) {
            all = collect();
            open = true;
        }
        model.clear();
        model.addAll(PaletteSearch.find(all, text, recent));
        if (!model.isEmpty()) {
            list.setSelectedIndex(0);
            list.ensureIndexIsVisible(0);
        }
        place();
    }

    /** 목록이 떠 있는가. */
    boolean showing() {
        return open;
    }

    /** 지금 보이는 명령들(위부터). */
    List<PaletteCommand> shown() {
        List<PaletteCommand> shown = new ArrayList<>();
        for (int i = 0; i < model.size(); i++) {
            shown.add(model.get(i));
        }
        return List.copyOf(shown);
    }

    /** 고른 줄. 없으면 -1. */
    int selected() {
        return list.getSelectedIndex();
    }

    /** 목록 · 줄 렌더러 · "맞는 명령 없음" 의 여백(테스트용). */
    List<Insets> paddings() {
        return List.of(list.getInsets(), row.getInsets(), empty.getInsets());
    }

    /** {@code index} 줄의 이름 · 단축키 글자(테스트용). */
    List<JLabel> rowLabels(int index) {
        row.getListCellRendererComponent(list, model.get(index), index, false, false);
        return List.of(row.name, row.key);
    }

    private List<PaletteCommand> collect() {
        List<PaletteCommand> commands = new ArrayList<>();
        for (CommandContributor contributor : contributors) {
            commands.addAll(contributor.commands());
        }
        return List.copyOf(commands);
    }

    // 목록이 열려 있으면 이 키를 쓰고, 닫혀 있으면(또는 andBefore 면 그 뒤에) 칸의 원래 키 동작을 부른다
    private void bind(String key, Runnable whenOpen, boolean andBefore) {
        KeyStroke stroke = KeyStroke.getKeyStroke(key);
        Optional<Action> before = Optional.ofNullable(field.getInputMap().get(stroke))
                .map(name -> field.getActionMap().get(name));
        String name = "palette." + key;
        field.getInputMap().put(stroke, name);
        field.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                boolean wasOpen = open;
                if (wasOpen) {
                    whenOpen.run();
                }
                if (!wasOpen || andBefore) {
                    before.ifPresent(action -> action.actionPerformed(e));
                }
            }
        });
    }

    private void move(int delta) {
        if (model.isEmpty()) {
            return;
        }
        int next = Math.clamp((long) list.getSelectedIndex() + delta, 0, model.size() - 1);
        list.setSelectedIndex(next);
        list.ensureIndexIsVisible(next);
    }

    private void runSelected() {
        int index = list.getSelectedIndex();
        if (index < 0 || index >= model.size()) {
            return;
        }
        PaletteCommand command = model.get(index);
        recent = PaletteSearch.used(recent, command.id());
        close();
        field.setText("");
        leave.run();
        command.run().run();
    }

    private void closeUnlessCommand() {
        if (open && !(FindQuery.of(field.getText()) instanceof FindQuery.Command)) {
            close();
        }
    }

    private void close() {
        open = false;
        hidePopup();
    }

    // Popup 은 크기를 바꿀 수 없어 글자가 바뀔 때마다 새로 띄운다. 화면에 없으면(headless · 숨은 창) 목록 상태만 둔다
    private void place() {
        hidePopup();
        if (!field.isShowing()) {
            return;
        }
        if (styledWith != UIManager.getLookAndFeel()) {
            styledWith = UIManager.getLookAndFeel();
            SwingUtilities.updateComponentTreeUI(content);
            Themed.recolor(content);
        }
        content.removeAll();
        if (model.isEmpty()) {
            content.add(empty, BorderLayout.CENTER);
        } else {
            list.setVisibleRowCount(Math.min(MAX_ROWS, model.size()));
            content.add(scroll, BorderLayout.CENTER);
        }
        content.setPreferredSize(null);
        Dimension size = content.getPreferredSize();
        content.setPreferredSize(new Dimension(Math.max(field.getWidth(), size.width), size.height));
        Point at = field.getLocationOnScreen();
        Popup shown = PopupFactory.getSharedInstance().getPopup(field, content, at.x, at.y + field.getHeight() + 2);
        shown.show();
        popup = Optional.of(shown);
    }

    private void hidePopup() {
        popup.ifPresent(Popup::hide);
        popup = Optional.empty();
    }

    // 줄: 이름은 왼쪽, 단축키는 오른쪽 끝에 흐린 글자로
    private static final class Row extends JPanel implements ListCellRenderer<PaletteCommand> {
        private final JLabel name = new JLabel();
        private final JLabel key = new JLabel();

        Row() {
            super(new BorderLayout(12, 0));
            setBorder(Spacing.row());
            key.setHorizontalAlignment(JLabel.RIGHT);
            add(name, BorderLayout.CENTER);
            add(key, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends PaletteCommand> list,
                PaletteCommand command,
                int index,
                boolean selected,
                boolean focused) {
            name.setText(command.label());
            key.setText(command.key().orElse(""));
            setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            name.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
            key.setForeground(ThemeColors.get(ColorToken.MUTED));
            return this;
        }
    }
}
