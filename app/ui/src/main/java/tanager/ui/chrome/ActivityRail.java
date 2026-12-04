package tanager.ui.chrome;

import java.awt.Dimension;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
 * 폴더 · 도구함 · 산출물 · Claude 데이터(#330, 누르면 그 화면을 사이드바에 보이고, 이미 보이면 사이드바를 접는다 — VS Code 활동 막대처럼. 보이는 동안 왼쪽 2px {@code accent}
 * 막대), 맨 아래 묶음은 위에서부터 알림 아이콘(#391), 사용률 아이콘(#326), 테마 버튼(지금 테마의 해 · 달, 누르면 다크 · 라이트 · 시스템 메뉴 —
 * #302). EDT 에서만 만진다.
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
        /** 사이드바에 {@code view} 를 보인다. 이미 보이면 사이드바를 접는다. */
        void press(SidebarView view);

        /** 테마 버튼을 눌렀다 — {@code invoker} 옆에 테마 메뉴를 띄운다. */
        void theme(JComponent invoker);
    }

    private final JPanel panel = new JPanel() {
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(ActivityRail.WIDTH, super.getPreferredSize().height);
        }
    };
    private final Map<SidebarView, ChromeButton> views = new EnumMap<>(SidebarView.class);
    private final ChromeButton notice = button(ChromeIcon.Shape.BELL, ChromeButton.Mark.NONE);
    private final ChromeButton usage = button(ChromeIcon.Shape.USAGE, ChromeButton.Mark.NONE);
    private final ChromeButton theme = button(ChromeIcon.Shape.MOON, ChromeButton.Mark.NONE);

    public ActivityRail(Actions actions) {
        Objects.requireNonNull(actions, "actions");
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        Themed.background(panel, ColorToken.HEADER);
        panel.setBorder(new EmptyBorder(PAD, PAD, PAD, PAD));
        notice.setToolTipText(Msg.NOTICES_TITLE.text());
        usage.setToolTipText(Msg.USAGE_TITLE.text());
        theme.setToolTipText(Msg.MENU_THEME.text());
        theme.addActionListener(e -> actions.theme(theme));
        for (SidebarView view : SidebarView.values()) {
            ChromeButton button = button(
                    switch (view) {
                        case FOLDERS -> ChromeIcon.Shape.FOLDERS;
                        case TOOLKIT -> ChromeIcon.Shape.TOOLKIT;
                        case ARTIFACTS -> ChromeIcon.Shape.ARTIFACTS;
                        case DATA -> ChromeIcon.Shape.DATA;
                    },
                    ChromeButton.Mark.ACCENT_BAR);
            button.setToolTipText(
                    switch (view) {
                        case FOLDERS -> Msg.SIDEBAR_TITLE.text();
                        case TOOLKIT -> Msg.TOOLKIT_TITLE.text();
                        case ARTIFACTS -> Msg.ARTIFACTS_TITLE.text();
                        case DATA -> Msg.DATA_TITLE.text();
                    });
            button.addActionListener(e -> actions.press(view));
            views.put(view, button);
            panel.add(button);
        }
        panel.add(Box.createVerticalGlue());
        panel.add(notice);
        panel.add(usage);
        panel.add(theme);
    }

    /** 창에 놓을 컴포넌트. */
    public JComponent component() {
        return panel;
    }

    /** 사이드바가 보이는 화면에 맞춰 켜짐 표시를 바꾼다. 접혔으면 empty. */
    public void shown(Optional<SidebarView> shown) {
        views.forEach((view, button) -> button.setSelected(shown.equals(Optional.of(view))));
    }

    /** 지금 깔린 테마에 맞춰 테마 버튼 아이콘을 바꾼다 — 다크면 달, 라이트면 해. */
    public void themeShown(boolean dark) {
        theme.setIcon(new ChromeIcon(dark ? ChromeIcon.Shape.MOON : ChromeIcon.Shape.SUN, ICON));
    }

    /** 사용률 아이콘 위의 알림 아이콘(#391). 모양 · 색 · 배지는 {@code tanager.ui.notice.NoticeView} 가 맡는다. */
    public ChromeButton noticeButton() {
        return notice;
    }

    /** 테마 버튼 위의 사용률 아이콘(#326). 색 · 막대는 {@code tanager.ui.usage.UsageView} 가 맡는다. */
    public ChromeButton usageButton() {
        return usage;
    }

    ChromeButton button(SidebarView view) {
        return views.get(view);
    }

    ChromeButton themeButton() {
        return theme;
    }

    private static ChromeButton button(ChromeIcon.Shape shape, ChromeButton.Mark mark) {
        ChromeButton button = new ChromeButton(shape, ICON, new Dimension(CELL, CELL), mark);
        button.setAlignmentX(0.5f);
        return button;
    }
}
