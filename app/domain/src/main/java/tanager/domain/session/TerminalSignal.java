package tanager.domain.session;

import java.util.Objects;

/** 터미널 출력에서 뽑은 신호 하나(#375). 화면을 그리는 일과 별개로, 창 안 프로그램의 상태를 읽는 데 쓴다({@link SignalScanner}). */
public sealed interface TerminalSignal {

    /** 창 제목을 바꿨다(OSC 0 · OSC 2). 아이콘 이름만 바꾸는 OSC 1 은 아니다. */
    record Title(String text) implements TerminalSignal {
        public Title {
            Objects.requireNonNull(text, "text");
        }
    }

    /** 벨(BEL, 0x07)을 울렸다. 이스케이프 시퀀스의 종료자로 쓰인 BEL 은 아니다. */
    record Bell() implements TerminalSignal {}
}
