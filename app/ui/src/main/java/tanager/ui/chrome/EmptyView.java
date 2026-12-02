package tanager.ui.chrome;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import tanager.domain.session.ShellProfile;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.Keymap;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 마지막 창을 닫은 뒤 터미널 자리에 보이는 빈 화면(#291): 찾은 셸마다 버튼(누르면 그 셸로 새 탭, 기본 셸 표시) · 키 안내 · 작업 폴더 안내. 판정은
 * {@link EmptyScreen} 이 하고 여기는 그리기만 한다. EDT 에서만 쓴다.
 */
public final class EmptyView {
    private static final int GAP = 8;
    private static final float TITLE_GROWTH = 4f;
    private static final float SMALL = 12f;

    private final JPanel root = new JPanel(new GridBagLayout());
    private final JPanel shells = new JPanel();
    private final JPanel hints = new JPanel(new GridLayout(0, 2, 16, 4));
    private final Consumer<ShellProfile> open;
    private final List<JButton> buttons = new ArrayList<>();
    private int preferred = -1;

    /** @param open 셸 버튼을 눌렀을 때 — 그 셸로 새 탭 */
    public EmptyView(Consumer<ShellProfile> open) {
        this.open = Objects.requireNonNull(open, "open");
        root.setOpaque(false);
        root.setFocusable(true);
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));

        JLabel title = Themed.foreground(new JLabel(Msg.EMPTY_TITLE.text()), ColorToken.TEXT);
        title.setFont(title.getFont().deriveFont(Font.BOLD, title.getFont().getSize2D() + TITLE_GROWTH));
        column.add(centered(title));
        column.add(Box.createVerticalStrut(GAP));
        column.add(centered(Themed.foreground(new JLabel(Msg.EMPTY_SHELLS.text()), ColorToken.MUTED)));
        column.add(Box.createVerticalStrut(GAP * 2));

        shells.setOpaque(false);
        shells.setLayout(new BoxLayout(shells, BoxLayout.Y_AXIS));
        column.add(centered(shells));
        column.add(Box.createVerticalStrut(GAP * 3));

        hints.setOpaque(false);
        column.add(centered(hints));
        column.add(Box.createVerticalStrut(GAP * 2));
        JLabel folders = Themed.foreground(new JLabel(Msg.EMPTY_FOLDERS.text()), ColorToken.MUTED);
        folders.setFont(folders.getFont().deriveFont(SMALL));
        column.add(centered(folders));

        root.add(column);
    }

    /** 터미널 자리에 놓을 부품. */
    public JComponent component() {
        return root;
    }

    /** 셸 버튼을 {@code rows}(탐지 순서)로 다시 만든다. 없으면 "찾은 셸이 없다" 한 줄. */
    public void shells(List<ShellChooser.Row> rows) {
        Objects.requireNonNull(rows, "rows");
        shells.removeAll();
        buttons.clear();
        preferred = -1;
        if (rows.isEmpty()) {
            shells.add(centered(Themed.foreground(new JLabel(Msg.TAB_SHELLS_NONE.text()), ColorToken.MUTED)));
        }
        for (ShellChooser.Row row : rows) {
            String label = row.isDefault()
                    ? Msg.TAB_SHELLS_DEFAULT.text(row.shell().name())
                    : row.shell().name();
            JButton button = new JButton(label);
            button.setToolTipText(ShellTips.connected(row.shell()));
            button.setAlignmentX(Component.CENTER_ALIGNMENT);
            button.addActionListener(e -> open.accept(row.shell()));
            if (row.isDefault()) {
                preferred = buttons.size();
            }
            buttons.add(button);
        }
        // 버튼 너비를 가장 긴 이름에 맞춰 한 줄로 가지런히 둔다
        int width = 0;
        for (JButton button : buttons) {
            width = Math.max(width, button.getPreferredSize().width);
        }
        for (JButton button : buttons) {
            Dimension size = new Dimension(width, button.getPreferredSize().height);
            button.setPreferredSize(size);
            button.setMaximumSize(size);
            shells.add(button);
            shells.add(Box.createVerticalStrut(GAP / 2));
        }
        root.revalidate();
        root.repaint();
    }

    /** 키 안내를 {@code keymap} 으로 다시 쓴다(#183 키 재정의). */
    public void keysChanged(Keymap keymap) {
        hints.removeAll();
        for (EmptyScreen.Hint hint : EmptyScreen.hints(keymap)) {
            hints.add(Themed.foreground(new JLabel(hint.label()), ColorToken.MUTED));
            hints.add(Themed.foreground(new JLabel(hint.key()), ColorToken.TEXT));
        }
        root.revalidate();
        root.repaint();
    }

    /** 키보드 포커스를 기본 셸 버튼(없으면 첫 버튼, 그것도 없으면 화면)으로. */
    public void focus() {
        if (buttons.isEmpty()) {
            root.requestFocusInWindow();
            return;
        }
        buttons.get(Math.max(preferred, 0)).requestFocusInWindow();
    }

    private static JComponent centered(JComponent component) {
        component.setAlignmentX(Component.CENTER_ALIGNMENT);
        component.setBorder(new EmptyBorder(0, 0, 0, 0));
        return component;
    }
}
