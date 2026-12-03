package tanager.ui.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.ShellChoices;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.layout.Direction;
import tanager.domain.layout.LayoutGeometry;
import tanager.domain.layout.LayoutNode;
import tanager.domain.layout.Orientation;
import tanager.domain.layout.Rect;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.KeyHelp;
import tanager.ui.keys.Keymap;
import tanager.ui.keys.LayoutAction;

/**
 * 창 머리줄 우클릭 메뉴의 항목(순수, #149, FR-LAY-09 · 10). 분할 ▸ 상하좌우 · 셸 골라 열기 ▸(#270) · 교환 ▸ 방향 · 새 탭으로 옮기기(#181)
 * · 다른 셸로 다시 열기 ▸ · 기본 셸로 지정(#270) · 닫기. 키가 있는 항목은 이름 뒤에 키를 보인다.
 */
public final class PaneMenu {
    private static final List<Direction> DIRECTIONS =
            List.of(Direction.UP, Direction.DOWN, Direction.LEFT, Direction.RIGHT);

    /** 메뉴 한 줄. */
    public sealed interface Entry {}

    /**
     * 누르는 항목.
     *
     * @param reason 꺼진 이유(툴팁). 켜졌거나 알릴 것이 없으면 비어 있다
     */
    public record Item(String label, boolean enabled, Command command, Optional<String> reason) implements Entry {
        public Item {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(command, "command");
            Objects.requireNonNull(reason, "reason");
        }

        public Item(String label, boolean enabled, Command command) {
            this(label, enabled, command, Optional.empty());
        }
    }

    /** 하위 메뉴. 켜진 항목이 하나도 없으면 비활성이다. */
    public record Submenu(String label, List<Item> items) implements Entry {
        public Submenu {
            Objects.requireNonNull(label, "label");
            items = List.copyOf(items);
        }

        public boolean enabled() {
            return items.stream().anyMatch(Item::enabled);
        }
    }

    /** 하위 메뉴들을 담은 하위 메뉴(셸 골라 열기 ▸ 오른쪽에 ▸ …). 켜진 하위 메뉴가 하나도 없으면 비활성이다. */
    public record Group(String label, List<Submenu> submenus) implements Entry {
        public Group {
            Objects.requireNonNull(label, "label");
            submenus = List.copyOf(submenus);
        }

        public boolean enabled() {
            return submenus.stream().anyMatch(Submenu::enabled);
        }
    }

    /** 항목을 눌렀을 때 할 일. 대상은 메뉴를 연 창이다 — 그 창에 먼저 포커스한다. */
    public sealed interface Command {
        /** 키보드와 같은 동작. */
        record Act(LayoutAction action) implements Command {
            public Act {
                Objects.requireNonNull(action, "action");
            }
        }

        /** 앞쪽(ROW 왼쪽, COLUMN 위)에 새 창을 연다. */
        record SplitBefore(Orientation orientation) implements Command {
            public SplitBefore {
                Objects.requireNonNull(orientation, "orientation");
            }
        }

        /** 맨 뒤의 새 탭으로 옮긴다(#181). 탭의 유일한 창이면 메뉴에서 꺼져 있다. */
        record ToNewTab() implements Command {}

        /** {@code shell} 로 새 창을 연다(#270) — 오른쪽 · 아래는 대상 창 옆, 새 탭은 맨 뒤. */
        record OpenWith(OpenPlacement placement, ShellProfile shell) implements Command {
            public OpenWith {
                Objects.requireNonNull(placement, "placement");
                Objects.requireNonNull(shell, "shell");
            }
        }

        /** 대상 창을 {@code shell} 로 다시 연다(#270). */
        record ReopenWith(ShellProfile shell) implements Command {
            public ReopenWith {
                Objects.requireNonNull(shell, "shell");
            }
        }

        /** {@code shell} 을 기본 셸로 저장한다(#270). */
        record MakeDefault(ShellProfile shell) implements Command {
            public MakeDefault {
                Objects.requireNonNull(shell, "shell");
            }
        }

