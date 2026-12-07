package tanager.domain.session;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 터미널 출력 바이트에서 창 제목(OSC 0 · OSC 2)과 벨(BEL)을 뽑는 스트리밍 스캐너(#375). 시퀀스가 조각 경계에서 잘려도 {@link Scan#next()} 가
 * 이어 받는다. {@link OscScanner} 가 cwd 만 보는 것과 같은 틀이다(ADR-0015).
 *
 * <ul>
 *   <li>OSC 의 종료자로 쓰인 BEL 은 벨이 아니다(셸 통합의 OSC 7 · 9;9, 하이퍼링크 OSC 8 등).
 *   <li>DCS · SOS · PM · APC({@code ESC P · X · ^ · _}) 문자열 안의 BEL 도 벨이 아니다 — ST({@code ESC \}) 까지 건너뛴다(그림 프로토콜 · tmux
 *       통과 등).
 *   <li>CAN · SUB 는 진행 중인 시퀀스를 취소한다. OSC 안의 ESC 뒤 다른 글자는 OSC 를 취소하고 새 이스케이프 시퀀스를 시작한다(xterm 과 같다).
 *   <li>ESC 바로 뒤의 BEL({@code ESC BEL})은 그 이스케이프를 끝낼 뿐 벨로 세지 않는다 — xterm 은 울리지만 실제 출력에 드물고, 벨은 보조 신호라
 *       놓쳐도 제목 판정에 영향이 없다.
 * </ul>
 *
 * <p>불변 값이다. {@link #feed} 는 받은 배열을 바꾸지 않는다. 진행 중인 시퀀스가 없고 조각에 ESC · BEL 이 없으면 할당 없이 같은 결과를 돌려준다
 * (NFR-01). 제목은 UTF-8 로 읽고, 잘못된 바이트는 U+FFFD 로 바뀐다(제목은 표시를 고르는 데만 쓴다).
 */
public final class SignalScanner {

    /** 이보다 긴 제목(바이트)은 버린다. */
    public static final int MAX_TITLE = 4096;

    private static final byte ESC = 0x1B;
    private static final byte BEL = 0x07;
    private static final byte CAN = 0x18;
    private static final byte SUB = 0x1A;
    private static final byte ST_END = '\\';
    // "0;" · "2;" — 번호와 구분자
    private static final int PREFIX = 2;
    private static final byte[] NO_BODY = new byte[0];
    private static final TerminalSignal BELL_SIGNAL = new TerminalSignal.Bell();

    /** GROUND · ESCAPE · OSC 본문 · OSC 본문 중 ESC · 문자열(DCS 등) · 문자열 중 ESC. */
    private enum Mode {
        GROUND,
        ESCAPE,
        OSC,
        OSC_ESCAPE,
        STRING,
        STRING_ESCAPE
    }

    private static final SignalScanner INITIAL = new SignalScanner(Mode.GROUND, NO_BODY, false);
    private static final Scan IDLE = new Scan(INITIAL, List.of());

    private final Mode mode;
    // OSC 에서 지금까지 모은 본문("0;" 포함). 만든 뒤에는 바꾸지 않는다
    private final byte[] body;
    // 이 OSC 는 종료자까지 버린다(제목이 아닌 번호 · 길이 초과)
    private final boolean discarding;

    private SignalScanner(Mode mode, byte[] body, boolean discarding) {
        this.mode = mode;
        this.body = body;
        this.discarding = discarding;
    }

    /** 진행 중인 시퀀스가 없는 스캐너. */
    public static SignalScanner initial() {
        return INITIAL;
    }

    /** 한 번 먹인 결과: 다음 조각을 받을 스캐너와 이번 조각에서 나온 신호(순서대로). */
    public record Scan(SignalScanner next, List<TerminalSignal> signals) {
        public Scan {
            Objects.requireNonNull(next, "next");
            signals = List.copyOf(signals);
        }
    }

    /** 조각 하나를 먹인다. 이 스캐너와 {@code chunk} 는 바뀌지 않는다. */
    public Scan feed(byte[] chunk) {
        Objects.requireNonNull(chunk, "chunk");
        int from = 0;
        if (mode == Mode.GROUND) {
            from = nextControl(chunk, 0);
            if (from < 0) {
                return IDLE;
            }
        }
        // 이 호출 안에서만 쓰는 작업 상태. 밖으로는 새 불변 스캐너로만 나간다
        Mode m = mode;
        byte[] buf = body.length == 0 ? NO_BODY : Arrays.copyOf(body, PREFIX + MAX_TITLE);
        int len = body.length;
        boolean skip = discarding;
        // 신호가 없는 조각(색 · 커서 이동만 있는 출력)이 대부분이다 — 신호가 처음 나올 때만 목록을 만든다(NFR-01)
        List<TerminalSignal> signals = List.of();
        for (int i = from; i < chunk.length; i++) {
            byte b = chunk[i];
            switch (m) {
                case GROUND -> {
                    // 출력 대부분은 제어 문자 사이의 글자다 — 다음 ESC · BEL 로 바로 건너뛴다
                    int at = nextControl(chunk, i);
                    if (at < 0) {
                        i = chunk.length;
                    } else if (chunk[at] == BEL) {
                        signals = add(signals, BELL_SIGNAL);
                        i = at;
                    } else if (at + 1 < chunk.length) {
                        // ESC 다음 글자까지 바로 본다 — 색(CSI)은 GROUND 로 곧장 돌아간다
                        m = afterEscape(chunk[at + 1]);
                        len = 0;
                        skip = false;
                        i = at + 1;
                    } else {
                        m = Mode.ESCAPE;
                        i = at;
                    }
                }
                case ESCAPE -> {
                    m = afterEscape(b);
                    len = 0;
                    skip = false;
                }
                case OSC -> {
                    if (b == BEL) {
                        signals = title(buf, len, skip, signals);
                        m = Mode.GROUND;
                    } else if (b == ESC) {
                        m = Mode.OSC_ESCAPE;
                    } else if (b == CAN || b == SUB) {
                        m = Mode.GROUND;
                    } else if (!skip) {
                        if (len == PREFIX + MAX_TITLE || !fitsPrefix(len, b)) {
                            skip = true;
                        } else {
                            if (buf.length == 0) {
                                buf = new byte[PREFIX + MAX_TITLE];
                            }
                            buf[len++] = b;
                        }
                    }
                }
                case OSC_ESCAPE -> {
                    if (b == ST_END) {
                        signals = title(buf, len, skip, signals);
                        m = Mode.GROUND;
                    } else {
                        m = afterEscape(b);
                        len = 0;
                        skip = false;
                    }
                }
                case STRING -> {
                    if (b == ESC) {
                        m = Mode.STRING_ESCAPE;
                    } else if (b == CAN || b == SUB) {
                        m = Mode.GROUND;
                    }
                }
                case STRING_ESCAPE -> {
                    if (b == ST_END) {
                        m = Mode.GROUND;
                    } else {
                        m = afterEscape(b);
                        len = 0;
                        skip = false;
                    }
                }
            }
        }
        SignalScanner next = switch (m) {
            case GROUND -> INITIAL;
            case OSC, OSC_ESCAPE -> new SignalScanner(m, skip ? NO_BODY : Arrays.copyOf(buf, len), skip);
            case ESCAPE, STRING, STRING_ESCAPE -> new SignalScanner(m, NO_BODY, false);
        };
        if (next == INITIAL && signals.isEmpty()) {
            return IDLE;
        }
        return new Scan(next, signals);
    }

    private static Mode afterEscape(byte b) {
        return switch (b) {
            case ']' -> Mode.OSC;
            case 'P', 'X', '^', '_' -> Mode.STRING;
            case ESC -> Mode.ESCAPE;
            default -> Mode.GROUND;
        };
    }

    // 본문 앞 두 바이트는 "0;" 또는 "2;" 여야 제목이다 — OSC 1(아이콘) · 7 · 9 · 10 · 7501 등은 모으지 않는다
    private static boolean fitsPrefix(int len, byte b) {
        return switch (len) {
            case 0 -> b == '0' || b == '2';
            case 1 -> b == ';';
            default -> true;
        };
    }

    private static List<TerminalSignal> title(byte[] buf, int len, boolean skip, List<TerminalSignal> signals) {
        if (skip || len < PREFIX) {
            return signals;
        }
        return add(signals, new TerminalSignal.Title(new String(buf, PREFIX, len - PREFIX, StandardCharsets.UTF_8)));
    }

    // 빈 목록(불변)이면 그때 만든다
    private static List<TerminalSignal> add(List<TerminalSignal> signals, TerminalSignal signal) {
        List<TerminalSignal> out = signals.isEmpty() ? new ArrayList<>(2) : signals;
        out.add(signal);
        return out;
    }

    private static int nextControl(byte[] chunk, int from) {
        for (int i = from; i < chunk.length; i++) {
            byte b = chunk[i];
            if (b == ESC || b == BEL) {
                return i;
            }
        }
        return -1;
    }
}
