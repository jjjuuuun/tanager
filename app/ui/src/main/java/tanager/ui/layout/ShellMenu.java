package tanager.ui.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.ShellChoices;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.session.ShellProfile;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.KeyHelp;
import tanager.ui.keys.Keymap;

/**
 * 셸 고르기 메뉴의 항목(순수, #270). 창 머리줄 메뉴({@link PaneMenu})와 키(Ctrl+Shift+Space)로 여는 팝업이 같이 쓴다 — 제목 표시줄 "+ ▾" 도 이
 * 항목을 그대로 쓰면 된다. 셸 이름 뒤에는 기본 셸 표시가 붙는다. 대상 창은 메뉴를 연 창(팝업은 포커스 창)이다.
 */
public final class ShellMenu {
    private ShellMenu() {}

    /** 키 팝업: 새 탭에 ▸ · 오른쪽에 ▸ · 아래에 ▸ · 다른 셸로 다시 열기 ▸ · 기본 셸로 지정 ▸. */
    public static List<PaneMenu.Entry> popup(ShellChoices choices, Optional<ShellProfile> current) {
        Objects.requireNonNull(choices, "choices");
        Objects.requireNonNull(current, "current");
        return List.of(
                openIn(choices, OpenPlacement.NEW_TAB),
                openIn(choices, OpenPlacement.RIGHT),
                openIn(choices, OpenPlacement.DOWN),
                reopen(choices, current),
                makeDefault(choices));
    }

    /** 셸 골라 열기 ▸ 오른쪽에 ▸ · 아래에 ▸ · 새 탭에 ▸ — 각각 탐지한 모든 셸. 이름 뒤에 키를 보인다. */
    static PaneMenu.Group openWith(ShellChoices choices, Keymap keymap) {
        return new PaneMenu.Group(
                KeyHelp.withKey(keymap, Msg.SHELL_MENU_OPEN_WITH.text(), new KeyAction.ChooseShell()),
                List.of(
                        openIn(choices, OpenPlacement.RIGHT),
                        openIn(choices, OpenPlacement.DOWN),
                        openIn(choices, OpenPlacement.NEW_TAB)));
    }

    /** 다른 셸로 다시 열기 ▸ — {@code current} 를 뺀 모든 셸. 모르면 비어 비활성이다. */
    static PaneMenu.Submenu reopen(ShellChoices choices, Optional<ShellProfile> current) {
        List<PaneMenu.Item> items = new ArrayList<>();
        if (current.isPresent()) {
            for (ShellProfile shell : choices.others(current)) {
                items.add(new PaneMenu.Item(name(choices, shell), true, new PaneMenu.Command.ReopenWith(shell)));
            }
        }
        return new PaneMenu.Submenu(Msg.SHELL_MENU_REOPEN.text(), items);
    }

    /** 기본 셸로 지정 — {@code current} 를 기본으로. 모르거나 이미 기본이면 비활성이다. */
    static PaneMenu.Item makeCurrentDefault(ShellChoices choices, Optional<ShellProfile> current) {
        return current.map(shell -> new PaneMenu.Item(
                        Msg.SHELL_MENU_MAKE_DEFAULT.text(),
                        !choices.isDefault(shell),
                        new PaneMenu.Command.MakeDefault(shell)))
                .orElseGet(() ->
                        new PaneMenu.Item(Msg.SHELL_MENU_MAKE_DEFAULT.text(), false, new PaneMenu.Command.Nothing()));
    }

    /** 기본 셸로 지정 ▸ — 모든 셸, 지금 기본 셸만 비활성. */
    private static PaneMenu.Submenu makeDefault(ShellChoices choices) {
        List<PaneMenu.Item> items = new ArrayList<>();
        for (ShellProfile shell : choices.shells()) {
            items.add(new PaneMenu.Item(
                    name(choices, shell), !choices.isDefault(shell), new PaneMenu.Command.MakeDefault(shell)));
        }
        return new PaneMenu.Submenu(Msg.SHELL_MENU_MAKE_DEFAULT.text(), items);
    }

    private static PaneMenu.Submenu openIn(ShellChoices choices, OpenPlacement placement) {
        List<PaneMenu.Item> items = new ArrayList<>();
        for (ShellProfile shell : choices.shells()) {
            items.add(new PaneMenu.Item(name(choices, shell), true, new PaneMenu.Command.OpenWith(placement, shell)));
        }
        return new PaneMenu.Submenu(placementLabel(placement), items);
    }

    private static String placementLabel(OpenPlacement placement) {
        return switch (placement) {
            case RIGHT -> Msg.SHELL_MENU_RIGHT.text();
            case DOWN -> Msg.SHELL_MENU_DOWN.text();
            case NEW_TAB -> Msg.SHELL_MENU_NEW_TAB.text();
        };
    }

    private static String name(ShellChoices choices, ShellProfile shell) {
        return choices.isDefault(shell) ? Msg.SHELL_MENU_DEFAULT_MARK.text(shell.name()) : shell.name();
    }
}
