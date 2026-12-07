package tanager.ui.files;

import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.KeyStroke;
import tanager.application.port.out.Subscription;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.FileChange;
import tanager.ui.chrome.ConfirmDialog;
import tanager.ui.i18n.Msg;

/** 바뀐 내용 창(#374): 모달이 아니라 여러 개를 띄워 두고 비교할 수 있다. 닫으면(Esc 포함) 읽던 것을 버린다. EDT 에서만 부른다. */
public final class ChangeWindow {
    private static final double SHARE = 0.75;
    private static final Dimension MIN = new Dimension(640, 400);

    private ChangeWindow() {}

    /**
     * @param read 파일 하나의 바뀐 내용을 백그라운드에서 읽어 UI 스레드로 보낸다({@code QueryArtifactsUseCase#change})
     */
    public static void open(
            Component parent, ChangedFile file, BiFunction<ChangedFile, Consumer<FileChange>, Subscription> read) {
        Window owner = owner(parent, Window.class::isInstance, Component::getParent)
                .map(Window.class::cast)
                .orElse(null);
        ChangeView view = new ChangeView(file.file().file().path());
        String name = ArtifactNodes.name(file.file().file());
        JDialog dialog = new JDialog(owner, Msg.CHANGES_TITLE.text(name), Dialog.ModalityType.MODELESS);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setContentPane(view.component());
        JComponent root = dialog.getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        root.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dialog.dispose();
            }
        });
        dialog.setSize(size(Optional.ofNullable(owner).map(Window::getSize)));
        ConfirmDialog.place(dialog, parent);
        Subscription subscription = read.apply(file, view::show);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                subscription.cancel();
            }
        });
        dialog.setVisible(true);
    }

    /**
     * 주인 창: {@code parent} 부터 위로 올라가 처음 만나는 창. 창 자신을 넘기면 그 창이다 — {@code SwingUtilities.getWindowAncestor} 는 그 위를 찾아
     * null 이 된다(560ac99).
     */
    static <C> Optional<C> owner(C parent, Predicate<C> window, UnaryOperator<C> parentOf) {
        for (C at = parent; at != null; at = parentOf.apply(at)) {
            if (window.test(at)) {
                return Optional.of(at);
            }
        }
        return Optional.empty();
    }

    /** 창 크기: 주인의 75%, 최소 640×400. */
    static Dimension size(Optional<Dimension> owner) {
        Dimension base = owner.orElse(MIN);
        return new Dimension(
                Math.max(MIN.width, (int) (base.width * SHARE)), Math.max(MIN.height, (int) (base.height * SHARE)));
    }
}
