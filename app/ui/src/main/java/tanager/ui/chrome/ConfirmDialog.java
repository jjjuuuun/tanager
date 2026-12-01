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
import java.util.Objects;
import java.util.Optional;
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

/**
 * 앱 안의 확인 대화 상자(#302): 끝내기 · 기록 잊기 · 섹션 되돌리기. FlatLaf 의 JOptionPane 은 버튼을 오른쪽 끝에 붙이고 아이콘 · 문장은 왼쪽에 둬
 * 한쪽으로 쏠려 보였고, 부모가 사이드바 같은 안쪽 컴포넌트면 앱 창이 아니라 그 컴포넌트 가운데에 떴다. 여기서는 네 변 여백이 같고, 아이콘 + 문장 묶음과
 * 버튼 묶음을 모두 가운데 정렬하며, 늘 부모가 든 <b>창</b>의 가운데에 띄운다. EDT 에서만 쓴다.
 */
public final class ConfirmDialog {
    /** 네 변 여백 — 고르게 같다. */
    static final int PAD = 22;
    /** 아이콘과 문장 사이. */
    static final int ICON_GAP = 14;
    /** 문장 묶음과 버튼 묶음 사이. */
    static final int SECTION_GAP = 18;
    /** 버튼 사이. */
    static final int BUTTON_GAP = 10;
    /** 문장이 이보다 넓으면 이 폭에서 줄을 바꾼다. */
    static final int TEXT_WIDTH = 380;

    private static final String CANCEL = "tanager.confirm.cancel";

    /** 아이콘 종류. */
    public enum Kind {
        /** 되돌릴 수 없는 일(끝내기 · 잊기). */
        WARNING("OptionPane.warningIcon"),
        /** 묻기(되돌리기). */
        QUESTION("OptionPane.questionIcon");

        private final String iconKey;

        Kind(String iconKey) {
            this.iconKey = iconKey;
        }
    }

    private final JPanel content = new JPanel(new BorderLayout(0, SECTION_GAP));
    private final JPanel message = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
    private final JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, BUTTON_GAP, 0));
    private final JLabel icon = new JLabel();
    private final JLabel text = new JLabel();
    private final JButton ok = new JButton(Msg.DIALOG_OK.text());
    private final JButton cancel = new JButton(Msg.DIALOG_CANCEL.text());

    ConfirmDialog(String sentence, Kind kind) {
        Objects.requireNonNull(sentence, "sentence");
        Objects.requireNonNull(kind, "kind");
        Optional.ofNullable(UIManager.getIcon(kind.iconKey)).ifPresent(this::useIcon);
        text.setText(sentence);
        if (text.getPreferredSize().width > TEXT_WIDTH) {
            // Swing 의 HTML 은 px 를 1.3 배로 그린다 — pt 가 화면 픽셀과 1:1 이다
            text.setText("<html><div style='width:" + TEXT_WIDTH + "pt'>" + Html.escape(sentence) + "</div></html>");
        }
        message.setOpaque(false);
        message.add(icon);
        message.add(text);
        // 버튼 폭을 맞춘다 — 글자 길이가 달라도 묶음이 가운데에서 대칭이 되게
        int width = Math.max(ok.getPreferredSize().width, cancel.getPreferredSize().width);
        for (JButton button : new JButton[] {ok, cancel}) {
            button.setPreferredSize(new Dimension(width, button.getPreferredSize().height));
        }
        buttons.setOpaque(false);
        buttons.add(ok);
        buttons.add(cancel);
        content.setBorder(new EmptyBorder(PAD, PAD, PAD, PAD));
        content.add(message, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
    }

    private void useIcon(Icon image) {
        icon.setIcon(image);
        icon.setBorder(new EmptyBorder(0, 0, 0, ICON_GAP));
    }

    /**
     * {@code parent} 가 든 창 가운데에 모달로 묻는다. 확인이면 true, 취소 · Esc · 닫기면 false. Enter 는 확인이다.
     *
     * @param parent 대화 상자를 띄운 곳(창이든 그 안의 컴포넌트든 — 늘 그 창 가운데에 뜬다)
     */
    public static boolean ask(Component parent, String title, String sentence, Kind kind) {
        Objects.requireNonNull(title, "title");
        ConfirmDialog prompt = new ConfirmDialog(sentence, kind);
        Optional<Window> owner = windowOf(parent);
        JDialog dialog = new JDialog(owner.orElse(null), title, Dialog.ModalityType.APPLICATION_MODAL);
        boolean[] accepted = {false};
        prompt.ok.addActionListener(e -> {
            accepted[0] = true;
            dialog.setVisible(false);
        });
        prompt.cancel.addActionListener(e -> dialog.setVisible(false));
        dialog.setContentPane(prompt.content);
        dialog.getRootPane().setDefaultButton(prompt.ok);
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
        return accepted[0];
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
        return ok;
    }

    JButton cancelButton() {
        return cancel;
    }

    JLabel textLabel() {
        return text;
    }
}
