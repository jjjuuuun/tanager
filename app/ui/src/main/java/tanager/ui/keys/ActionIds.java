package tanager.ui.keys;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.layout.Direction;
import tanager.domain.layout.Orientation;

/**
 * 설정 파일 {@code keys.bindings} 의 동작 id(SDD §8.2, #183). id 는 바꾸지 않는다 — 바꾸면 사용자의 config.json 이 깨진다. 탭 동작은
 * {@code tab.new} · {@code tab.next} · {@code tab.prev} · {@code tab.select1…10}(#181). 10 은 기본 키가 없고 prefix {@code 0} 이 부른다.
 */
public final class ActionIds {
    private static final List<KeyAction> ALL = ordered();
    private static final Map<String, KeyAction> BY_ID = table();

    private ActionIds() {}

    /** {@code id} 의 동작. 모르는 id(대소문자 포함)면 비어 있다. */
    public static Optional<KeyAction> actionOf(String id) {
        Objects.requireNonNull(id, "id");
        return Optional.ofNullable(BY_ID.get(id));
    }

    /** 모든 동작(SDD §8.2 표 순서). 설정 창의 키 섹션이 이 순서로 줄을 놓는다(#274). */
    public static List<KeyAction> all() {
        return ALL;
    }

    /** {@code action} 의 id. */
    public static String idOf(KeyAction action) {
        Objects.requireNonNull(action, "action");
        return switch (action) {
            case LayoutAction.Split(Orientation orientation) ->
                orientation == Orientation.ROW ? "pane.splitRight" : "pane.splitDown";
            case LayoutAction.Focus(Direction direction) -> "pane.focus" + suffix(direction);
            case LayoutAction.Resize(Direction direction) -> "pane.resize" + suffix(direction);
            case LayoutAction.Swap(Direction direction) -> "pane.swap" + suffix(direction);
            case LayoutAction.Zoom zoom -> "pane.zoom";
            case LayoutAction.Close close -> "pane.close";
            case KeyAction.ToggleSidebar toggle -> "sidebar.toggle";
            case KeyAction.SearchTree search -> "tree.search";
            case KeyAction.ToggleToolkit toggle -> "toolkit.toggle";
            case KeyAction.ToggleArtifacts toggle -> "artifacts.toggle";
            case KeyAction.ToggleToolData toggle -> "toolData.toggle";
            case KeyAction.OpenSettings open -> "settings.open";
            case KeyAction.ChooseShell choose -> "shell.choose";
            case KeyAction.OpenSettingsFile open -> "settings.openJson";
            case KeyAction.OpenFolder open -> "folder.open";
            case KeyAction.FontBigger bigger -> "font.bigger";
            case KeyAction.FontSmaller smaller -> "font.smaller";
            case KeyAction.FontReset reset -> "font.reset";
            case KeyAction.CommandPalette palette -> "palette.open";
            case KeyAction.ToggleStatusBar toggle -> "statusBar.toggle";
            case KeyAction.PaneToNewTab toNewTab -> "pane.toNewTab";
            case TabAction.New create -> "tab.new";
            case TabAction.Next next -> "tab.next";
            case TabAction.Previous previous -> "tab.prev";
            case TabAction.Select(int number) -> "tab.select" + number;
        };
    }

    private static String suffix(Direction direction) {
        return switch (direction) {
            case LEFT -> "Left";
            case RIGHT -> "Right";
            case UP -> "Up";
            case DOWN -> "Down";
        };
    }

    private static List<KeyAction> ordered() {
        List<KeyAction> actions = new ArrayList<>();
        for (Orientation orientation : Orientation.values()) {
            actions.add(new LayoutAction.Split(orientation));
        }
        for (Direction direction : Direction.values()) {
            actions.add(new LayoutAction.Focus(direction));
        }
        for (Direction direction : Direction.values()) {
            actions.add(new LayoutAction.Resize(direction));
        }
        for (Direction direction : Direction.values()) {
            actions.add(new LayoutAction.Swap(direction));
        }
        actions.add(new LayoutAction.Zoom());
        actions.add(new LayoutAction.Close());
        actions.add(new KeyAction.PaneToNewTab());
        actions.add(new TabAction.New());
        actions.add(new TabAction.Next());
        actions.add(new TabAction.Previous());
        for (int number = 1; number <= TabAction.Select.MAX_NUMBER; number++) {
            actions.add(new TabAction.Select(number));
        }
        actions.add(new KeyAction.ToggleSidebar());
        actions.add(new KeyAction.SearchTree());
        actions.add(new KeyAction.ToggleToolkit());
        actions.add(new KeyAction.ToggleArtifacts());
        actions.add(new KeyAction.ToggleToolData());
        actions.add(new KeyAction.ToggleStatusBar());
        actions.add(new KeyAction.OpenFolder());
        actions.add(new KeyAction.ChooseShell());
        actions.add(new KeyAction.CommandPalette());
        actions.add(new KeyAction.FontBigger());
        actions.add(new KeyAction.FontSmaller());
        actions.add(new KeyAction.FontReset());
        actions.add(new KeyAction.OpenSettings());
        actions.add(new KeyAction.OpenSettingsFile());
        return List.copyOf(actions);
    }

    private static Map<String, KeyAction> table() {
        Map<String, KeyAction> table = new LinkedHashMap<>();
        for (KeyAction action : ALL) {
            put(table, action);
        }
        return Map.copyOf(table);
    }

    private static void put(Map<String, KeyAction> table, KeyAction action) {
        table.put(idOf(action), action);
    }
}