        /** 할 일이 없다 — 늘 비활성인 항목(셸을 모르는 창의 기본 셸로 지정). */
        record Nothing() implements Command {}
    }

    private PaneMenu() {}

    /**
     * {@code pane} 의 메뉴. 교환 방향은 {@code area} · {@code gap} 으로 그린 배치에서 그쪽에 이웃이 있을 때만 켠다. 없는 창이면 빈 메뉴다.
     *
     * @param shell 그 창의 셸. 모르면(선택 화면 · 기동 전) 다시 열기 · 기본 셸로 지정을 끈다
     * @param profiles 탐지한 셸(탐지 순서). 기본 셸은 모르는 것으로 본다
     */
    public static List<Entry> entries(
            LayoutNode tree,
            PaneId pane,
            Rect area,
            int gap,
            Optional<ShellProfile> shell,
            List<ShellProfile> profiles) {
        return entries(tree, pane, area, gap, shell, new ShellChoices(profiles, Optional.empty()), Keymap.defaults());
    }

    /**
     * {@link #entries(LayoutNode, PaneId, Rect, int, Optional, List)} 와 같고, 셸 후보와 기본 셸은 {@code choices}, 항목의 키 이름은
     * {@code keymap}(지금 쓰는 키)에서 온다.
     */
    public static List<Entry> entries(
            LayoutNode tree,
            PaneId pane,
            Rect area,
            int gap,
            Optional<ShellProfile> shell,
            ShellChoices choices,
            Keymap keymap) {
        Objects.requireNonNull(tree, "tree");
        Objects.requireNonNull(keymap, "keymap");
        Objects.requireNonNull(pane, "pane");
        Objects.requireNonNull(shell, "shell");
        Objects.requireNonNull(choices, "choices");
        if (!tree.panes().contains(pane)) {
            return List.of();
        }
        Submenu split = new Submenu(
                Msg.PANE_MENU_SPLIT.text(),
                List.of(
                        new Item(Msg.PANE_MENU_UP.text(), true, new Command.SplitBefore(Orientation.COLUMN)),
                        act(keymap, Msg.PANE_MENU_DOWN, new LayoutAction.Split(Orientation.COLUMN), true),
                        new Item(Msg.PANE_MENU_LEFT.text(), true, new Command.SplitBefore(Orientation.ROW)),
                        act(keymap, Msg.PANE_MENU_RIGHT, new LayoutAction.Split(Orientation.ROW), true)));
        List<Item> swaps = new ArrayList<>();
        for (Direction direction : DIRECTIONS) {
            boolean neighbor =
                    LayoutGeometry.neighbor(tree, pane, direction, area, gap).isPresent();
            swaps.add(act(keymap, label(direction), new LayoutAction.Swap(direction), neighbor));
        }
        return List.of(
                split,
                ShellMenu.openWith(choices, keymap),
                new Submenu(Msg.PANE_MENU_SWAP.text(), swaps),
                toNewTab(keymap, tree.panes().size() > 1),
                ShellMenu.reopen(choices, shell),
                ShellMenu.makeCurrentDefault(choices, shell),
                act(keymap, Msg.LAYOUT_CLOSE, new LayoutAction.Close(), true));
    }

    private static Item toNewTab(Keymap keymap, boolean movable) {
        return new Item(
                KeyHelp.withKey(keymap, Msg.PANE_MENU_TO_NEW_TAB.text(), new KeyAction.PaneToNewTab()),
                movable,
                new Command.ToNewTab(),
                movable ? Optional.empty() : Optional.of(Msg.PANE_SOLE_IN_TAB.text()));
    }

    private static Item act(Keymap keymap, Msg name, LayoutAction action, boolean enabled) {
        return new Item(KeyHelp.withKey(keymap, name.text(), action), enabled, new Command.Act(action));
    }

    private static Msg label(Direction direction) {
        return switch (direction) {
            case UP -> Msg.PANE_MENU_UP;
            case DOWN -> Msg.PANE_MENU_DOWN;
            case LEFT -> Msg.PANE_MENU_LEFT;
            case RIGHT -> Msg.PANE_MENU_RIGHT;
        };
    }
}
