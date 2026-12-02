package tanager.ui.terminal;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * 셸 출력에서 키 전달 방식을 켜고 끄는 시퀀스를 찾아 {@link KeyProtocol} 을 바꾼다(#329). JediTerm 3.76 은 이 시퀀스를 모두 무시하므로 같은
 * 글자를 옆에서 본다. 에뮬레이터가 한 글자씩 읽는 순간에 보므로 답({@code CSI ? flags u})도 JediTerm 의 다른 답과 차례가 맞는다.
 *
 * <p>프로그램이 끄지 않고 죽으면 셸이 이상한 글자를 받는다. 그래서 셸이 프롬프트마다 내는 cwd 알림(OSC 7 · OSC 9;9, ADR-0003)에서 kitty
 * 플래그를 끈다. {@link #accept} 는 에뮬레이터 스레드에서만, {@link #protocol()} 은 어디서나 부른다.
 */
final class KeyProtocolTracker {
    private static final char ESC = '\u001b';
    private static final char BEL = '\u0007';
    // 보는 시퀀스는 모두 짧다. 넘는 것은 우리 것이 아니다
    private static final int MAX_BODY = 32;
    // 매개변수 상한. 넘친 숫자로 예외를 내지 않는다
    private static final int MAX_PARAMETER = 1_000_000;

    private enum State {
        TEXT,
        ESCAPE,
        CSI,
        OSC,
        /** DCS · SOS · PM · APC 의 글자열. ST 까지 건너뛴다. */
        STRING
    }

    private final Consumer<String> reply;
    private final StringBuilder body = new StringBuilder();
    private State state = State.TEXT;
    private volatile KeyProtocol protocol = KeyProtocol.OFF;

    /** @param reply 안쪽 프로그램에 보낼 답. 에뮬레이터 스레드에서 부른다 */
    KeyProtocolTracker(Consumer<String> reply) {
        this.reply = Objects.requireNonNull(reply, "reply");
    }

    /** 지금 켜진 방식. */
    KeyProtocol protocol() {
        return protocol;
    }

    /** 에뮬레이터가 읽은 글자 하나. */
    void accept(char c) {
        if (c == ESC) {
            // 글자열 안이면 ST(ESC \)의 앞 글자이고, 다른 곳이면 앞 시퀀스를 버리고 새로 시작한다
            if (state == State.OSC) {
                finishOsc();
            }
            enter(State.ESCAPE);
            return;
        }
        switch (state) {
            case TEXT, STRING -> {}
            case ESCAPE -> afterEscape(c);
            case CSI -> {
                if (c >= '@' && c <= '~') {
                    control(c);
                    enter(State.TEXT);
                } else {
                    append(c);
                }
            }
            case OSC -> {
                if (c == BEL) {
                    finishOsc();
                    enter(State.TEXT);
                } else {
                    append(c);
                }
            }
        }
    }

    private void afterEscape(char c) {
        switch (c) {
            case '[' -> enter(State.CSI);
            case ']' -> enter(State.OSC);
            case 'P', 'X', '^', '_' -> enter(State.STRING);
            case 'c' -> {
                // RIS — 터미널 초기화
                protocol = protocol.reset();
                enter(State.TEXT);
            }
            default -> enter(State.TEXT);
        }
    }

    private void enter(State next) {
        state = next;
        body.setLength(0);
    }

    private void append(char c) {
        if (body.length() <= MAX_BODY) {
            body.append(c);
        }
    }

    private void control(char last) {
        if (body.isEmpty() || body.length() > MAX_BODY) {
            return;
        }
        char mark = body.charAt(0);
        String parameters = body.substring(1);
        switch (last) {
            case 'u' -> keyboard(mark, parameters);
            case 'h', 'l' -> {
                if (mark == '?') {
                    privateModes(parameters, last == 'h');
                }
            }
            case 'p' -> {
                // DECSTR — 부드러운 초기화
                if (mark == '!') {
                    protocol = protocol.reset();
                }
            }
            default -> {}
        }
    }

    private void keyboard(char mark, String parameters) {
        switch (mark) {
            case '?' -> reply.accept("\u001b[?" + protocol.kittyFlags() + "u");
            case '>' -> protocol = protocol.push(parameter(parameters, 0, 0));
            case '<' -> protocol = protocol.pop(parameter(parameters, 0, 1));
            case '=' -> protocol = protocol.set(parameter(parameters, 0, 0), parameter(parameters, 1, 1));
            // 수식 글자가 없는 CSI u 는 커서 되돌리기다
            default -> {}
        }
    }

    private void privateModes(String parameters, boolean on) {
        for (String mode : parameters.split(";")) {
            switch (mode) {
                case "47", "1047", "1049" -> protocol = protocol.alternateScreen(on);
                case "9001" -> protocol = protocol.win32Input(on);
                default -> {}
            }
        }
    }

    private void finishOsc() {
        if (body.indexOf("7;") == 0 || body.indexOf("9;9;") == 0) {
            protocol = protocol.reset();
        }
    }

    private static int parameter(String parameters, int index, int missing) {
        String[] values = parameters.split(";", -1);
        if (index >= values.length || values[index].isEmpty()) {
            return missing;
        }
        int value = 0;
        for (char c : values[index].toCharArray()) {
            if (c < '0' || c > '9') {
                return missing;
            }
            value = Math.min(MAX_PARAMETER, value * 10 + (c - '0'));
        }
        return value;
    }
}
