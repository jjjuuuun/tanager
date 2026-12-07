package tanager.ui.chrome;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ThemeMode;
import tanager.domain.layout.Orientation;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.Keymap;
import tanager.ui.keys.LayoutAction;
import tanager.ui.keys.TabAction;

/**
 * 제목 표시줄 메뉴 막대와 레일 테마 버튼 메뉴의 내용(#273 · #302, ADR-0006 개정 창 구성 A "메뉴 내용"). 순수 모델이다 — Swing 메뉴는 {@link AppMenuBar} 가 이
 * 값으로 만든다. 단축키 글자는 지금 키 표에서 읽어(#183) 메뉴와 실제 키가 어긋나지 않는다. 메뉴 막대는 명령 팔레트(#275)와 같은 원본이다.
 */
public final class AppMenus {
    // 터미널(JediTerm)이 직접 받는 키라 키 표에 없다(TerminalSettings 의 복사 · 붙여넣기 키)
    private static final String COPY_KEY = "Ctrl+Shift+C";
    private static final String PASTE_KEY = "Ctrl+Shift+V";
    // 창 닫기는 OS 창 장식이 받는다
    private static final String EXIT_KEY = "Alt+F4";

    private AppMenus() {}

    /** 메뉴 하나: 제목 · 밑줄 글자 · 항목. */
    public record Menu(String title, char mnemonic, List<Entry> entries) {
        public Menu {
            Objects.requireNonNull(title, "title");
            entries = List.copyOf(entries);
        }

        /** 제목 안의 밑줄 글자 자리(대소문자 무시, 첫 번째). 없으면 -1. */
        public int mnemonicIndex() {
            return title.toUpperCase(java.util.Locale.ROOT).indexOf(Character.toUpperCase(mnemonic));
        }
    }

    /** 메뉴 항목. */
    public sealed interface Entry {}

    /**
     * 누르는 항목.
     *
     * @param key 오른쪽에 보일 단축키
     * @param checked 켜고 끄는 항목이면 지금 켜졌는지
     */
    public record Item(String label, Command command, Optional<String> key, Optional<Boolean> checked)
            implements Entry {
        public Item {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(command, "command");
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(checked, "checked");
        }
    }

    /** 하위 메뉴(항목만). */
    public record Submenu(String label, List<Item> items) implements Entry {
        public Submenu {
            Objects.requireNonNull(label, "label");
            items = List.copyOf(items);
        }
    }

    /** 열 때 셸 목록으로 채우는 하위 메뉴(셸 탐지는 블로킹될 수 있어 그리는 쪽이 백그라운드에서 읽는다). */
    public record Shells(String label) implements Entry {
        public Shells {
            Objects.requireNonNull(label, "label");
        }
    }

    /** 구분선. */
    public record Separator() implements Entry {}

    /** 항목이 부르는 일. 키 표의 동작이면 {@link Run} 이라 키 · 메뉴 · 레일이 같은 길을 탄다. */
    public sealed interface Command {
        /** 키 표의 동작. */
        record Run(KeyAction action) implements Command {
            public Run {
                Objects.requireNonNull(action, "action");
            }
        }

        /** 앱 끝내기(창 X 와 같다 — 셸이 여럿이면 묻는다). */
        record Exit() implements Command {}

        /** 포커스 창 터미널의 선택 복사. */
        record Copy() implements Command {}

        /** 포커스 창 터미널에 붙여넣기. */
        record Paste() implements Command {}

        /** 테마 고르기(설정 {@code appearance.theme}). */
        record Theme(ThemeMode mode) implements Command {
            public Theme {
                Objects.requireNonNull(mode, "mode");
            }
        }

        /** 키 바로 가기 보기. */
        record ShowKeys() implements Command {}

        /** 앱 정보. */
        record About() implements Command {}

        /** 터미널 색 구성표(설정 창 › 모양, #274). */
        record ColorSchemes() implements Command {}

        /** 키보드 단축키 바꾸기(설정 창 › 키, #302). */
        record KeySettings() implements Command {}

        /** 사이드바 한 칸 넓게 — 경계 끌기의 키보드 길(#294). */
        record SidebarWider() implements Command {}

