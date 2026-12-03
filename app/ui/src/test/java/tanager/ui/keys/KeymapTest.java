package tanager.ui.keys;

import static java.awt.event.InputEvent.ALT_DOWN_MASK;
import static java.awt.event.InputEvent.ALT_GRAPH_DOWN_MASK;
import static java.awt.event.InputEvent.BUTTON1_DOWN_MASK;
import static java.awt.event.InputEvent.CTRL_DOWN_MASK;
import static java.awt.event.InputEvent.META_DOWN_MASK;
import static java.awt.event.InputEvent.SHIFT_DOWN_MASK;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.event.KeyEvent;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tanager.domain.layout.Direction;
import tanager.domain.layout.Orientation;

class KeymapTest {
    private static final int ALT_SHIFT = ALT_DOWN_MASK | SHIFT_DOWN_MASK;
    private static final int CTRL_SHIFT = CTRL_DOWN_MASK | SHIFT_DOWN_MASK;
    private static final int CTRL_ALT = CTRL_DOWN_MASK | ALT_DOWN_MASK;

    static Stream<Arguments> table() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_EQUALS, ALT_SHIFT, new LayoutAction.Split(Orientation.ROW)),
                Arguments.of(KeyEvent.VK_PLUS, ALT_SHIFT, new LayoutAction.Split(Orientation.ROW)),
                Arguments.of(KeyEvent.VK_ADD, ALT_SHIFT, new LayoutAction.Split(Orientation.ROW)),
                Arguments.of(KeyEvent.VK_MINUS, ALT_SHIFT, new LayoutAction.Split(Orientation.COLUMN)),
                Arguments.of(KeyEvent.VK_SUBTRACT, ALT_SHIFT, new LayoutAction.Split(Orientation.COLUMN)),
                Arguments.of(KeyEvent.VK_LEFT, CTRL_ALT, new LayoutAction.Focus(Direction.LEFT)),
                Arguments.of(KeyEvent.VK_RIGHT, CTRL_ALT, new LayoutAction.Focus(Direction.RIGHT)),
                Arguments.of(KeyEvent.VK_UP, CTRL_ALT, new LayoutAction.Focus(Direction.UP)),
                Arguments.of(KeyEvent.VK_DOWN, CTRL_ALT, new LayoutAction.Focus(Direction.DOWN)),
                Arguments.of(KeyEvent.VK_LEFT, ALT_SHIFT, new LayoutAction.Resize(Direction.LEFT)),
                Arguments.of(KeyEvent.VK_RIGHT, ALT_SHIFT, new LayoutAction.Resize(Direction.RIGHT)),
                Arguments.of(KeyEvent.VK_UP, ALT_SHIFT, new LayoutAction.Resize(Direction.UP)),
                Arguments.of(KeyEvent.VK_DOWN, ALT_SHIFT, new LayoutAction.Resize(Direction.DOWN)),
                Arguments.of(KeyEvent.VK_Z, CTRL_SHIFT, new LayoutAction.Zoom()),
                Arguments.of(KeyEvent.VK_W, CTRL_SHIFT, new LayoutAction.Close()),
                Arguments.of(KeyEvent.VK_LEFT, CTRL_ALT | SHIFT_DOWN_MASK, new LayoutAction.Swap(Direction.LEFT)),
                Arguments.of(KeyEvent.VK_RIGHT, CTRL_ALT | SHIFT_DOWN_MASK, new LayoutAction.Swap(Direction.RIGHT)));
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @MethodSource("table")
    @DisplayName("표의 키는 그 동작이다(SDD §8.2)")
    void tableKeys(int keyCode, int modifiers, LayoutAction expected) {
        // when
        Optional<KeyAction> action = Keymap.defaults().actionFor(keyCode, modifiers);

        // then
        assertThat(action).contains(expected);
    }

    @Test
    @DisplayName("마우스 버튼을 누른 채여도 키보드 수식키만 본다")
    void mouseButtonsIgnored() {
        // when
        Optional<KeyAction> action = Keymap.defaults().actionFor(KeyEvent.VK_LEFT, CTRL_ALT | BUTTON1_DOWN_MASK);

        // then
        assertThat(action).contains(new LayoutAction.Focus(Direction.LEFT));
    }

    static Stream<Arguments> notOurs() {
        return Stream.of(
                // 셸로 가야 하는 키
                Arguments.of(KeyEvent.VK_B, ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_F, ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_LEFT, 0),
                Arguments.of(KeyEvent.VK_LEFT, CTRL_DOWN_MASK),
                Arguments.of(KeyEvent.VK_LEFT, SHIFT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_EQUALS, 0),
                Arguments.of(KeyEvent.VK_EQUALS, ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_MINUS, SHIFT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_Z, CTRL_DOWN_MASK),
                Arguments.of(KeyEvent.VK_W, CTRL_DOWN_MASK),
                Arguments.of(KeyEvent.VK_UP, CTRL_SHIFT),
                Arguments.of(KeyEvent.VK_DOWN, CTRL_SHIFT),
                // #329: 셸 · Claude Code 가 쓰는 키 — 예전 기본 키
                Arguments.of(KeyEvent.VK_LEFT, ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_RIGHT, ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_UP, ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_DOWN, ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_LEFT, CTRL_SHIFT),
                Arguments.of(KeyEvent.VK_RIGHT, CTRL_SHIFT),
                Arguments.of(KeyEvent.VK_EQUALS, CTRL_DOWN_MASK),
                Arguments.of(KeyEvent.VK_MINUS, CTRL_DOWN_MASK),
                Arguments.of(KeyEvent.VK_MINUS, CTRL_SHIFT),
                Arguments.of(KeyEvent.VK_0, CTRL_DOWN_MASK),
                // AltGr(Windows 는 Ctrl+Alt+AltGr 로 온다) — 다른 자판의 글자 입력이다
                Arguments.of(KeyEvent.VK_0, CTRL_ALT | ALT_GRAPH_DOWN_MASK),
                Arguments.of(KeyEvent.VK_EQUALS, CTRL_ALT | ALT_GRAPH_DOWN_MASK),
                Arguments.of(KeyEvent.VK_LEFT, CTRL_ALT | ALT_GRAPH_DOWN_MASK),
                Arguments.of(KeyEvent.VK_EQUALS, CTRL_ALT | SHIFT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_LEFT, ALT_GRAPH_DOWN_MASK),
                Arguments.of(KeyEvent.VK_MINUS, ALT_GRAPH_DOWN_MASK | SHIFT_DOWN_MASK),
                // 수식키가 더 붙으면 다른 키다
                Arguments.of(KeyEvent.VK_Z, CTRL_SHIFT | ALT_DOWN_MASK),
                Arguments.of(KeyEvent.VK_LEFT, CTRL_ALT | META_DOWN_MASK));
    }

    @ParameterizedTest(name = "[{index}] key={0} mods={1}")
    @MethodSource("notOurs")
    @DisplayName("표에 없는 키는 비어 셸로 간다")
    void otherKeysAreEmpty(int keyCode, int modifiers) {
        // when
        Optional<KeyAction> action = Keymap.defaults().actionFor(keyCode, modifiers);

        // then
        assertThat(action).isEmpty();
    }

    static Stream<Arguments> labels() {
        return Stream.of(
                Arguments.of(new LayoutAction.Split(Orientation.ROW), "Alt+Shift+="),
                Arguments.of(new LayoutAction.Split(Orientation.COLUMN), "Alt+Shift+-"),
                Arguments.of(new LayoutAction.Focus(Direction.LEFT), "Ctrl+Alt+←"),
                Arguments.of(new LayoutAction.Focus(Direction.UP), "Ctrl+Alt+↑"),
                Arguments.of(new LayoutAction.Resize(Direction.DOWN), "Alt+Shift+↓"),
                Arguments.of(new LayoutAction.Zoom(), "Ctrl+Shift+Z"),
                Arguments.of(new LayoutAction.Close(), "Ctrl+Shift+W"),
                Arguments.of(new LayoutAction.Swap(Direction.RIGHT), "Ctrl+Alt+Shift+→"));
    }

    @ParameterizedTest(name = "[{index}] {1}")
    @MethodSource("labels")
    @DisplayName("툴팁에 보일 키 이름")
    void keyLabel(LayoutAction action, String expected) {
        // when
        Optional<String> label = Keymap.defaults().keyOf(action);

        // then
        assertThat(label).contains(expected);
    }

    @Test
    @DisplayName("키가 없는 동작(위아래 교환)은 키 이름이 비어 있다")
    void noKeyForVerticalSwap() {
        // when
        Optional<String> label = Keymap.defaults().keyOf(new LayoutAction.Swap(Direction.UP));

        // then
        assertThat(label).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("labels")
    @DisplayName("키 이름이 있는 동작은 그 키로 돌아온다(표와 이름이 어긋나지 않게)")
    void bindingRoundTrip(LayoutAction action, String label) {
        // given
        Keymap.Binding binding = Keymap.defaults().bindingOf(action).orElseThrow();

        // when
        Optional<KeyAction> back = Keymap.defaults().actionFor(binding.keyCode(), binding.modifiers());

        // then
        assertThat(back).contains(action);
        assertThat(binding.text()).isEqualTo(label);
    }

    static Stream<Arguments> tabKeys() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_T, CTRL_SHIFT, new TabAction.New(), "Ctrl+Shift+T"),
                Arguments.of(KeyEvent.VK_TAB, CTRL_DOWN_MASK, new TabAction.Next(), "Ctrl+Tab"),
                Arguments.of(KeyEvent.VK_TAB, CTRL_SHIFT, new TabAction.Previous(), "Ctrl+Shift+Tab"),
                Arguments.of(KeyEvent.VK_1, CTRL_DOWN_MASK, new TabAction.Select(1), "Ctrl+1"),
                Arguments.of(KeyEvent.VK_5, CTRL_DOWN_MASK, new TabAction.Select(5), "Ctrl+5"),
                Arguments.of(KeyEvent.VK_9, CTRL_DOWN_MASK, new TabAction.Select(9), "Ctrl+9"));
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @MethodSource("tabKeys")
    @DisplayName("탭 키(#181, SDD §8.2): Ctrl+Shift+T 새 탭 · Ctrl+Tab 다음 · Ctrl+Shift+Tab 이전 · Ctrl+1…9 번호")
    void tabKeys(int keyCode, int modifiers, TabAction action, String label) {
        // then
        assertThat(Keymap.defaults().actionFor(keyCode, modifiers)).contains(action);
        assertThat(Keymap.defaults().keyOf(action)).contains(label);
    }

    @Test
    @DisplayName("열 번째 탭(tab.select10)에는 기본 키가 없다 — prefix 0 으로만 간다. Ctrl+0 은 셸로 간다(#329)")
    void noDefaultForTenth() {
        // then
        assertThat(Keymap.defaults().actionFor(KeyEvent.VK_0, CTRL_DOWN_MASK)).isEmpty();
        assertThat(Keymap.defaults().keyOf(new TabAction.Select(10))).isEmpty();
    }

    static Stream<Arguments> chromeKeys() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_O, CTRL_SHIFT, new KeyAction.OpenFolder(), "Ctrl+Shift+O"),
                Arguments.of(KeyEvent.VK_EQUALS, CTRL_ALT, new KeyAction.FontBigger(), "Ctrl+Alt+="),
                Arguments.of(KeyEvent.VK_PLUS, CTRL_ALT, new KeyAction.FontBigger(), "Ctrl+Alt+="),
                Arguments.of(KeyEvent.VK_ADD, CTRL_ALT, new KeyAction.FontBigger(), "Ctrl+Alt+="),
                Arguments.of(KeyEvent.VK_MINUS, CTRL_ALT, new KeyAction.FontSmaller(), "Ctrl+Alt+-"),
                Arguments.of(KeyEvent.VK_SUBTRACT, CTRL_ALT, new KeyAction.FontSmaller(), "Ctrl+Alt+-"),
                Arguments.of(KeyEvent.VK_0, CTRL_ALT, new KeyAction.FontReset(), "Ctrl+Alt+0"),
                Arguments.of(KeyEvent.VK_NUMPAD0, CTRL_ALT, new KeyAction.FontReset(), "Ctrl+Alt+0"),
                Arguments.of(KeyEvent.VK_P, CTRL_SHIFT, new KeyAction.CommandPalette(), "Ctrl+Shift+P"));
    }

    @ParameterizedTest(name = "{3}")
    @MethodSource("chromeKeys")
    @DisplayName("창 구성 A 의 키(#273, SDD §8.2): 폴더에서 열기 Ctrl+Shift+O · 글자 Ctrl+Alt+= / - / 0 · 명령 팔레트 Ctrl+Shift+P")
    void chromeKeyBindings(int keyCode, int modifiers, KeyAction action, String label) {
        // then
        assertThat(Keymap.defaults().actionFor(keyCode, modifiers)).contains(action);
        assertThat(Keymap.defaults().keyOf(action)).contains(label);
    }

    @Test
    @DisplayName("설정 파일 열기(JSON) · 상태줄 켜고 끄기(#273) · 이 창을 새 탭으로(#332)에는 기본 키가 없다 — Ctrl+O 는 셸(nano · readline)에 남긴다")
    void noDefaultKeyForJsonAndStatusBar() {
        // then
        assertThat(Keymap.defaults().keyOf(new KeyAction.OpenSettingsFile())).isEmpty();
        assertThat(Keymap.defaults().keyOf(new KeyAction.ToggleStatusBar())).isEmpty();
        assertThat(Keymap.defaults().keyOf(new KeyAction.PaneToNewTab())).isEmpty();
        assertThat(Keymap.defaults().actionFor(KeyEvent.VK_O, CTRL_DOWN_MASK)).isEmpty();
    }

    @Test
    @DisplayName("탭 키도 재정의할 수 있다(config keys.bindings 의 tab.*)")
    void tabKeysOverridable() {
        // when
        Keymap keymap = Keymap.resolve(
                        Keymap.defaults(),
                        new tanager.application.port.out.KeyConfig(
                                Optional.empty(), java.util.Map.of("tab.new", "alt shift T")))
                .keymap();

        // then
        assertThat(keymap.actionFor(KeyEvent.VK_T, ALT_SHIFT)).contains(new TabAction.New());
        assertThat(keymap.actionFor(KeyEvent.VK_T, CTRL_SHIFT)).isEmpty();
    }

    @Test
    @DisplayName("셸 골라 열기(#270)의 기본 키는 Ctrl+Shift+Space 다 — Ctrl+Shift+T 는 그대로 기본 셸의 새 탭")
    void chooseShellKey() {
        // then
        assertThat(Keymap.defaults().actionFor(KeyEvent.VK_SPACE, CTRL_SHIFT)).contains(new KeyAction.ChooseShell());
        assertThat(Keymap.defaults().keyOf(new KeyAction.ChooseShell())).contains("Ctrl+Shift+Space");
        assertThat(Keymap.defaults().actionFor(KeyEvent.VK_T, CTRL_SHIFT)).contains(new TabAction.New());
    }
}
