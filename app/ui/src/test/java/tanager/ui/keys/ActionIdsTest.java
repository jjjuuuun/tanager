package tanager.ui.keys;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.domain.layout.Direction;
import tanager.domain.layout.Orientation;

class ActionIdsTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "pane.splitRight",
                "pane.splitDown",
                "pane.focusLeft",
                "pane.focusRight",
                "pane.focusUp",
                "pane.focusDown",
                "pane.resizeLeft",
                "pane.resizeRight",
                "pane.resizeUp",
                "pane.resizeDown",
                "pane.zoom",
                "pane.close",
                "pane.swapLeft",
                "pane.swapRight",
                "sidebar.toggle",
                "tree.search",
                "settings.open"
            })
    @DisplayName("SDD §8.2 의 동작 id 는 동작으로 읽히고 같은 id 로 돌아온다")
    void roundTrip(String id) {
        // when
        Optional<KeyAction> action = ActionIds.actionOf(id);

        // then
        assertThat(action).isPresent();
        assertThat(ActionIds.idOf(action.get())).isEqualTo(id);
    }

    @Test
    @DisplayName("id 는 동작과 하나씩 맞는다")
    void mapping() {
        // then
        assertThat(ActionIds.actionOf("pane.splitRight")).contains(new LayoutAction.Split(Orientation.ROW));
        assertThat(ActionIds.actionOf("pane.resizeUp")).contains(new LayoutAction.Resize(Direction.UP));
        assertThat(ActionIds.actionOf("pane.swapLeft")).contains(new LayoutAction.Swap(Direction.LEFT));
        assertThat(ActionIds.actionOf("sidebar.toggle")).contains(new KeyAction.ToggleSidebar());
        assertThat(ActionIds.actionOf("tree.search")).contains(new KeyAction.SearchTree());
        assertThat(ActionIds.actionOf("settings.open")).contains(new KeyAction.OpenSettings());
        assertThat(ActionIds.actionOf("toolkit.toggle")).contains(new KeyAction.ToggleToolkit());
        assertThat(ActionIds.actionOf("artifacts.toggle")).contains(new KeyAction.ToggleArtifacts());
        assertThat(ActionIds.actionOf("toolData.toggle")).contains(new KeyAction.ToggleToolData());
        assertThat(Keymap.defaults().keyOf(new KeyAction.ToggleToolData())).isEmpty();
        assertThat(Keymap.defaults().keyOf(new KeyAction.ToggleArtifacts())).isEmpty();
    }

    @Test
    @DisplayName("창 구성 A 의 동작 id(#273): folder.open · settings.openJson · font.bigger · font.smaller · font.reset ·"
            + " palette.open · statusBar.toggle")
    void chromeIds() {
        // given
        java.util.Map<String, KeyAction> expected = java.util.Map.of(
                "folder.open", new KeyAction.OpenFolder(),
                "settings.openJson", new KeyAction.OpenSettingsFile(),
                "font.bigger", new KeyAction.FontBigger(),
                "font.smaller", new KeyAction.FontSmaller(),
                "font.reset", new KeyAction.FontReset(),
                "palette.open", new KeyAction.CommandPalette(),
                "statusBar.toggle", new KeyAction.ToggleStatusBar());

        // then
        expected.forEach((id, action) -> {
            assertThat(ActionIds.actionOf(id)).contains(action);
            assertThat(ActionIds.idOf(action)).isEqualTo(id);
        });
    }

    @Test
    @DisplayName("모르는 id 는 비어 있다(대소문자도 정확히 맞아야 한다)")
    void unknown() {
        // then
        assertThat(ActionIds.actionOf("pane.explode")).isEmpty();
        assertThat(ActionIds.actionOf("Pane.Zoom")).isEmpty();
    }

    @Test
    @DisplayName("탭 동작 id(#181): tab.new · tab.next · tab.prev · tab.select1…9, 그리고 prefix 0 의 tab.select10")
    void tabIds() {
        // then
        assertThat(ActionIds.actionOf("tab.new")).contains(new TabAction.New());
        assertThat(ActionIds.actionOf("tab.next")).contains(new TabAction.Next());
        assertThat(ActionIds.actionOf("tab.prev")).contains(new TabAction.Previous());
        for (int number = 1; number <= 10; number++) {
            assertThat(ActionIds.actionOf("tab.select" + number)).contains(new TabAction.Select(number));
            assertThat(ActionIds.idOf(new TabAction.Select(number))).isEqualTo("tab.select" + number);
        }
        assertThat(ActionIds.actionOf("tab.select0")).isEmpty();
        assertThat(ActionIds.actionOf("tab.select11")).isEmpty();
    }

    @Test
    @DisplayName("이 창을 새 탭으로 id(#332): pane.toNewTab — 설정 › 키에서 고를 수 있게 동작 목록에 있다")
    void paneToNewTabId() {
        // then
        assertThat(ActionIds.actionOf("pane.toNewTab")).contains(new KeyAction.PaneToNewTab());
        assertThat(ActionIds.idOf(new KeyAction.PaneToNewTab())).isEqualTo("pane.toNewTab");
        assertThat(ActionIds.all()).contains(new KeyAction.PaneToNewTab());
    }

    @Test
    @DisplayName("셸 골라 열기 id(#270): shell.choose")
    void chooseShellId() {
        // then
        assertThat(ActionIds.actionOf("shell.choose")).contains(new KeyAction.ChooseShell());
        assertThat(ActionIds.idOf(new KeyAction.ChooseShell())).isEqualTo("shell.choose");
    }
}
