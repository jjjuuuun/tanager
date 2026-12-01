package tanager.ui.sidebar;

import java.awt.Component;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import tanager.ui.chrome.ConfirmDialog;
import tanager.ui.i18n.Msg;

/** 실제 클립보드 · 확인 대화 · 별칭 입력 대화. EDT 에서 부른다. */
final class SwingInteractions implements SidebarInteractions {
    private final Component parent;

    SwingInteractions(Component parent) {
        this.parent = parent;
    }

    @Override
    public void copy(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
    }

    @Override
    public boolean confirmForget(String label) {
        // 부모는 사이드바 패널이지만 앱 창 가운데에 띄운다(#302)
        return ConfirmDialog.ask(
                parent, Msg.FORGET_TITLE.text(), Msg.FORGET_CONFIRM.text(label), ConfirmDialog.Kind.WARNING);
    }

    // 틀린 값이면 대화 상자를 닫지 않고 칸 아래에 이유를 보인다
    @Override
    public Optional<Optional<String>> editAlias(Optional<String> current) {
        AliasForm form = new AliasForm(current);
        JOptionPane pane = new JOptionPane(form, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION);
        JDialog dialog = pane.createDialog(parent, Msg.ALIAS_TITLE.text());
        // createDialog 는 사이드바 패널 가운데에 둔다 — 확인 창처럼 앱 창 가운데로(#302)
        ConfirmDialog.place(dialog, parent);
        AtomicReference<Optional<Optional<String>>> result = new AtomicReference<>(Optional.empty());
        pane.addPropertyChangeListener(JOptionPane.VALUE_PROPERTY, event -> {
            if (Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue())) {
                Optional<Optional<String>> submitted = form.submit();
                if (submitted.isEmpty()) {
                    pane.setValue(JOptionPane.UNINITIALIZED_VALUE);
                    dialog.pack();
                    return;
                }
                result.set(submitted);
            }
            dialog.setVisible(false);
        });
        SwingUtilities.invokeLater(form.field()::requestFocusInWindow);
        dialog.setVisible(true);
        dialog.dispose();
        return result.get();
    }
}
