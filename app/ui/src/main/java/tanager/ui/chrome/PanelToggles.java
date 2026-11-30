package tanager.ui.chrome;

import java.awt.Dimension;
import java.util.Objects;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import tanager.ui.keys.Keymap;

/**
 * 제목 표시줄 창 버튼 앞의 패널 토글 ◧ ◨(#273, ADR-0006 개정 창 구성 A "패널 토글"): {@value #SIZE}×{@value #SIZE} · 아이콘 16 · 간격
 * {@value #GAP}. 켜짐 = 패널 쪽을 채운 아이콘 + {@code select} 바탕, 꺼짐 = 윤곽선만. 툴팁은 상태와 지금 키를 따른다. EDT 에서만 만진다.
 */
public final class PanelToggles {
    /** 버튼 한 변. */
    static final int SIZE = 28;
    /** 버튼 사이. */
    static final int GAP = 4;

    private final JPanel panel = new JPanel();
    private final ChromeButton sidebar = button(ChromeIcon.Shape.PANEL_LEFT);
    private final ChromeButton toolkit = button(ChromeIcon.Shape.PANEL_RIGHT);
    private Keymap keymap;

    public PanelToggles(Runnable toggleSidebar, Runnable toggleToolkit, Keymap keymap) {
        Objects.requireNonNull(toggleSidebar, "toggleSidebar");
        Objects.requireNonNull(toggleToolkit, "toggleToolkit");
        this.keymap = Objects.requireNonNull(keymap, "keymap");
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        panel.add(sidebar);
        panel.add(Box.createRigidArea(new Dimension(GAP, SIZE)));
        panel.add(toolkit);
        sidebar.addActionListener(e -> toggleSidebar.run());
        toolkit.addActionListener(e -> toggleToolkit.run());
        shown(sidebar.isSelected(), toolkit.isSelected());
    }

    /** 제목 표시줄에 놓을 컴포넌트. */
    public JComponent component() {
        return panel;
    }

    /** 패널 상태에 맞춰 모양 · 툴팁을 바꾼다. */
    public void shown(boolean sidebarShown, boolean toolkitShown) {
        apply(sidebar, PanelToggle.look(PanelToggle.Side.SIDEBAR, sidebarShown, keymap));
        apply(toolkit, PanelToggle.look(PanelToggle.Side.TOOLKIT, toolkitShown, keymap));
    }

    /** 키 표가 바뀌었다(#183) — 툴팁의 키를 다시 쓴다. */
    public void keysChanged(Keymap next) {
        keymap = Objects.requireNonNull(next, "next");
        shown(sidebar.isSelected(), toolkit.isSelected());
    }

    ChromeButton sidebarButton() {
        return sidebar;
    }

    ChromeButton toolkitButton() {
        return toolkit;
    }

    private static void apply(ChromeButton button, PanelToggle.Look look) {
        button.setSelected(look.filled());
        button.setToolTipText(look.tooltip());
        button.repaint();
    }

    private static ChromeButton button(ChromeIcon.Shape shape) {
        return new ChromeButton(shape, 16, new Dimension(SIZE, SIZE), ChromeButton.Mark.SELECT_FACE);
    }
}
