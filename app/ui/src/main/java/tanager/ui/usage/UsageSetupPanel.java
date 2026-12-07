package tanager.ui.usage;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.ui.chrome.ConfirmDialog;
import tanager.ui.html.Html;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Spacing;
import tanager.ui.theme.Themed;

/**
 * 사용률 연결 방법(FR-TK-11, #326): 환경 · 셸을 고르면 맨 위에 그 환경의 연결 상태(연결됨 / 연결 안 됨(이유), #390)를 보이고, 붙일 조각
 * 셋(이미 쓰는 스크립트에 더할 한 줄 · 새 스크립트 · 설정)을 보이고 복사한다. 이 창은 파일을 쓰지 않는다 — 자동 연결이 못 한 경우 붙이는 것은 사용자가
 * 한다. EDT 에서만 쓴다.
 */
final class UsageSetupPanel extends JPanel {
    private static final int TEXT_WIDTH = 620;
    private static final int COLUMNS = 80;
    private static final int COPIED_MILLIS = 1200;

    private final CardLayout cards = new CardLayout();
    private final JPanel pages = new JPanel(cards);
    private final JComboBox<String> chooser = new JComboBox<>();
    private final List<List<JButton>> copies = new ArrayList<>();
    private final Consumer<String> clipboard;

    UsageSetupPanel(List<UsageSetup> setups, Consumer<String> clipboard) {
        super(new BorderLayout(0, Spacing.BUTTON_GAP.px()));
        this.clipboard = Objects.requireNonNull(clipboard, "clipboard");
        setBorder(Spacing.dialog());
        JPanel top = column();
        top.add(sentence(setups.isEmpty() ? Msg.USAGE_SETUP_NONE.text() : Msg.USAGE_SETUP_INTRO.text()));
        if (!setups.isEmpty()) {
            top.add(Box.createVerticalStrut(Spacing.BUTTON_GAP.px()));
            chooser.setAlignmentX(0);
            top.add(chooser);
        }
        add(top, BorderLayout.NORTH);
        for (UsageSetup setup : setups) {
            String name = name(setup);
            chooser.addItem(name);
            pages.add(page(setup), name);
        }
        chooser.addActionListener(e -> cards.show(pages, (String) chooser.getSelectedItem()));
        add(pages, BorderLayout.CENTER);
        if (!setups.isEmpty()) {
            add(sentence(Msg.USAGE_SETUP_AFTER.text()), BorderLayout.SOUTH);
        }
    }

    /** {@code parent} 가 든 창 가운데에 띄운다. 조각을 붙이며 볼 수 있게 모달이 아니다. */
    static void open(Component parent, List<UsageSetup> setups, Consumer<String> clipboard) {
        JDialog dialog = new JDialog(
                SwingUtilities.getWindowAncestor(parent), Msg.USAGE_SETUP_TITLE.text(), Dialog.ModalityType.MODELESS);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setContentPane(new UsageSetupPanel(setups, clipboard));
        dialog.pack();
        ConfirmDialog.place(dialog, parent);
        dialog.setVisible(true);
    }

    private static String name(UsageSetup setup) {
        String shell = switch (setup.shell()) {
            case BASH -> "bash";
            case POWERSHELL -> "PowerShell";
        };
        return UsageText.environment(setup.env()) + " · " + shell;
    }

    private JPanel page(UsageSetup setup) {
        List<JButton> buttons = new ArrayList<>();
        JPanel page = column();
        page.add(heading(linkText(Messages.of(Locale.getDefault(Locale.Category.DISPLAY)), setup.link())));
        page.add(Box.createVerticalStrut(Spacing.BUTTON_GAP.px()));
        page.add(heading(Msg.USAGE_SETUP_HAVE.text()));
        page.add(snippet(
                switch (setup.shell()) {
                    case BASH -> Msg.USAGE_SETUP_LINE_BASH.text();
                    case POWERSHELL -> Msg.USAGE_SETUP_LINE_POWERSHELL.text();
                },
                setup.line(),
                buttons));
        page.add(heading(Msg.USAGE_SETUP_NEW.text()));
        page.add(snippet(Msg.USAGE_SETUP_SCRIPT.text(setup.scriptFile()), setup.script(), buttons));
        page.add(snippet(Msg.USAGE_SETUP_SETTINGS.text(setup.settingsFile()), setup.settings(), buttons));
        copies.add(buttons);
        return page;
    }

