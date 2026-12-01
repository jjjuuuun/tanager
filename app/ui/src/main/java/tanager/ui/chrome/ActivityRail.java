package tanager.ui.chrome;

import java.awt.Dimension;
import java.util.Objects;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 왼쪽 활동 레일(#273, ADR-0006 개정 창 구성 A "활동 레일" · #287): 폭 {@value #WIDTH} · {@code header} 바탕 · 칸 {@value #CELL}. 위에 작업
 * 폴더 · 도구함(누르면 그 화면을 사이드바에 보이고, 이미 보이면 사이드바를 접는다 — VS Code 활동 막대처럼. 보이는 동안 왼쪽 2px {@code accent}
 * 막대), 맨 아래 ⚙(작은 메뉴). EDT 에서만 만진다.
 */
public final class ActivityRail {
    /** 레일 폭. */
    public static final int WIDTH = 48;
    /** 버튼 칸. */
    static final int CELL = 40;

    private static final int ICON = 16;
    private static final int PAD = (WIDTH - CELL) / 2;

    /** 레일이 부르는 일. EDT 에서 불린다. */
    public interface Actions {
        /** 사이드바에 작업 폴더를 보인다. 이미 보이면 사이드바를 접는다. */
        void toggleSidebar();

        /** 사이드바에 도구함을 보인다. 이미 보이면 사이드바를 접는다. */
        void toggleToolkit();

        /** ⚙ 를 눌렀다 — {@code invoker} 옆에 작은 메뉴를 띄운다. */
        void gear(JComponent invoker);
    }

    private final JPanel panel = new JPanel() {
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(ActivityRail.WIDTH, super.getPreferredSize().height);
        }
    };
    private final ChromeButton folders = button(ChromeIcon.Shape.FOLDERS, ChromeButton.Mark.ACCENT_BAR);
    private final ChromeButton toolkit = button(ChromeIcon.Shape.TOOLKIT, ChromeButton.Mark.ACCENT_BAR);
    private final ChromeButton gear = button(ChromeIcon.Shape.GEAR, ChromeButton.Mark.NONE);

    public ActivityRail(Actions actions) {
        Objects.requireNonNull(actions, "actions");
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        Themed.background(panel, ColorToken.HEADER);
        panel.setBorder(new EmptyBorder(PAD, PAD, PAD, PAD));
        folders.setToolTipText(Msg.SIDEBAR_TITLE.text());
        toolkit.setToolTipText(Msg.TOOLKIT_TITLE.text());
        gear.setToolTipText(Msg.MENU_SETTINGS.text());
        folders.addActionListener(e -> actions.toggleSidebar());
        toolkit.addActionListener(e -> actions.toggleToolkit());
        gear.addActionListener(e -> actions.gear(gear));
        panel.add(folders);
        panel.add(toolkit);
        panel.add(Box.createVerticalGlue());
        panel.add(gear);
    }

    /** 창에 놓을 컴포넌트. */
    public JComponent component() {
        return panel;
    }

    /** 사이드바가 보이는 화면에 맞춰 켜짐 표시를 바꾼다. */
    public void shown(boolean sidebar, boolean toolkitShown) {
        folders.setSelected(sidebar);
        toolkit.setSelected(toolkitShown);
    }

    ChromeButton foldersButton() {
        return folders;
    }

    ChromeButton toolkitButton() {
        return toolkit;
    }

    ChromeButton gearButton() {
        return gear;
    }

    private static ChromeButton button(ChromeIcon.Shape shape, ChromeButton.Mark mark) {
        ChromeButton button = new ChromeButton(shape, ICON, new Dimension(CELL, CELL), mark);
        button.setAlignmentX(0.5f);
        return button;
    }
}
