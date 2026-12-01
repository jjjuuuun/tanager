package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.KeyConfig;
import tanager.application.port.out.ThemeMode;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.Keymap;

/**
 * 제목 표시줄 메뉴 막대의 내용(#273, ADR-0006 개정 창 구성 A "메뉴 내용"). 순수 모델이라 Swing 없이 본다. 단축키 글자는 지금 키 표에서 온다(#183).
 */
class AppMenusTest {
    private static final AppMenus.State ALL_SHOWN = new AppMenus.State(true, true, true, ThemeMode.SYSTEM);

    // 항목 하나를 한 줄 글자로: 이름 [키] [✓ · ☐], 하위 메뉴는 ▸, 구분선은 ─
    private static List<String> lines(List<AppMenus.Entry> entries) {
        List<String> lines = new ArrayList<>();
        for (AppMenus.Entry entry : entries) {
            lines.add(
                    switch (entry) {
                        case AppMenus.Item item ->
                            item.label()
                                    + item.key().map(key -> " " + key).orElse("")
                                    + item.checked().map(on -> on ? " ✓" : " ☐").orElse("");
                        case AppMenus.Submenu submenu -> submenu.label() + " ▸";
                        case AppMenus.Shells shells -> shells.label() + " ▸";
                        case AppMenus.Separator separator -> "─";
                    });
        }
        return lines;
    }

