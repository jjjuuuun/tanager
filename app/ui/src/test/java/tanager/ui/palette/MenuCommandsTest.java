package tanager.ui.palette;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.KeyConfig;
import tanager.application.port.out.ThemeMode;
import tanager.domain.layout.Orientation;
import tanager.ui.chrome.AppMenus;
import tanager.ui.chrome.SidebarView;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.Keymap;
import tanager.ui.keys.LayoutAction;

/** 메뉴 막대의 항목이 명령 팔레트의 기본 명령이다(#275) — 이름 · 단축키 · 하는 일이 메뉴와 같다. */
class MenuCommandsTest {
    private static final AppMenus.State STATE =
            new AppMenus.State(Optional.of(SidebarView.FOLDERS), true, ThemeMode.SYSTEM);

    private final List<AppMenus.Command> ran = new ArrayList<>();

    private List<PaletteCommand> commands() {
        return MenuCommands.of(AppMenus.menus(Keymap.defaults(), STATE), ran::add);
    }

    private PaletteCommand byId(String id) {
        return commands().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    private static String line(PaletteCommand command) {
        return command.label() + command.key().map(key -> " " + key).orElse("");
    }

    @Test
    @DisplayName("키 표의 동작은 동작 id 로, 이름 · 단축키는 메뉴 그대로 — 오른쪽으로 분할 Alt+Shift+=")
    void keyActionsKeepIdLabelAndKey() {
        // when
        PaletteCommand split = byId("pane.splitRight");

        // then
        assertThat(line(split)).isEqualTo("오른쪽으로 분할 Alt+Shift+=");
        assertThat(split.aliases()).contains("pane.splitRight");
    }

    @Test
    @DisplayName("실행하면 메뉴 항목과 같은 일을 부른다")
    void runCallsMenuCommand() {
        // when
        byId("pane.splitDown").run().run();

        // then
        assertThat(ran).containsExactly(new AppMenus.Command.Run(new LayoutAction.Split(Orientation.COLUMN)));
    }

    @Test
    @DisplayName(
            "메뉴에만 있는 일도 명령이다 — 끝내기 · 복사 · 붙여넣기 · 키 바로 가기 · 정보 · 색 구성표 · 키보드 단축키(설정 창 키 섹션, #302) · 사이드바 넓게 · 좁게(#294) · 알림 보기(#391)")
    void menuOnlyCommands() {
        assertThat(commands())
                .extracting(PaletteCommand::id)
                .contains(
                        "app.exit",
                        "edit.copy",
                        "edit.paste",
                        "help.keys",
                        "help.about",
                        "view.colorSchemes",
                        "settings.keys",
                        "view.sidebarWider",
                        "view.sidebarNarrower",
                        "view.notices");
        assertThat(line(byId("view.notices"))).isEqualTo("알림 보기");
        assertThat(line(byId("edit.copy"))).isEqualTo("복사 Ctrl+Shift+C");
    }

    @Test
    @DisplayName("'새 탭으로'를 찾으면 포커스한 창을 옮기는 명령이 나온다 — 기본 단축키는 없고 설정한 키는 보인다(#332)")
    void paneToNewTab() {
        // when
        List<PaletteCommand> found = PaletteSearch.find(commands(), "새 탭으로", List.of());
        byId("pane.toNewTab").run().run();

        // then
        assertThat(found).extracting(PaletteCommand::id).contains("pane.toNewTab");
        assertThat(line(byId("pane.toNewTab"))).isEqualTo("이 창을 새 탭으로");
        Keymap custom = Keymap.resolve(
                        Keymap.defaults(), new KeyConfig(Optional.empty(), Map.of("pane.toNewTab", "ctrl shift M")))
                .keymap();
        assertThat(MenuCommands.of(AppMenus.menus(custom, STATE), ran::add))
                .filteredOn(command -> command.id().equals("pane.toNewTab"))
                .singleElement()
                .satisfies(command -> assertThat(command.key()).contains("Ctrl+Shift+M"));
        assertThat(ran).containsExactly(new AppMenus.Command.Run(new KeyAction.PaneToNewTab()));
    }

    @Test
    @DisplayName("하위 메뉴 항목은 하위 메뉴 이름을 앞에 붙인다 — 테마: 다크")
    void submenuItemsArePrefixed() {
        // when
        PaletteCommand dark = byId("theme.dark");
        dark.run().run();

        // then
        assertThat(dark.label()).isEqualTo("테마: 다크");
        assertThat(ran).containsExactly(new AppMenus.Command.Theme(ThemeMode.DARK));
    }

    @Test
    @DisplayName("팔레트를 여는 명령 자신과 셸 목록 하위 메뉴는 빼고, id 는 겹치지 않는다")
    void excludesPaletteItselfAndIdsAreUnique() {
        // when
        List<String> ids = commands().stream().map(PaletteCommand::id).toList();

        // then
        assertThat(ids).doesNotContain("palette.open").doesNotHaveDuplicates();
        assertThat(ids).contains("tab.new", "settings.open", "sidebar.toggle", "font.bigger", "pane.close");
    }
}
