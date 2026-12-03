package tanager.ui.keys;

import java.awt.event.KeyEvent;
import java.util.Objects;

/**
 * 설정 창 키 칸의 검사(#274, ADR-0006 개정 설정 창 S1 — "키 바로 가기는 충돌하면 저장하지 않고 그 칸에 경고"). 설정 파일을 고칠 때의 규칙(재정의가 기본
 * 키를 가져가면 맞바꾼다, SDD §8.2)보다 엄격하다 — 칸에서 누른 키가 지금 키 표의 다른 동작 · prefix 키와 같으면 받지 않는다. 맞바꾸려면 한쪽을 먼저
 * 비운다.
 */
public final class KeyConflicts {
    private KeyConflicts() {}

    /** 검사 결과. */
    public sealed interface Check {}

    /** 쓸 수 있다. {@code raw} 는 설정에 쓸 원문. */
    public record Accepted(String raw) implements Check {
        public Accepted {
            Objects.requireNonNull(raw, "raw");
        }
    }

    /** 쓸 수 있지만 셸 · Claude Code 가 쓰는 키라 알린다(#329). {@code key} 는 그 키의 이름, {@code raw} 는 설정에 쓸 원문. */
    public record ShellKey(String key, String raw) implements Check {
        public ShellKey {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(raw, "raw");
        }
    }

    /** 셸 · 에디터 · 터미널이 쓰는 키다(SDD §8.2 예약 키). */
    public record Reserved(String key) implements Check {
        public Reserved {
            Objects.requireNonNull(key, "key");
        }
    }

    /** {@code by}(동작 id 또는 {@code keys.prefix})가 이미 쓰는 키다. {@code key} 는 그 키의 이름. */
    public record TakenBy(String key, String by) implements Check {
        public TakenBy {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(by, "by");
        }
    }

    /**
     * {@code actionId}(동작 id, prefix 칸은 {@link Keymap#PREFIX_ID})의 칸에 {@code candidate} 를 넣어도 되는가. 그 동작이 이미 쓰는 키는 받는다.
     */
    public static Check check(Keymap current, String actionId, Key candidate) {
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(actionId, "actionId");
        Objects.requireNonNull(candidate, "candidate");
        if (ReservedKeys.reserved(candidate)) {
            return new Reserved(candidate.text());
        }
        boolean prefixField = actionId.equals(Keymap.PREFIX_ID);
        for (Keymap.Binding binding : current.bindings()) {
            String owner = ActionIds.idOf(binding.action());
            if (binding.key().equals(candidate) && (prefixField || !owner.equals(actionId))) {
                return new TakenBy(binding.text(), owner);
            }
        }
        if (!prefixField && current.prefix().filter(candidate::equals).isPresent()) {
            return new TakenBy(candidate.text(), Keymap.PREFIX_ID);
        }
        return ReservedKeys.shellKey(candidate)
                ? new ShellKey(candidate.text(), candidate.raw())
                : new Accepted(candidate.raw());
    }

    /** 수식키만 누른 것인가 — 키 칸은 다음 키를 기다린다. */
    public static boolean isModifier(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.VK_SHIFT,
                    KeyEvent.VK_CONTROL,
                    KeyEvent.VK_ALT,
                    KeyEvent.VK_ALT_GRAPH,
                    KeyEvent.VK_META,
                    KeyEvent.VK_WINDOWS,
                    KeyEvent.VK_CAPS_LOCK -> true;
            default -> false;
        };
    }
}
