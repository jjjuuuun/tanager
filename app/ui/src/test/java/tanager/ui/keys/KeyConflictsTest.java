package tanager.ui.keys;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.application.port.out.KeyConfig;

/** 설정 창 키 칸의 검사(#274): 이미 쓰는 키 · 예약 키면 저장하지 않고 그 칸에 알린다. */
class KeyConflictsTest {
    private static final int CTRL_SHIFT = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK;
    private static final Keymap DEFAULTS = Keymap.defaults();

    @Test
    @DisplayName("다른 동작이 이미 쓰는 키면 그 동작 id 와 함께 TakenBy")
    void takenByOtherAction() {
        // when
        KeyConflicts.Check check = KeyConflicts.check(DEFAULTS, "pane.splitRight", new Key(KeyEvent.VK_W, CTRL_SHIFT));

        // then
        assertThat(check).isEqualTo(new KeyConflicts.TakenBy("Ctrl+Shift+W", "pane.close"));
    }

    @Test
    @DisplayName("셸 · 터미널이 쓰는 키면 Reserved")
    void reserved() {
        assertThat(KeyConflicts.check(DEFAULTS, "pane.zoom", new Key(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK)))
                .isEqualTo(new KeyConflicts.Reserved("Ctrl+C"));
        assertThat(KeyConflicts.check(DEFAULTS, "pane.zoom", new Key(KeyEvent.VK_A, 0)))
                .isEqualTo(new KeyConflicts.Reserved("A"));
    }

    @Test
    @DisplayName("비어 있는 키 · 그 동작이 이미 쓰는 키는 받고, 설정에 쓸 원문을 준다")
    void accepted() {
        // when
        KeyConflicts.Check free = KeyConflicts.check(DEFAULTS, "pane.splitRight", new Key(KeyEvent.VK_D, CTRL_SHIFT));
        KeyConflicts.Check own = KeyConflicts.check(DEFAULTS, "pane.close", new Key(KeyEvent.VK_W, CTRL_SHIFT));

        // then
        assertThat(free).isEqualTo(new KeyConflicts.Accepted("ctrl shift D"));
        assertThat(own).isEqualTo(new KeyConflicts.Accepted("ctrl shift W"));
    }

    @Test
    @DisplayName("prefix 키와 같은 키도 이미 쓰는 키다. prefix 칸은 동작 키와 겹치면 안 된다")
    void prefix() {
        // given
        Keymap withPrefix = Keymap.resolve(DEFAULTS, new KeyConfig(Optional.of("ctrl B"), Map.of()))
                .keymap();

        // then
        assertThat(KeyConflicts.check(withPrefix, "pane.zoom", new Key(KeyEvent.VK_B, InputEvent.CTRL_DOWN_MASK)))
                .isEqualTo(new KeyConflicts.TakenBy("Ctrl+B", Keymap.PREFIX_ID));
        assertThat(KeyConflicts.check(withPrefix, Keymap.PREFIX_ID, new Key(KeyEvent.VK_E, CTRL_SHIFT)))
                .isEqualTo(new KeyConflicts.TakenBy("Ctrl+Shift+E", "sidebar.toggle"));
        assertThat(KeyConflicts.check(withPrefix, Keymap.PREFIX_ID, new Key(KeyEvent.VK_B, InputEvent.CTRL_DOWN_MASK)))
                .isEqualTo(new KeyConflicts.ShellKey("Ctrl+B", "ctrl B"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                // Claude Code(code.claude.com/docs/en/interactive-mode, 2026-12-02)
                "ctrl B",
                "ctrl G",
                "ctrl J",
                "ctrl N",
                "ctrl O",
                "ctrl P",
                "ctrl S",
                "ctrl T",
                "ctrl V",
                "ctrl X",
                "ctrl Y",
                "ctrl ENTER",
                "alt ENTER",
                "alt M",
                "alt O",
                "alt P",
                "alt T",
                "alt V",
                "ctrl shift MINUS",
                "ctrl BACK_SPACE",
                // readline · PSReadLine
                "ctrl F",
                "alt B",
                "alt D",
                "alt F",
                "alt Y",
                "alt LEFT",
                "alt RIGHT",
                "alt UP",
                "alt DOWN",
                "ctrl LEFT",
                "ctrl RIGHT",
                "ctrl shift LEFT",
                "ctrl shift RIGHT",
                "ctrl SPACE",
                "ctrl MINUS",
                "ctrl OPEN_BRACKET",
                "alt BACK_SPACE"
            })
    @DisplayName("셸 · Claude Code 가 쓰는 키는 받되 ShellKey 로 알린다(#329)")
    void shellKeysWarn(String raw) {
        Key key = Key.parse(raw).orElseThrow();

        assertThat(KeyConflicts.check(DEFAULTS, "pane.zoom", key))
                .isEqualTo(new KeyConflicts.ShellKey(key.text(), key.raw()));
    }

    @Test
    @DisplayName("기본 키는 하나도 셸 · Claude Code 가 쓰는 키가 아니다(#329) — 탭 고르기 Ctrl+1…9 는 사용자 결정으로 남겼다")
    void defaultsAreNotShellKeys() {
        for (Keymap.Binding binding : DEFAULTS.bindings()) {
            assertThat(KeyConflicts.check(DEFAULTS, ActionIds.idOf(binding.action()), binding.key()))
                    .as(binding.text())
                    .isInstanceOf(KeyConflicts.Accepted.class);
        }
    }

    @Test
    @DisplayName("Alt+Shift+= 처럼 키 코드가 여럿인 기본 키도 그 동작의 키로 본다")
    void sameNamedDefaults() {
        assertThat(KeyConflicts.check(
                        DEFAULTS,
                        "pane.close",
                        new Key(KeyEvent.VK_PLUS, InputEvent.ALT_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)))
                .isEqualTo(new KeyConflicts.TakenBy("Alt+Shift+=", "pane.splitRight"));
    }

    @Test
    @DisplayName("원문은 Key.parse 로 같은 키로 돌아온다")
    void rawRoundTrips() {
        for (Key key : new Key[] {
            new Key(KeyEvent.VK_EQUALS, InputEvent.ALT_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
            new Key(KeyEvent.VK_PAGE_UP, CTRL_SHIFT),
            new Key(KeyEvent.VK_F5, 0),
            new Key(KeyEvent.VK_COMMA, InputEvent.CTRL_DOWN_MASK)
        }) {
            assertThat(Key.parse(key.raw())).as(key.raw()).contains(key);
        }
    }

    @Test
    @DisplayName("수식키만 누른 것은 키가 아니다")
    void modifierOnly() {
        assertThat(KeyConflicts.isModifier(KeyEvent.VK_SHIFT)).isTrue();
        assertThat(KeyConflicts.isModifier(KeyEvent.VK_CONTROL)).isTrue();
        assertThat(KeyConflicts.isModifier(KeyEvent.VK_D)).isFalse();
    }
}
