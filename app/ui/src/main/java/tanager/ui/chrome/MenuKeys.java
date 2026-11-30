package tanager.ui.chrome;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.ui.keys.KeyInput;

/**
 * 메뉴 막대 키의 순수 상태 기계(#273, ADR-0006 개정 창 구성 A "메뉴 단어"). 불변이며 키 하나마다 {@link #on} 이 다음 상태와 할 일을 돌려준다.
 *
 * <ul>
 *   <li>Alt 를 <b>혼자</b> 눌렀다 떼면 첫 메뉴를 강조한다(메뉴 막대에 포커스). 뗀 키는 셸로 보내지 않는다.
 *   <li>Alt 를 누른 채 다른 키를 누르면(Alt+F · AltGr 글자) 그 키는 셸로 가고, Alt 를 떼도 메뉴는 열리지 않는다 — readline 단어 이동과
 *       겹치지 않게. 그래서 Swing 의 Alt+밑줄 글자 바인딩(setMnemonic)은 쓰지 않는다.
 *   <li>강조 중에는 밑줄 글자로 그 메뉴를 열고, ← → 로 옮기고, ↓ · Enter · Space 로 연다. Esc · Alt 는 강조를 지운다. 그 밖의 키는 강조를 지우고
 *       셸로 보낸다(실수로 Alt 를 눌러도 입력을 잃지 않게).
 *   <li>이 기계가 삼킨 누름의 글자(KEY_TYPED)도 삼킨다 — 메뉴를 연 F 의 'f' 가 셸로 새지 않게.
 * </ul>
 *
 * @param phase 지금 단계
 * @param highlighted 강조한 메뉴(강조 중일 때만 뜻이 있다)
 */
public record MenuKeys(Phase phase, int highlighted) {
    private static final int ALT = InputEvent.ALT_DOWN_MASK;
    // 혼자서는 아무것도 아닌 키 — 강조 중에 눌러도 강조를 지우지 않는다
    private static final Set<Integer> MODIFIER_KEYS = Set.of(
            KeyEvent.VK_SHIFT, KeyEvent.VK_CONTROL, KeyEvent.VK_META, KeyEvent.VK_WINDOWS, KeyEvent.VK_CAPS_LOCK);
    private static final MenuKeys IDLE = new MenuKeys(Phase.IDLE, 0);

    /** 단계. */
    public enum Phase {
        /** 아무 일도 없다. */
        IDLE,
        /** Alt 만 눌렀다 — 떼면 강조한다. */
        ALT_DOWN,
        /** Alt 를 누른 채 다른 키를 눌렀다 — 떼도 아무 일도 없다. */
        ALT_CHORD,
        /** 메뉴 막대를 강조했다. */
        ARMED,
        /** 삼킨 누름의 글자를 기다린다. */
        SWALLOW_TYPED
    }

    /** 메뉴 막대에 할 일. */
    public sealed interface Menu {
        /** {@code index} 메뉴를 강조한다(열지 않음). */
        record Highlight(int index) implements Menu {}

        /** {@code index} 메뉴를 연다. */
        record Open(int index) implements Menu {}

        /** 강조 · 열린 메뉴를 닫는다. */
        record Close() implements Menu {}
    }

    /**
     * 한 걸음.
     *
     * @param menu 메뉴 막대에 할 일. 없으면 비어 있다
     * @param consume 이 키를 셸로 보내지 않는다
     */
    public record Step(MenuKeys next, Optional<Menu> menu, boolean consume) {
        public Step {
            Objects.requireNonNull(next, "next");
            Objects.requireNonNull(menu, "menu");
        }
    }

    public MenuKeys {
        Objects.requireNonNull(phase, "phase");
    }

    /** 처음 상태. */
    public static MenuKeys idle() {
        return IDLE;
    }

    /** 메뉴 막대를 강조 중이다. */
    public boolean armed() {
        return phase == Phase.ARMED;
    }

    /** 밖에서 메뉴가 닫혔다(마우스 · Swing 의 Esc) — 처음으로. */
    public MenuKeys reset() {
        return IDLE;
    }

