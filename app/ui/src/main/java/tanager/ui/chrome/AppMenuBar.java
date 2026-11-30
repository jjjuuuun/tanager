package tanager.ui.chrome;

import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * {@link AppMenus} 모델로 Swing 메뉴를 만든다(#273). 메뉴 다섯 개는 한 번 만들어 제목 표시줄에 두고, 항목은 열 때마다 지금 모델(키 표 · 켜짐 상태)로
 * 다시 채운다. 단축키 글자는 오른쪽에 그리기만 한다 — Swing 가속키(setAccelerator)와 밑줄 키(setMnemonic)는 쓰지 않는다: 키는 메인 창의 키
 * 판정(#148 · {@link MenuKeys})이 한 곳에서 맡아, Alt+F 가 셸로 가고 키가 두 번 불리지 않게. EDT 에서만 만진다.
 */
public final class AppMenuBar {
    /** 메뉴가 부르는 일. EDT 에서 불린다. */
    public interface Handler {
        /** 항목을 눌렀다. */
        void command(AppMenus.Command command);

        /** "새 탭 (셸 고르기)" 하위 메뉴를 연다 — 셸 목록으로 {@code submenu} 를 채운다(비동기로 채워도 된다). */
        void fillShells(JMenu submenu);
    }

    private final Supplier<List<AppMenus.Menu>> model;
    private final Handler handler;
    private final List<JMenu> menus = new ArrayList<>();

    public AppMenuBar(Supplier<List<AppMenus.Menu>> model, Handler handler) {
        this.model = Objects.requireNonNull(model, "model");
        this.handler = Objects.requireNonNull(handler, "handler");
        List<AppMenus.Menu> now = model.get();
        for (int i = 0; i < now.size(); i++) {
            JMenu menu = new JMenu(now.get(i).title());
            menu.setDisplayedMnemonicIndex(now.get(i).mnemonicIndex());
            menu.setFocusable(false);
            int index = i;
            menu.addMenuListener(new MenuListener() {
                @Override
                public void menuSelected(MenuEvent e) {
                    fill(index);
                }

                @Override
                public void menuDeselected(MenuEvent e) {}

                @Override
                public void menuCanceled(MenuEvent e) {}
            });
            menus.add(menu);
        }
    }

    /** 제목 표시줄에 놓을 메뉴(순서대로). */
    public List<JComponent> components() {
        return List.copyOf(menus);
    }

    /** 밑줄 글자(메뉴 순서). */
    public List<Character> mnemonics() {
        return AppMenus.mnemonics(model.get());
    }

    /** 메뉴 {@code index} 를 강조한다(열지 않는다 — Alt 를 눌렀다 뗐을 때). */
    public void highlight(int index) {
        JMenu menu = menus.get(index);
        if (menu.getParent() instanceof JMenuBar bar) {
            MenuSelectionManager.defaultManager().setSelectedPath(new MenuElement[] {bar, menu});
        }
    }

    /** 메뉴 {@code index} 를 연다. */
    public void open(int index) {
        fill(index);
        menus.get(index).doClick(0);
    }

    /** 강조 · 열린 메뉴를 닫는다. */
    public void close() {
        MenuSelectionManager.defaultManager().clearSelectedPath();
    }

    /** 메뉴가 열려 있거나 강조돼 있다. */
    public boolean active() {
        MenuElement[] path = MenuSelectionManager.defaultManager().getSelectedPath();
        if (path.length == 0) {
            return false;
        }
        for (JMenu menu : menus) {
            if (path[0] == menu.getParent()) {
                return true;
            }
        }
        return false;
    }

    /** 메뉴 {@code index} 의 항목(테스트용 — 지금 모델로 채운 뒤). */
    JPopupMenu filled(int index) {
        fill(index);
        return menus.get(index).getPopupMenu();
    }

    private void fill(int index) {
        JMenu menu = menus.get(index);
        AppMenus.Menu now = model.get().get(index);
        menu.setText(now.title());
        menu.setDisplayedMnemonicIndex(now.mnemonicIndex());
        menu.removeAll();
        for (AppMenus.Entry entry : now.entries()) {
            add(menu, entry);
        }
    }

    private void add(JMenu menu, AppMenus.Entry entry) {
        switch (entry) {
            case AppMenus.Item item -> menu.add(item(item));
            case AppMenus.Submenu submenu -> {
                JMenu sub = new JMenu(submenu.label());
                for (AppMenus.Item item : submenu.items()) {
                    sub.add(item(item));
                }
                menu.add(sub);
            }
            case AppMenus.Shells shells -> {
                JMenu sub = new JMenu(shells.label());
                sub.addMenuListener(new MenuListener() {
                    @Override
                    public void menuSelected(MenuEvent e) {
                        handler.fillShells(sub);
                    }

                    @Override
                    public void menuDeselected(MenuEvent e) {}

                    @Override
                    public void menuCanceled(MenuEvent e) {}
                });
                menu.add(sub);
            }
            case AppMenus.Separator separator -> menu.addSeparator();
        }
    }

    /** 메뉴 · 팝업에 넣을 항목 하나. 레일 ⚙ 메뉴도 이것으로 만든다. */
    public JMenuItem item(AppMenus.Item item) {
        JMenuItem row = item.checked().isPresent()
                ? new KeyedCheckItem(item.label(), item.key(), item.checked().get())
                : new KeyedItem(item.label(), item.key());
        row.addActionListener(e -> handler.command(item.command()));
        return row;
    }

    /** {@code entries}(레일 ⚙ 메뉴처럼 항목만)를 {@code popup} 에 채운다. */
    public void fill(JPopupMenu popup, List<AppMenus.Entry> entries) {
        popup.removeAll();
        for (AppMenus.Entry entry : entries) {
            switch (entry) {
                case AppMenus.Item item -> popup.add(item(item));
                case AppMenus.Separator separator -> popup.addSeparator();
                case AppMenus.Submenu submenu -> {
                    JMenu sub = new JMenu(submenu.label());
                    for (AppMenus.Item item : submenu.items()) {
                        sub.add(item(item));
                    }
                    popup.add(sub);
                }
                case AppMenus.Shells shells -> {}
            }
        }
    }

    /** 누를 때 Alt 를 눌렀는가(셸 목록의 Alt+클릭). */
    public static boolean altDown(ActionEvent event) {
        return (event.getModifiers() & ActionEvent.ALT_MASK) != 0
                || (event.getModifiers() & InputEvent.ALT_DOWN_MASK) != 0;
    }

    // 단축키 글자를 항목 오른쪽에 muted 로 그린다(고른 줄은 고른 글자색)
    private static final int KEY_GAP = 24;
    private static final int KEY_RIGHT = 10;

    private static Dimension withKey(JMenuItem item, Dimension size, Optional<String> key) {
        if (key.isEmpty()) {
            return size;
        }
        FontMetrics metrics = item.getFontMetrics(item.getFont());
        return new Dimension(size.width + KEY_GAP + metrics.stringWidth(key.get()) + KEY_RIGHT, size.height);
    }

    private static void paintKey(JMenuItem item, Graphics g, Optional<String> key) {
        if (key.isEmpty()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(item.getFont());
            FontMetrics metrics = g2.getFontMetrics();
            Insets insets = item.getInsets();
            int x = item.getWidth() - insets.right - KEY_RIGHT - metrics.stringWidth(key.get());
            int y = (item.getHeight() + metrics.getAscent() - metrics.getDescent()) / 2;
            g2.setColor(item.isArmed() ? item.getForeground() : ThemeColors.get(ColorToken.MUTED));
            g2.drawString(key.get(), x, y);
        } finally {
            g2.dispose();
        }
    }

    /** 키 글자를 그리는 항목. */
    static final class KeyedItem extends JMenuItem {
        private final Optional<String> key;

        KeyedItem(String label, Optional<String> key) {
            super(label);
            this.key = key;
        }

        Optional<String> key() {
            return key;
        }

        @Override
        public Dimension getPreferredSize() {
            return withKey(this, super.getPreferredSize(), key);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            paintKey(this, g, key);
        }
    }

    /** 켜고 끄는(✓) 항목. */
    static final class KeyedCheckItem extends JCheckBoxMenuItem {
        private final Optional<String> key;

        KeyedCheckItem(String label, Optional<String> key, boolean checked) {
            super(label, checked);
            this.key = key;
        }

        Optional<String> key() {
            return key;
        }

        @Override
        public Dimension getPreferredSize() {
            return withKey(this, super.getPreferredSize(), key);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            paintKey(this, g, key);
        }
    }
}
