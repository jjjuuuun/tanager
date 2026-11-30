package tanager.ui.sidebar;

import java.util.Objects;

/**
 * 가운데 찾기 상자 한 곳의 글자(#273, ADR-0006 개정 창 구성 A). 보통 글자는 사이드바 폴더 찾기, {@value #COMMAND_MARK} 로 시작하면 명령 팔레트(#275)
 * 다. 찾기 칸은 하나라 사이드바와 제목 표시줄이 같은 규칙으로 읽는다.
 */
public sealed interface FindQuery {
    /** 명령 팔레트로 넘기는 첫 글자. */
    String COMMAND_MARK = ">";

    /** 폴더 트리를 거를 글자. 명령이면 빈 글자(거르지 않음). */
    String folderText();

    /** 폴더 찾기. */
    record Folders(String text) implements FindQuery {
        public Folders {
            Objects.requireNonNull(text, "text");
        }

        @Override
        public String folderText() {
            return text;
        }
    }

    /** 명령 팔레트 — {@code text} 는 표시 뒤 글자(앞 공백을 뺀 것). */
    record Command(String text) implements FindQuery {
        public Command {
            Objects.requireNonNull(text, "text");
        }

        @Override
        public String folderText() {
            return "";
        }
    }

    /** 칸의 글자 {@code text} 를 읽는다. */
    static FindQuery of(String text) {
        Objects.requireNonNull(text, "text");
        if (text.startsWith(COMMAND_MARK)) {
            return new Command(text.substring(COMMAND_MARK.length()).stripLeading());
        }
        return new Folders(text);
    }
}