    /**
     * 키 하나의 판정.
     *
     * @param mnemonics 메뉴마다 밑줄 글자(메뉴 순서)
     */
    public Step on(KeyInput input, List<Character> mnemonics) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(mnemonics, "mnemonics");
        return switch (phase) {
            case IDLE -> idle(input);
            case ALT_DOWN -> altDown(input);
            case ALT_CHORD -> chord(input);
            case ARMED -> armed(input, mnemonics);
            case SWALLOW_TYPED -> swallowTyped(input);
        };
    }

    private Step idle(KeyInput input) {
        if (input instanceof KeyInput.Pressed(int keyCode, int modifiers)
                && keyCode == KeyEvent.VK_ALT
                && modifiers == ALT) {
            return pass(new MenuKeys(Phase.ALT_DOWN, 0));
        }
        return pass(IDLE);
    }

    private static Step altDown(KeyInput input) {
        return switch (input) {
            case KeyInput.Released(int keyCode)
            when keyCode == KeyEvent.VK_ALT ->
                new Step(new MenuKeys(Phase.ARMED, 0), Optional.of(new Menu.Highlight(0)), true);
            case KeyInput.Released released -> pass(new MenuKeys(Phase.ALT_DOWN, 0));
            case KeyInput.Pressed pressed -> pass(new MenuKeys(Phase.ALT_CHORD, 0));
            case KeyInput.Typed typed -> pass(new MenuKeys(Phase.ALT_DOWN, 0));
        };
    }

    private static Step chord(KeyInput input) {
        if (input instanceof KeyInput.Released(int keyCode) && keyCode == KeyEvent.VK_ALT) {
            return pass(IDLE);
        }
        return pass(new MenuKeys(Phase.ALT_CHORD, 0));
    }

    private Step armed(KeyInput input, List<Character> mnemonics) {
        return switch (input) {
            case KeyInput.Pressed(int keyCode, int modifiers) -> armedPress(keyCode, modifiers, mnemonics);
            case KeyInput.Typed typed -> new Step(this, Optional.empty(), true);
            case KeyInput.Released released -> pass(this);
        };
    }

    private Step armedPress(int keyCode, int modifiers, List<Character> mnemonics) {
        int count = Math.max(1, mnemonics.size());
        if (keyCode == KeyEvent.VK_ALT) {
            return new Step(IDLE, Optional.of(new Menu.Close()), false);
        }
        if (MODIFIER_KEYS.contains(keyCode)) {
            return pass(this);
        }
        switch (keyCode) {
            case KeyEvent.VK_LEFT -> {
                return highlight(Math.floorMod(highlighted - 1, count));
            }
            case KeyEvent.VK_RIGHT -> {
                return highlight(Math.floorMod(highlighted + 1, count));
            }
            case KeyEvent.VK_DOWN, KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> {
                return swallowing(new Menu.Open(highlighted));
            }
            case KeyEvent.VK_ESCAPE -> {
                return swallowing(new Menu.Close());
            }
            default -> {}
        }
        if ((modifiers & ~InputEvent.SHIFT_DOWN_MASK) == 0) {
            for (int i = 0; i < mnemonics.size(); i++) {
                if (KeyEvent.getExtendedKeyCodeForChar(mnemonics.get(i)) == keyCode) {
                    return swallowing(new Menu.Open(i));
                }
            }
        }
        return new Step(IDLE, Optional.of(new Menu.Close()), false);
    }

    private Step highlight(int index) {
        return new Step(new MenuKeys(Phase.ARMED, index), Optional.of(new Menu.Highlight(index)), true);
    }

    private static Step swallowing(Menu menu) {
        return new Step(new MenuKeys(Phase.SWALLOW_TYPED, 0), Optional.of(menu), true);
    }

    // 글자를 만들지 않는 키를 눌렀으면 다음 누름은 평소대로 본다
    private static Step swallowTyped(KeyInput input) {
        return switch (input) {
            case KeyInput.Typed typed -> new Step(IDLE, Optional.empty(), true);
            case KeyInput.Released released -> pass(IDLE);
            case KeyInput.Pressed pressed -> IDLE.idle(pressed);
        };
    }

    private static Step pass(MenuKeys next) {
        return new Step(next, Optional.empty(), false);
    }
}
