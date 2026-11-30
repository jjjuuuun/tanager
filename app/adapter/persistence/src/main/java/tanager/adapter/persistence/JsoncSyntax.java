package tanager.adapter.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import tanager.domain.shared.Result;

/**
 * 주석(줄 주석 · 블록 주석) · 끝 쉼표를 허용하는 JSON 의 문법 트리(#272). 값마다 원문의 글자 범위를 가져서 그 자리만 고칠 수
 * 있다. 문법은 config.json 을 읽는 Jackson 설정(ALLOW_JAVA_COMMENTS · ALLOW_TRAILING_COMMA)과 같게 받는다.
 */
final class JsoncSyntax {

    /** 원문의 {@code [start, end)} 에 있는 값. */
    sealed interface Node {
        int start();

        int end();
    }

    /** 객체. 키가 겹치면 모두 담는다 — 읽을 때는 나중 것이 이긴다. */
    record Obj(int start, int end, List<Member> members) implements Node {
        Obj {
            members = List.copyOf(members);
        }

        /** 읽을 때 쓰이는 쪽(나중 것). */
        Optional<Member> last(String key) {
            for (Member member : members.reversed()) {
                if (member.key().equals(key)) {
                    return Optional.of(member);
                }
            }
            return Optional.empty();
        }
    }

    /** 배열. 안은 고치지 않아 항목을 담지 않는다. */
    record Arr(int start, int end) implements Node {}

    /** 문자열 · 숫자 · true · false · null. */
    record Scalar(int start, int end) implements Node {}

    /**
     * @param key 이스케이프를 푼 키
     * @param keyStart 키를 여는 따옴표의 자리
     * @param comma 값 뒤 쉼표의 자리(마지막 멤버에 끝 쉼표가 없으면 비어 있다)
     */
    record Member(String key, int keyStart, Node value, OptionalInt comma) {}

    private static final char BOM = '﻿';

    private final String text;
    private int pos;

    private JsoncSyntax(String text) {
        this.text = text;
    }

    /** 루트가 객체인 문서를 읽는다. 문법 오류면 이유와 줄:칸. */
    static Result<Obj, String> parse(String text) {
        JsoncSyntax parser = new JsoncSyntax(text);
        try {
            return Result.ok(parser.root());
        } catch (SyntaxError e) {
            return Result.err(e.getMessage());
        }
    }

    // 문법 오류는 가장 바깥(parse)에서 Result 로 바꾼다 — 재귀 하강 중간마다 오류를 넘기지 않으려고
    private static final class SyntaxError extends RuntimeException {
        SyntaxError(String message) {
            super(message, null, false, false);
        }
    }

    private SyntaxError error(String what) {
        int line = 1;
        for (int i = 0; i < pos && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        int column = pos - (text.lastIndexOf('\n', pos - 1) + 1) + 1;
        return new SyntaxError(what + " (" + line + ":" + column + ")");
    }

    private Obj root() {
        if (!text.isEmpty() && text.charAt(0) == BOM) {
            pos = 1;
        }
        skipTrivia();
        if (peek() != '{') {
            throw error("최상위 값이 객체가 아니다");
        }
        Obj root = object();
        skipTrivia();
        if (pos < text.length()) {
            throw error("객체 뒤에 글자가 더 있다");
        }
        return root;
    }

    private int peek() {
        return pos < text.length() ? text.charAt(pos) : -1;
    }

    private void skipTrivia() {
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                pos++;
            } else if (text.startsWith("//", pos)) {
                int newline = text.indexOf('\n', pos);
                pos = newline < 0 ? text.length() : newline;
            } else if (text.startsWith("/*", pos)) {
                int close = text.indexOf("*/", pos + 2);
                if (close < 0) {
                    throw error("닫히지 않은 주석");
                }
                pos = close + 2;
            } else {
                return;
            }
        }
    }

    private Node value() {
        skipTrivia();
        int c = peek();
        if (c == '{') {
            return object();
        }
        if (c == '[') {
            return array();
        }
        int start = pos;
        if (c == '"') {
            string();
            return new Scalar(start, pos);
        }
        while (pos < text.length() && isLiteral(text.charAt(pos))) {
            pos++;
        }
        if (pos == start) {
            throw error("값이 필요하다");
        }
        return new Scalar(start, pos);
    }

    // 숫자 · true · false · null 의 글자. 값이 맞는지는 Jackson 이 먼저 본다.
    private static boolean isLiteral(char c) {
        return (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || c == '-'
                || c == '+'
                || c == '.';
    }

    private Obj object() {
        int start = pos++;
        List<Member> members = new ArrayList<>();
        while (true) {
            skipTrivia();
            if (peek() == '}') {
                pos++;
                return new Obj(start, pos, members);
            }
            if (peek() != '"') {
                throw error("키(문자열)가 필요하다");
            }
            int keyStart = pos;
            String key = string();
            skipTrivia();
            if (peek() != ':') {
                throw error("':' 가 필요하다");
            }
            pos++;
            Node value = value();
            skipTrivia();
            if (peek() == ',') {
                members.add(new Member(key, keyStart, value, OptionalInt.of(pos)));
                pos++;
            } else if (peek() == '}') {
                members.add(new Member(key, keyStart, value, OptionalInt.empty()));
                pos++;
                return new Obj(start, pos, members);
            } else {
                throw error("',' 나 '}' 가 필요하다");
            }
        }
    }

    private Arr array() {
        int start = pos++;
        skipTrivia();
        if (peek() == ']') {
            pos++;
            return new Arr(start, pos);
        }
        while (true) {
            value();
            skipTrivia();
            if (peek() == ',') {
                pos++;
                skipTrivia();
                if (peek() == ']') {
                    pos++;
                    return new Arr(start, pos);
                }
            } else if (peek() == ']') {
                pos++;
                return new Arr(start, pos);
            } else {
                throw error("',' 나 ']' 가 필요하다");
            }
        }
    }

    // 여는 따옴표에서 시작해 닫는 따옴표 다음에서 멈춘다. 키를 비교하려고 이스케이프를 푼 값을 돌려준다.
    private String string() {
        pos++;
        StringBuilder decoded = new StringBuilder();
        while (true) {
            if (pos >= text.length()) {
                throw error("닫히지 않은 문자열");
            }
            char c = text.charAt(pos++);
            if (c == '"') {
                return decoded.toString();
            }
            if (c != '\\') {
                decoded.append(c);
                continue;
            }
            if (pos >= text.length()) {
                throw error("닫히지 않은 문자열");
            }
            char escaped = text.charAt(pos++);
            switch (escaped) {
                case '"', '\\', '/' -> decoded.append(escaped);
                case 'b' -> decoded.append('\b');
                case 'f' -> decoded.append('\f');
                case 'n' -> decoded.append('\n');
                case 'r' -> decoded.append('\r');
                case 't' -> decoded.append('\t');
                case 'u' -> decoded.append(hex4());
                default -> {
                    pos--;
                    throw error("잘못된 이스케이프");
                }
            }
        }
    }

    private char hex4() {
        if (pos + 4 > text.length()) {
            throw error("잘못된 유니코드 이스케이프");
        }
        int code = 0;
        for (int i = 0; i < 4; i++) {
            int digit = Character.digit(text.charAt(pos + i), 16);
            if (digit < 0) {
                throw error("잘못된 유니코드 이스케이프");
            }
            code = code * 16 + digit;
        }
        pos += 4;
        return (char) code;
    }
}