    /** 연결 상태 한 줄 — "연결됨 …" 또는 "연결 안 됨 — 이유"(#390). */
    static String linkText(Messages messages, UsageLinkState state) {
        Msg reason = switch (state) {
            case CONNECTED -> Msg.USAGE_LINK_CONNECTED;
            case NOT_CONNECTED -> Msg.USAGE_LINK_REASON_PENDING;
            case OFF -> Msg.USAGE_LINK_REASON_OFF;
            case NO_USER_DIR -> Msg.USAGE_LINK_REASON_NO_USER_DIR;
            case BROKEN_SETTINGS -> Msg.USAGE_LINK_REASON_BROKEN;
            case INLINE_COMMAND -> Msg.USAGE_LINK_REASON_INLINE;
            case UNKNOWN_SCRIPT -> Msg.USAGE_LINK_REASON_UNKNOWN_SCRIPT;
            case SCRIPT_MISSING -> Msg.USAGE_LINK_REASON_SCRIPT_MISSING;
            case LINKED_FILE -> Msg.USAGE_LINK_REASON_LINKED_FILE;
            case EXECUTABLE_SCRIPT -> Msg.USAGE_LINK_REASON_EXECUTABLE_SCRIPT;
            case SCRIPT_OUTSIDE -> Msg.USAGE_LINK_REASON_SCRIPT_OUTSIDE;
            case SCRIPT_ENCODING -> Msg.USAGE_LINK_REASON_SCRIPT_ENCODING;
            case UNQUOTABLE_PATH -> Msg.USAGE_LINK_REASON_UNQUOTABLE_PATH;
            case REPLACE_UNSUPPORTED -> Msg.USAGE_LINK_REASON_REPLACE_UNSUPPORTED;
            case BUSY -> Msg.USAGE_LINK_REASON_BUSY;
            case FAILED -> Msg.USAGE_LINK_REASON_FAILED;
            case MANUAL -> Msg.USAGE_LINK_REASON_MANUAL;
        };
        return state == UsageLinkState.CONNECTED
                ? messages.text(reason)
                : messages.text(Msg.USAGE_LINK_NOT_CONNECTED, messages.text(reason));
    }

    private JPanel snippet(String label, String code, List<JButton> buttons) {
        JPanel box = new JPanel(new BorderLayout(Spacing.BUTTON_GAP.px(), Spacing.ROW_Y.px()));
        box.setAlignmentX(0);
        box.setBorder(BorderFactory.createEmptyBorder(Spacing.ROW_Y.px(), 0, Spacing.BUTTON_GAP.px(), 0));
        JTextArea area = new JTextArea(
                code.strip(), Math.min(6, (int) code.strip().lines().count()), COLUMNS);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, area.getFont().getSize()));
        area.setCaretPosition(0);
        JButton copy = new JButton(Msg.USAGE_SETUP_COPY.text());
        Timer restore = new Timer(COPIED_MILLIS, e -> copy.setText(Msg.USAGE_SETUP_COPY.text()));
        restore.setRepeats(false);
        copy.addActionListener(e -> {
            clipboard.accept(code);
            copy.setText(Msg.TOOLKIT_ACTION_COPIED.text());
            restore.restart();
        });
        buttons.add(copy);
        box.add(sentence(label), BorderLayout.NORTH);
        box.add(new JScrollPane(area), BorderLayout.CENTER);
        JPanel side = new JPanel(new BorderLayout());
        side.add(copy, BorderLayout.NORTH);
        box.add(side, BorderLayout.EAST);
        return box;
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private static JLabel heading(String text) {
        JLabel label = sentence(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        return label;
    }

    private static JLabel sentence(String text) {
        JLabel label = new JLabel();
        label.setText(Html.wrapped(
                text, TEXT_WIDTH, line -> label.getFontMetrics(label.getFont()).stringWidth(line)));
        label.setAlignmentX(0);
        return Themed.foreground(label, ColorToken.TEXT);
    }

    // ---- 테스트 ----

    List<String> choices() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < chooser.getItemCount(); i++) {
            names.add(chooser.getItemAt(i));
        }
        return names;
    }

    void choose(int index) {
        chooser.setSelectedIndex(index);
    }

    /** 보이는 문장들(위에서부터). */
    String shownText() {
        StringBuilder text = new StringBuilder();
        collect(this, text);
        // 줄바꿈 태그는 낱말 사이에만 들어간다
        return text.toString().replace("<br>", " ");
    }

    private static void collect(Container from, StringBuilder text) {
        for (Component child : from.getComponents()) {
            if (child instanceof JLabel label && label.isVisible()) {
                text.append(label.getText()).append('\n');
            } else if (child instanceof Container box && box.isVisible()) {
                collect(box, text);
            }
        }
    }

    /** 지금 고른 환경의 복사 단추들(위에서부터). */
    List<JButton> copyButtons() {
        return copies.isEmpty() ? List.of() : copies.get(chooser.getSelectedIndex());
    }
}