        /** 사이드바 한 칸 좁게(#294). */
        record SidebarNarrower() implements Command {}

        /** 알림 카드 열기 — 레일 알림 아이콘의 키보드 · 메뉴 길(#391). */
        record ShowNotices() implements Command {}
    }

    /**
     * 켜고 끄는 항목의 지금 상태.
     *
     * @param view 사이드바에 보이는 화면. 접혔으면 empty
     * @param theme 설정의 테마
     */
    public record State(Optional<SidebarView> view, boolean statusBar, ThemeMode theme) {
        public State {
            Objects.requireNonNull(view, "view");
            Objects.requireNonNull(theme, "theme");
        }

        private boolean showing(SidebarView target) {
            return view.equals(Optional.of(target));
        }
    }

    /** 파일 · 편집 · 보기 · 터미널 · 설정 · 도움말(이 순서, 밑줄 글자 F E V T S H — 설정은 IDE 처럼 도움말 앞, #302). */
    public static List<Menu> menus(Keymap keymap, State state) {
        Objects.requireNonNull(keymap, "keymap");
        Objects.requireNonNull(state, "state");
        return List.of(
                file(keymap), edit(keymap), view(keymap, state), terminal(keymap), settings(keymap, state), help());
    }

    /** 밑줄 글자(메뉴 순서). */
    public static List<Character> mnemonics(List<Menu> menus) {
        List<Character> mnemonics = new ArrayList<>();
        for (Menu menu : menus) {
            mnemonics.add(menu.mnemonic());
        }
        return List.copyOf(mnemonics);
    }

    /** 레일 맨 아래 테마 버튼의 작은 메뉴(#302): 다크 · 라이트 · 시스템, 지금 설정에 ✓. */
    public static List<Entry> themeChoices(ThemeMode current) {
        Objects.requireNonNull(current, "current");
        return List.of(
                themeItem(Msg.MENU_THEME_DARK, ThemeMode.DARK, current),
                themeItem(Msg.MENU_THEME_LIGHT, ThemeMode.LIGHT, current),
                themeItem(Msg.MENU_THEME_SYSTEM, ThemeMode.SYSTEM, current));
    }

    private static Menu file(Keymap keymap) {
        return new Menu(
                Msg.MENU_FILE.text(),
                'F',
                List.of(
                        run(keymap, Msg.MENU_NEW_TAB, new TabAction.New()),
                        new Shells(Msg.MENU_NEW_TAB_WITH.text()),
                        run(keymap, Msg.SHELL_MENU_OPEN_WITH, new KeyAction.ChooseShell()),
                        run(keymap, Msg.MENU_OPEN_FOLDER, new KeyAction.OpenFolder()),
                        new Separator(),
                        new Item(Msg.MENU_EXIT.text(), new Command.Exit(), Optional.of(EXIT_KEY), Optional.empty())));
    }

    private static Menu edit(Keymap keymap) {
        return new Menu(
                Msg.MENU_EDIT.text(),
                'E',
                List.of(
                        new Item(Msg.TERMINAL_COPY.text(), new Command.Copy(), Optional.of(COPY_KEY), Optional.empty()),
                        new Item(
                                Msg.TERMINAL_PASTE.text(),
                                new Command.Paste(),
                                Optional.of(PASTE_KEY),
                                Optional.empty()),
                        new Separator(),
                        run(keymap, Msg.KEYS_TREE_SEARCH, new KeyAction.SearchTree())));
    }

