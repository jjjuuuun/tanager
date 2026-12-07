package tanager.domain.toolkit;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * 비교할 파일 내용 한 판(#374). UTF-8(BOM 있음 · 없음)과 BOM 이 있는 UTF-16 글자만 줄로 나눈다 — 그 밖에 NUL 이 있거나 풀리지 않으면 이진
 * 파일, 상한을 넘으면 큰 파일이다. 줄은 줄바꿈 없이 담는다: CRLF 의 CR 도 떼어 CRLF ↔ LF 만 바뀐 파일이 통째로 바뀐 것처럼 보이지 않게 한다. 줄
 * 비교에 들지 않는 차이(줄바꿈 종류 · 인코딩 · 마지막 줄바꿈)는 {@link Format} 으로 따로 남긴다.
 */
public sealed interface FileText {

    /** 비교할 파일 크기의 상한. 읽는 쪽은 이보다 1 바이트만 더 읽으면 된다. */
    int MAX_BYTES = 2 * 1024 * 1024;

    /** 비교할 줄 수의 상한. */
    int MAX_LINES = 30_000;

    /** 줄로 나눈 글자. */
    record Text(List<String> lines, Format format) implements FileText {
        public Text {
            lines = List.copyOf(lines);
            Objects.requireNonNull(format, "format");
        }
    }

    /**
     * 줄 비교에 들지 않는 파일 모양.
     *
     * @param finalNewline 마지막 줄 뒤에 줄바꿈이 있다
     */
    record Format(LineEnding ending, Encoding encoding, boolean finalNewline) {
        /** 빈 파일 · 없는 파일. */
        public static final Format EMPTY = new Format(LineEnding.NONE, Encoding.UTF_8, false);

        public Format {
            Objects.requireNonNull(ending, "ending");
            Objects.requireNonNull(encoding, "encoding");
        }
    }

    /** 글자 인코딩. */
    enum Encoding {
        UTF_8,
        /** 맨 앞에 BOM(EF BB BF). */
        UTF_8_BOM,
        UTF_16LE,
        UTF_16BE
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
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return utf16(bytes, Encoding.UTF_16LE);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return utf16(bytes, Encoding.UTF_16BE);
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
            return lines(text.substring(1), Encoding.UTF_8_BOM);
        }
        return lines(text, Encoding.UTF_8);
    }

    // BOM 뒤를 푼다. 홀수 바이트 · 짝 없는 대리 글자 · NUL 은 글자가 아니다
    private static FileText utf16(byte[] bytes, Encoding encoding) {
        if (bytes.length % 2 != 0) {
            return new Binary();
        }
        boolean little = encoding == Encoding.UTF_16LE;
        String text =
                new String(bytes, 2, bytes.length - 2, little ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_16BE);
        byte[] again = text.getBytes(little ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_16BE);
        if (text.indexOf('\0') >= 0 || !Arrays.equals(again, Arrays.copyOfRange(bytes, 2, bytes.length))) {
            return new Binary();
        }
        return lines(text, encoding);
    }

    private static FileText lines(String text, Encoding encoding) {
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
        return new Text(lines, new Format(ending, encoding, text.endsWith("\n")));
    }
}
