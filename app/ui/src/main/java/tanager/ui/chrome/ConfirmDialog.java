package tanager.ui.chrome;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import javax.swing.AbstractAction;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.Spacing;

/**
 * 앱 안의 확인 대화 상자(#302): 끝내기 · 기록 잊기 · 섹션 되돌리기 · 설정 창의 저장하지 않은 변경(셋 중 고르기, #310). FlatLaf 의 JOptionPane 은 버튼을 오른쪽 끝에 붙이고 아이콘 · 문장은 왼쪽에 둬
 * 한쪽으로 쏠려 보였고, 부모가 사이드바 같은 안쪽 컴포넌트면 앱 창이 아니라 그 컴포넌트 가운데에 떴다. 여기서는 네 변 여백이 같고, 아이콘 + 문장 묶음과
 * 버튼 묶음을 모두 가운데 정렬하며, 늘 부모가 든 <b>창</b>의 가운데에 띄운다. 여백 · 간격은 공통 기준({@link Spacing}, #306)이다. EDT 에서만
 * 쓴다.
 */
public final class ConfirmDialog {
    /** 문장이 이보다 넓으면 이 폭 안에서 낱말 사이로 줄을 바꾼다. */
    static final int TEXT_WIDTH = 380;

    private static final String CANCEL = "tanager.confirm.cancel";

    /** 아이콘 종류. */
    public enum Kind {
        /** 되돌릴 수 없는 일(끝내기 · 잊기). */
        WARNING("OptionPane.warningIcon"),
        /** 묻기(되돌리기). */
        QUESTION("OptionPane.questionIcon"),
        /** 알리기(정보 창). */
        INFORMATION("OptionPane.informationIcon");

        private final String iconKey;

        Kind(String iconKey) {
            this.iconKey = iconKey;
        }
    }

