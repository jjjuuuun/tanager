package tanager.ui;

import java.util.EnumMap;
import java.util.Map;
import javax.swing.JComponent;
import javax.swing.JPanel;
import tanager.ui.chrome.SidebarView;

/** 테스트용 사이드바 화면 묶음 — 작업 폴더 · 도구함은 받은 것, 나머지는 빈 패널이다. */
final class SidebarScreens {
    private SidebarScreens() {}

    static Map<SidebarView, JComponent> of(JComponent folders, JComponent toolkit) {
        Map<SidebarView, JComponent> screens = new EnumMap<>(SidebarView.class);
        for (SidebarView view : SidebarView.values()) {
            screens.put(view, new JPanel());
        }
        screens.put(SidebarView.FOLDERS, folders);
        screens.put(SidebarView.TOOLKIT, toolkit);
        return screens;
    }
}