    private static AppMenus.Menu menu(List<AppMenus.Menu> menus, char mnemonic) {
        return menus.stream().filter(m -> m.mnemonic() == mnemonic).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("메뉴는 파일 · 편집 · 보기 · 터미널 · 도움말 다섯이고 밑줄 글자는 F E V T H, 밑줄 자리는 제목 안의 그 글자다")
    void fiveMenusWithMnemonics() {
        // when
        List<AppMenus.Menu> menus = AppMenus.menus(Keymap.defaults(), ALL_SHOWN);

        // then
        assertThat(menus)
                .extracting(AppMenus.Menu::title)
                .containsExactly("파일(F)", "편집(E)", "보기(V)", "터미널(T)", "도움말(H)");
        assertThat(menus).extracting(AppMenus.Menu::mnemonic).containsExactly('F', 'E', 'V', 'T', 'H');
        assertThat(menus).extracting(AppMenus.Menu::mnemonicIndex).containsExactly(3, 3, 3, 4, 4);
    }

    @Test
    @DisplayName("파일: 새 탭 (기본 셸) · 새 탭 (셸 고르기) ▸ · 셸 골라 열기(#270) · 폴더에서 열기… Ctrl+Shift+O │ 설정 · 설정 파일 열기 (JSON) │ 끝내기")
    void fileMenu() {
        // when
        AppMenus.Menu file = menu(AppMenus.menus(Keymap.defaults(), ALL_SHOWN), 'F');

        // then
        assertThat(lines(file.entries()))
                .containsExactly(
                        "새 탭 (기본 셸) Ctrl+Shift+T",
                        "새 탭 (셸 고르기) ▸",
                        "셸 골라 열기 Ctrl+Shift+Space",
                        "폴더에서 열기… Ctrl+Shift+O",
                        "─",
                        "설정 Ctrl+,",
                        "설정 파일 열기 (JSON)",
                        "─",
                        "끝내기 Alt+F4");
    }

    @Test
    @DisplayName("편집: 복사 · 붙여넣기 │ 폴더 찾기 Ctrl+Shift+F")
    void editMenu() {
        // when
        AppMenus.Menu edit = menu(AppMenus.menus(Keymap.defaults(), ALL_SHOWN), 'E');

        // then
        assertThat(lines(edit.entries()))
                .containsExactly("복사 Ctrl+Shift+C", "붙여넣기 Ctrl+Shift+V", "─", "폴더 찾기 Ctrl+Shift+F");
    }

    @Test
    @DisplayName(
            "보기: 작업 폴더 · 도구함(사이드바에 보이는 화면 ✓, #287) · 사이드바 넓게 · 좁게(#294) · 상태줄 켜고 끄기(✓) │ 테마 ▸ · 글자 크게 · 작게 · 원래 크기 │ 명령 팔레트")
    void viewMenu() {
        // when
        AppMenus.Menu view =
                menu(AppMenus.menus(Keymap.defaults(), new AppMenus.State(true, false, true, ThemeMode.DARK)), 'V');

        // then
        assertThat(lines(view.entries()))
                .containsExactly(
                        "작업 폴더 Ctrl+Shift+E ✓",
                        "도구함 Ctrl+Shift+K ☐",
                        "사이드바 넓게",
                        "사이드바 좁게",
                        "상태줄 ✓",
                        "─",
                        "테마 ▸",
                        "글자 크게 Ctrl+=",
                        "글자 작게 Ctrl+-",
                        "원래 크기 Ctrl+0",
                        "─",
                        "명령 팔레트 Ctrl+Shift+P");
    }

    @Test
    @DisplayName("보기의 사이드바 넓게 · 좁게는 메뉴에만 있는 일이다(#294)")
    void sidebarWidthCommands() {
        // when
        AppMenus.Menu view = menu(AppMenus.menus(Keymap.defaults(), ALL_SHOWN), 'V');

        // then
        assertThat(view.entries())
                .filteredOn(AppMenus.Item.class::isInstance)
                .extracting(entry -> ((AppMenus.Item) entry).command())
                .contains(new AppMenus.Command.SidebarWider(), new AppMenus.Command.SidebarNarrower());
    }

    @Test
    @DisplayName("보기 › 테마 ▸ 는 시스템 · 다크 · 라이트이고 설정의 테마에 ✓")
    void themeSubmenu() {
        // when
        AppMenus.Menu view =
                menu(AppMenus.menus(Keymap.defaults(), new AppMenus.State(true, true, true, ThemeMode.LIGHT)), 'V');
        AppMenus.Submenu theme = view.entries().stream()
                .filter(AppMenus.Submenu.class::isInstance)
                .map(AppMenus.Submenu.class::cast)
                .findFirst()
                .orElseThrow();

        // then
        assertThat(lines(List.copyOf(theme.items()))).containsExactly("시스템 설정 따르기 ☐", "다크 ☐", "라이트 ✓");
        assertThat(theme.items())
                .extracting(AppMenus.Item::command)
                .containsExactly(
                        new AppMenus.Command.Theme(ThemeMode.SYSTEM),
                        new AppMenus.Command.Theme(ThemeMode.DARK),
                        new AppMenus.Command.Theme(ThemeMode.LIGHT));
    }

    @Test
    @DisplayName("터미널: 오른쪽 · 아래로 분할 · 창 크게 보기 │ 다음 · 이전 탭 │ 창 닫기")
    void terminalMenu() {
        // when
        AppMenus.Menu terminal = menu(AppMenus.menus(Keymap.defaults(), ALL_SHOWN), 'T');

        // then
        assertThat(lines(terminal.entries()))
                .containsExactly(
                        "오른쪽으로 분할 Alt+Shift+=",
                        "아래로 분할 Alt+Shift+-",
                        "창 크게 보기 · 되돌리기 Ctrl+Shift+Z",
                        "─",
                        "다음 탭 Ctrl+Tab",
                        "이전 탭 Ctrl+Shift+Tab",
                        "─",
                        "창 닫기 Ctrl+Shift+W");
    }

    @Test
    @DisplayName("도움말: 키 바로 가기 · Tanager 정보")
    void helpMenu() {
        // when
        AppMenus.Menu help = menu(AppMenus.menus(Keymap.defaults(), ALL_SHOWN), 'H');

        // then
        assertThat(lines(help.entries())).containsExactly("키 바로 가기", "Tanager 정보");
        assertThat(help.entries())
                .extracting(entry -> ((AppMenus.Item) entry).command())
                .containsExactly(new AppMenus.Command.ShowKeys(), new AppMenus.Command.About());
    }

    @Test
    @DisplayName("항목은 키 표의 동작을 부른다 — 바꾼 키는 그 키로, 키를 잃은 동작은 키 없이 보인다")
    void entriesFollowKeymap() {
        // given: 명령 팔레트를 다른 키로
        Keymap keymap = Keymap.resolve(
                        Keymap.defaults(), new KeyConfig(Optional.empty(), Map.of("palette.open", "ctrl shift Y")))
                .keymap();

        // when
        AppMenus.Menu view = menu(AppMenus.menus(keymap, ALL_SHOWN), 'V');
        AppMenus.Item palette = (AppMenus.Item) view.entries().getLast();

        // then
        assertThat(palette.key()).contains("Ctrl+Shift+Y");
        assertThat(palette.command()).isEqualTo(new AppMenus.Command.Run(new KeyAction.CommandPalette()));
    }

    @Test
    @DisplayName("레일의 ⚙ 메뉴: 설정 Ctrl+, · 설정 파일 열기 (JSON) · 키 바로 가기 · 색 구성표…")
    void gearMenu() {
        // when
        List<AppMenus.Entry> gear = AppMenus.gear(Keymap.defaults());

        // then
        assertThat(lines(gear)).containsExactly("설정 Ctrl+,", "설정 파일 열기 (JSON)", "키 바로 가기", "색 구성표…");
        assertThat(gear)
                .extracting(entry -> ((AppMenus.Item) entry).command())
                .containsExactly(
                        new AppMenus.Command.Run(new KeyAction.OpenSettings()),
                        new AppMenus.Command.Run(new KeyAction.OpenSettingsFile()),
                        new AppMenus.Command.ShowKeys(),
                        new AppMenus.Command.ColorSchemes());
    }
}