    private final JPanel content = new JPanel(new BorderLayout(0, Spacing.DIALOG_BUTTONS.px()));
    private final JPanel message = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
    private final JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, Spacing.BUTTON_GAP.px(), 0));
    private final JLabel icon = new JLabel();
    private final JLabel text = new JLabel();
    private final List<JButton> choices = new ArrayList<>();

    ConfirmDialog(String sentence, Kind kind) {
        this(sentence, kind, List.of(Msg.DIALOG_OK.text(), Msg.DIALOG_CANCEL.text()));
    }

    /** @param labels 버튼 글자들(왼쪽부터). 첫 버튼이 기본(Enter)이다 */
    ConfirmDialog(String sentence, Kind kind, List<String> labels) {
        this(kind, labels);
        Objects.requireNonNull(sentence, "sentence");
        if (labels.size() < 2) {
            throw new IllegalArgumentException("버튼은 둘 이상이어야 한다: " + labels);
        }
        // 낱말 사이에서만 줄을 바꾼다(#306) — <div style='width'> 는 한글을 글자마다 끊었다
        text.setText(Html.wrapped(
                sentence,
                TEXT_WIDTH,
                line -> text.getFontMetrics(text.getFont()).stringWidth(line)));
    }

    /** 알리기만 하는 상자: {@code lines} 를 한 줄씩 보이고 버튼은 확인 하나다. */
    static ConfirmDialog information(List<String> lines) {
        ConfirmDialog dialog = new ConfirmDialog(Kind.INFORMATION, List.of(Msg.DIALOG_OK.text()));
        dialog.text.setText(Html.lines(lines));
        return dialog;
    }

    private ConfirmDialog(Kind kind, List<String> labels) {
        Objects.requireNonNull(kind, "kind");
        for (String label : labels) {
            choices.add(new JButton(label));
        }
        Optional.ofNullable(UIManager.getIcon(kind.iconKey)).ifPresent(this::useIcon);
        message.setOpaque(false);
        message.add(icon);
        message.add(text);
        // 버튼 폭을 맞춘다 — 글자 길이가 달라도 묶음이 가운데에서 대칭이 되게
        int width = 0;
        for (JButton button : choices) {
            width = Math.max(width, button.getPreferredSize().width);
        }
        buttons.setOpaque(false);
        for (JButton button : choices) {
            button.setPreferredSize(new Dimension(width, button.getPreferredSize().height));
            buttons.add(button);
        }
        content.setBorder(Spacing.dialog());
        content.add(message, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
    }

    private void useIcon(Icon image) {
        icon.setIcon(image);
        icon.setBorder(new EmptyBorder(0, 0, 0, Spacing.ICON_GAP.px()));
    }

    /**
     * {@code parent} 가 든 창 가운데에 모달로 묻는다. 확인이면 true, 취소 · Esc · 닫기면 false. Enter 는 확인이다.
     *
     * @param parent 대화 상자를 띄운 곳(창이든 그 안의 컴포넌트든 — 늘 그 창 가운데에 뜬다)
     */
    public static boolean ask(Component parent, String title, String sentence, Kind kind) {
        return choose(parent, title, sentence, kind, List.of(Msg.DIALOG_OK.text(), Msg.DIALOG_CANCEL.text()))
                        .orElse(-1)
                == 0;
    }

    /**
     * {@code parent} 가 든 창 가운데에 모달로 버튼 중 하나를 고르게 한다. 누른 버튼의 차례(0 부터), Esc · 닫기면 비어 있다. Enter 는 첫 버튼이다.
     *
     * @param labels 버튼 글자들(왼쪽부터, 둘 이상)
     */
    public static OptionalInt choose(Component parent, String title, String sentence, Kind kind, List<String> labels) {
        return show(parent, title, new ConfirmDialog(sentence, kind, labels));
    }

    /** {@code parent} 가 든 창 가운데에 모달로 {@code lines} 를 보인다. Enter · Esc · 확인으로 닫는다(정보 창, #319). */
    public static void inform(Component parent, String title, List<String> lines) {
        show(parent, title, information(lines));
    }

    private static OptionalInt show(Component parent, String title, ConfirmDialog prompt) {
        Objects.requireNonNull(title, "title");
        Optional<Window> owner = windowOf(parent);
        JDialog dialog = new JDialog(owner.orElse(null), title, Dialog.ModalityType.APPLICATION_MODAL);
        OptionalInt[] chosen = {OptionalInt.empty()};
        for (int i = 0; i < prompt.choices.size(); i++) {
            int index = i;
            prompt.choices.get(i).addActionListener(e -> {
                chosen[0] = OptionalInt.of(index);
                dialog.setVisible(false);
            });
        }
        dialog.setContentPane(prompt.content);
        dialog.getRootPane().setDefaultButton(prompt.choices.getFirst());
        dialog.getRootPane()
                .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), CANCEL);
        dialog.getRootPane().getActionMap().put(CANCEL, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dialog.setVisible(false);
            }
        });
        dialog.setResizable(false);
        dialog.pack();
        place(dialog, parent);
        dialog.setVisible(true);
        dialog.dispose();
        return chosen[0];
    }

    /** 대화 상자를 {@code parent} 가 든 창의 가운데에 둔다(그 창이 있는 화면 안으로). 창이 없으면 주 화면 가운데. */
    public static void place(Window dialog, Component parent) {
        Objects.requireNonNull(dialog, "dialog");
        Optional<Window> owner = windowOf(parent);
        Rectangle screen = owner.map(w -> w.getGraphicsConfiguration().getBounds())
                .orElseGet(() -> GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getDefaultScreenDevice()
                        .getDefaultConfiguration()
                        .getBounds());
        Rectangle anchor = owner.map(Window::getBounds).orElse(screen);
        dialog.setLocation(centerOn(anchor, dialog.getSize(), screen));
    }

    // 컴포넌트면 그것을 든 창 — 사이드바 패널 가운데가 아니라 앱 창 가운데에 뜨게
    static Optional<Window> windowOf(Component parent) {
        if (parent instanceof Window window) {
            return Optional.of(window);
        }
        return Optional.ofNullable(parent).map(SwingUtilities::getWindowAncestor);
    }

    /** {@code size} 크기 대화 상자를 {@code owner} 가운데에 둘 왼쪽 위. 화면({@code screen}) 밖으로 나가면 안으로 들인다. */
    static Point centerOn(Rectangle owner, Dimension size, Rectangle screen) {
        int x = owner.x + (owner.width - size.width) / 2;
        int y = owner.y + (owner.height - size.height) / 2;
        x = Math.max(screen.x, Math.min(x, screen.x + screen.width - size.width));
        y = Math.max(screen.y, Math.min(y, screen.y + screen.height - size.height));
        return new Point(x, y);
    }

    // ---- 테스트 ----

    JPanel content() {
        return content;
    }

    JPanel messageRow() {
        return message;
    }

    JPanel buttonRow() {
        return buttons;
    }

    JButton okButton() {
        return choices.getFirst();
    }

    JButton cancelButton() {
        return choices.getLast();
    }

    List<JButton> choiceButtons() {
        return List.copyOf(choices);
    }

    JLabel textLabel() {
        return text;
    }
}
