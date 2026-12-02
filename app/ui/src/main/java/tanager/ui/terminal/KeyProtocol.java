package tanager.ui.terminal;

import java.util.ArrayList;
import java.util.List;

/**
 * 안쪽 프로그램이 켠 키 전달 방식(#329). 불변이며 켜고 끄는 연산은 새 값을 돌려준다.
 *
 * <p>kitty 키보드 프로토콜은 화면(주 · 대체)마다 플래그를 쌓는다. 구현한 것은 {@link #DISAMBIGUATE} 뿐이라 나머지 플래그는 받지도 답하지도
 * 않는다 — 켰다고 답하고 절반만 보내면 프로그램이 키를 잘못 읽는다.
 *
 * @param main 주 화면에 쌓인 플래그
 * @param alternate 대체 화면에 쌓인 플래그
 * @param onAlternate 지금 대체 화면이다
 * @param win32Input ConPTY 가 win32-input-mode({@code CSI ? 9001 h})를 켰다
 */
record KeyProtocol(List<Integer> main, List<Integer> alternate, boolean onAlternate, boolean win32Input) {
    /** kitty 플래그 1: 글자를 만들지 않는 키를 겹치지 않는 시퀀스로 보낸다. */
    static final int DISAMBIGUATE = 1;

    static final KeyProtocol OFF = new KeyProtocol(List.of(), List.of(), false, false);

    private static final int IMPLEMENTED = DISAMBIGUATE;
    // 프로그램이 끝없이 쌓아도 메모리를 지킨다. 넘치면 오래된 것부터 버린다(프로토콜이 정한 동작)
    private static final int MAX_DEPTH = 16;

    KeyProtocol {
        main = List.copyOf(main);
        alternate = List.copyOf(alternate);
    }

    /** 지금 화면에 켜진 kitty 플래그. 0 이면 꺼짐. */
    int kittyFlags() {
        List<Integer> stack = stack();
        return stack.isEmpty() ? 0 : stack.getLast();
    }

    boolean disambiguate() {
        return (kittyFlags() & DISAMBIGUATE) != 0;
    }

    /** {@code CSI > flags u}. */
    KeyProtocol push(int flags) {
        List<Integer> next = new ArrayList<>(stack());
        if (next.size() == MAX_DEPTH) {
            next.removeFirst();
        }
        next.add(flags & IMPLEMENTED);
        return with(next);
    }

    /** {@code CSI < count u}. 쌓인 것보다 많으면 모두 걷는다. */
    KeyProtocol pop(int count) {
        List<Integer> stack = stack();
        return with(stack.subList(0, Math.max(0, stack.size() - count)));
    }

    /** {@code CSI = flags ; mode u}: 1 은 바꾸고 2 는 더하고 3 은 뺀다. 그 밖의 mode 는 무시한다. */
    KeyProtocol set(int flags, int mode) {
        int known = flags & IMPLEMENTED;
        int next = switch (mode) {
            case 1 -> known;
            case 2 -> kittyFlags() | known;
            case 3 -> kittyFlags() & ~known;
            default -> kittyFlags();
        };
        List<Integer> stack = new ArrayList<>(stack());
        if (!stack.isEmpty()) {
            stack.removeLast();
        }
        stack.add(next);
        return with(stack);
    }

    /** 화면을 바꾼다. 대체 화면의 플래그는 들어가고 나올 때마다 비운다 — 죽은 프로그램의 것을 다음 프로그램이 물려받지 않게. */
    KeyProtocol alternateScreen(boolean on) {
        return on == onAlternate ? this : new KeyProtocol(main, List.of(), on, win32Input);
    }

    /** kitty 플래그를 모두 끈다. win32-input-mode 는 안쪽 프로그램이 아니라 ConPTY 가 켜고 끄므로 남긴다. */
    KeyProtocol reset() {
        return new KeyProtocol(List.of(), List.of(), onAlternate, win32Input);
    }

    KeyProtocol win32Input(boolean on) {
        return new KeyProtocol(main, alternate, onAlternate, on);
    }

    private List<Integer> stack() {
        return onAlternate ? alternate : main;
    }

    private KeyProtocol with(List<Integer> stack) {
        return onAlternate
                ? new KeyProtocol(main, stack, true, win32Input)
                : new KeyProtocol(stack, alternate, false, win32Input);
    }
}