    private static Menu view(Keymap keymap, State state) {
        return new Menu(
                Msg.MENU_VIEW.text(),
                'V',
                List.of(
                        toggle(
                                keymap,
                                Msg.MENU_SIDEBAR,
                                new KeyAction.ToggleSidebar(),
                                state.showing(SidebarView.FOLDERS)),
                        toggle(
                                keymap,
                                Msg.MENU_TOOLKIT,
                                new KeyAction.ToggleToolkit(),
                                state.showing(SidebarView.TOOLKIT)),
                        toggle(
                                keymap,
                                Msg.ARTIFACTS_TITLE,
                                new KeyAction.ToggleArtifacts(),
                                state.showing(SidebarView.ARTIFACTS)),
                        toggle(keymap, Msg.DATA_TITLE, new KeyAction.ToggleToolData(), state.showing(SidebarView.DATA)),
                        plain(Msg.MENU_SIDEBAR_WIDER, new Command.SidebarWider()),
                        plain(Msg.MENU_SIDEBAR_NARROWER, new Command.SidebarNarrower()),
                        toggle(keymap, Msg.MENU_STATUS_BAR, new KeyAction.ToggleStatusBar(), state.statusBar()),
                        plain(Msg.MENU_NOTICES, new Command.ShowNotices()),
                        new Separator(),
                        run(keymap, Msg.MENU_FONT_BIGGER, new KeyAction.FontBigger()),
                        run(keymap, Msg.MENU_FONT_SMALLER, new KeyAction.FontSmaller()),
                        run(keymap, Msg.MENU_FONT_RESET, new KeyAction.FontReset()),
                        new Separator(),
                        run(keymap, Msg.MENU_PALETTE, new KeyAction.CommandPalette())));
    }

    private static Menu terminal(Keymap keymap) {
        return new Menu(
                Msg.MENU_TERMINAL.text(),
                'T',
                List.of(
                        run(keymap, Msg.LAYOUT_SPLIT_RIGHT, new LayoutAction.Split(Orientation.ROW)),
                        run(keymap, Msg.LAYOUT_SPLIT_DOWN, new LayoutAction.Split(Orientation.COLUMN)),
                        run(keymap, Msg.LAYOUT_ZOOM, new LayoutAction.Zoom()),
                        new Separator(),
                        run(keymap, Msg.MENU_NEXT_TAB, new TabAction.Next()),
                        run(keymap, Msg.MENU_PREVIOUS_TAB, new TabAction.Previous()),
                        run(keymap, Msg.MENU_PANE_TO_NEW_TAB, new KeyAction.PaneToNewTab()),
                        new Separator(),
                        run(keymap, Msg.LAYOUT_CLOSE, new LayoutAction.Close())));
    }

    // 설정 · 테마 · 색 구성표 · 키(#302 — 파일 메뉴 · 보기 › 테마 · 레일 ⚙ 에 흩어져 있던 것). 언어는 설정 창에서 고른다
    private static Menu settings(Keymap keymap, State state) {
        Submenu theme = new Submenu(
                Msg.MENU_THEME.text(),
                List.of(
                        themeItem(Msg.MENU_THEME_SYSTEM, ThemeMode.SYSTEM, state.theme()),
                        themeItem(Msg.MENU_THEME_DARK, ThemeMode.DARK, state.theme()),
                        themeItem(Msg.MENU_THEME_LIGHT, ThemeMode.LIGHT, state.theme())));
        return new Menu(
                Msg.MENU_SETTINGS_MENU.text(),
                'S',
                List.of(
                        run(keymap, Msg.MENU_SETTINGS, new KeyAction.OpenSettings()),
                        new Separator(),
                        theme,
                        plain(Msg.MENU_COLOR_SCHEMES, new Command.ColorSchemes()),
                        plain(Msg.MENU_KEY_SETTINGS, new Command.KeySettings())));
    }

    private static Menu help() {
        return new Menu(
                Msg.MENU_HELP.text(),
                'H',
                List.of(plain(Msg.MENU_KEYS, new Command.ShowKeys()), plain(Msg.MENU_ABOUT, new Command.About())));
    }

    private static Item run(Keymap keymap, Msg label, KeyAction action) {
        return new Item(label.text(), new Command.Run(action), keymap.keyOf(action), Optional.empty());
    }

    private static Item toggle(Keymap keymap, Msg label, KeyAction action, boolean on) {
        return new Item(label.text(), new Command.Run(action), keymap.keyOf(action), Optional.of(on));
    }

    private static Item plain(Msg label, Command command) {
        return new Item(label.text(), command, Optional.empty(), Optional.empty());
    }

    private static Item themeItem(Msg label, ThemeMode mode, ThemeMode current) {
        return new Item(label.text(), new Command.Theme(mode), Optional.empty(), Optional.of(mode == current));
    }
}
