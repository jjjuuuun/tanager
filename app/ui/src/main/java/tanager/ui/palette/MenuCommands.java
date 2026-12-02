package tanager.ui.palette;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import tanager.ui.chrome.AppMenus;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.ActionIds;
import tanager.ui.keys.KeyAction;

/**
 * 메뉴 막대의 항목을 명령 팔레트의 명령으로(#275). 메뉴 막대와 같은 원본({@link AppMenus#menus})이라 이름 · 단축키 · 하는 일이 메뉴와 어긋나지 않는다.
 * 팔레트를 여는 항목 자신과 셸 목록 하위 메뉴(열 때 셸을 찾는다)는 뺀다.
 */
public final class MenuCommands {
    private MenuCommands() {}

    /**
     * {@code menus} 의 항목들(하위 메뉴 포함). 같은 일은 한 번만 낸다. 고르면 {@code run} 에 그 항목의 일을 넘긴다. 레일 ⚙ 메뉴는 #302 에서
     * 설정 메뉴로 옮겨 따로 받지 않는다.
     */
    public static List<PaletteCommand> of(List<AppMenus.Menu> menus, Consumer<AppMenus.Command> run) {
        Objects.requireNonNull(menus, "menus");
        Objects.requireNonNull(run, "run");
        Map<String, PaletteCommand> commands = new LinkedHashMap<>();
        for (AppMenus.Menu menu : menus) {
            addAll(commands, menu.entries(), run);
        }
        return List.copyOf(commands.values());
    }

    private static void addAll(
            Map<String, PaletteCommand> commands, List<AppMenus.Entry> entries, Consumer<AppMenus.Command> run) {
        for (AppMenus.Entry entry : entries) {
            switch (entry) {
                case AppMenus.Item item -> add(commands, item, item.label(), run);
                case AppMenus.Submenu submenu -> {
                    for (AppMenus.Item item : submenu.items()) {
                        add(commands, item, Msg.PALETTE_IN_SUBMENU.text(submenu.label(), item.label()), run);
                    }
                }
                case AppMenus.Shells shells -> {}
                case AppMenus.Separator separator -> {}
            }
        }
    }

    private static void add(
            Map<String, PaletteCommand> commands, AppMenus.Item item, String label, Consumer<AppMenus.Command> run) {
        if (item.command() instanceof AppMenus.Command.Run(KeyAction.CommandPalette palette)) {
            return;
        }
        String id = idOf(item.command());
        commands.putIfAbsent(
                id, new PaletteCommand(id, label, List.of(id), item.key(), () -> run.accept(item.command())));
    }

    // 키 표의 동작은 동작 id(SDD §8.2), 메뉴에만 있는 일은 여기서 정한 id
    private static String idOf(AppMenus.Command command) {
        return switch (command) {
            case AppMenus.Command.Run(KeyAction action) -> ActionIds.idOf(action);
            case AppMenus.Command.Exit exit -> "app.exit";
            case AppMenus.Command.Copy copy -> "edit.copy";
            case AppMenus.Command.Paste paste -> "edit.paste";
            case AppMenus.Command.Theme(var mode) -> "theme." + mode.name().toLowerCase(Locale.ROOT);
            case AppMenus.Command.PaneToNewTab toNewTab -> "pane.toNewTab";
            case AppMenus.Command.ShowKeys show -> "help.keys";
            case AppMenus.Command.About about -> "help.about";
            case AppMenus.Command.ColorSchemes schemes -> "view.colorSchemes";
            case AppMenus.Command.KeySettings keySettings -> "settings.keys";
            case AppMenus.Command.SidebarWider wider -> "view.sidebarWider";
            case AppMenus.Command.SidebarNarrower narrower -> "view.sidebarNarrower";
        };
    }
}
