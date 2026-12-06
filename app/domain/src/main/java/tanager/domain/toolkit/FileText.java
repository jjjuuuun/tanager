package tanager.domain.toolkit;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 비교할 파일 내용 한 판(#374). UTF-8 글자만 줄로 나눈다 — NUL 바이트가 있거나 UTF-8 로 풀리지 않으면 이진 파일, 상한을 넘으면 큰 파일이다. 줄은
 * 줄바꿈 없이 담는다: CRLF 의 CR 도 떼어 CRLF ↔ LF 만 바뀐 파일이 통째로 바뀐 것처럼 보이지 않게 하고, 줄바꿈 종류는 따로 남긴다.
 */
public sealed interface FileText {

    /** 비교할 파일 크기의 상한. 읽는 쪽은 이보다 1 바이트만 더 읽으면 된다. */
    int MAX_BYTES = 2 * 1024 * 1024;

    /** 비교할 줄 수의 상한. */
    int MAX_LINES = 30_000;

    /** 줄로 나눈 글자. */
    record Text(List<String> lines, LineEnding ending) implements FileText {
        public Text {
            lines = List.copyOf(lines);
            Objects.requireNonNull(ending, "ending");
        }
    }

    /** 글자가 아닌 파일. */
    record Binary() implements FileText {}

    /** 상한을 넘는 파일. */
    record TooLarge() implements FileText {}

    /** 파일의 줄바꿈. */
    enum LineEnding {
        /** 줄바꿈이 없다(한 줄 이하). */
        NONE,
        LF,
        CRLF,
        /** LF 와 CRLF 가 섞였다. */
        MIXED
    }

    /** 바이트를 푼다. */
    static FileText decode(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length > MAX_BYTES) {
            return new TooLarge();
        }
        for (byte each : bytes) {
            if (each == 0) {
                return new Binary();
            }
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        // 풀리지 않은 바이트는 U+FFFD 로 바뀐다 — 되돌려 같지 않으면 UTF-8 이 아니다
        if (!Arrays.equals(text.getBytes(StandardCharsets.UTF_8), bytes)) {
            return new Binary();
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        return lines(text);
    }

    private static FileText lines(String text) {
        List<String> lines = new ArrayList<>();
        int lf = 0;
        int crlf = 0;
        int start = 0;
        for (int at = text.indexOf('\n'); at >= 0; at = text.indexOf('\n', start)) {
            boolean cr = at > start && text.charAt(at - 1) == '\r';
            if (cr) {
                crlf++;
            } else {
                lf++;
            }
            lines.add(text.substring(start, cr ? at - 1 : at));
            start = at + 1;
            if (lines.size() > MAX_LINES) {
                return new TooLarge();
            }
        }
        if (start < text.length()) {
            lines.add(text.substring(start));
        }
        if (lines.size() > MAX_LINES) {
            return new TooLarge();
        }
        LineEnding ending =
                crlf == 0 ? (lf == 0 ? LineEnding.NONE : LineEnding.LF) : lf == 0 ? LineEnding.CRLF : LineEnding.MIXED;
        return new Text(lines, ending);
    }
}
