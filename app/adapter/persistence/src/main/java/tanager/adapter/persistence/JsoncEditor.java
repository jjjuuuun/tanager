package tanager.adapter.persistence;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Collectors;
import tanager.adapter.persistence.JsoncSyntax.Member;
import tanager.adapter.persistence.JsoncSyntax.Node;
import tanager.adapter.persistence.JsoncSyntax.Obj;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.JsonValue;
import tanager.domain.shared.Result;

/**
 * 주석 · 끝 쉼표를 허용하는 JSON(config.json)을 글자 수준으로 고친다(#272, ADR-0009). 키 경로의 값 범위만 바꾸고, 키가 없으면 그 객체 끝에
 * 들여쓰기 · 줄바꿈 · 끝 쉼표 버릇을 맞춰 넣고, 값이 비면 그 키를 지운다(빈 객체는 남긴다). 나머지 글자는 건드리지 않는다. 순수 함수다.
 */
final class JsoncEditor {
    // 들여쓰기를 알 수 없을 때(한 줄 파일) — 새 파일(JsonConfigRepository)과 같은 두 칸
    private static final String DEFAULT_UNIT = "  ";

    private JsoncEditor() {}

    /** {@code value} 가 있으면 쓰고, 비어 있으면 그 키를(겹친 키는 모두) 지운다. 글을 읽지 못하면 이유와 줄:칸. */
    static Result<String, String> edit(String text, ConfigPath path, Optional<JsonValue> value) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(value, "value");
        if (value.isPresent()) {
            return JsoncSyntax.parse(text).map(root -> new Edit(text, root).set(path.keys(), value.get()));
        }
        String current = text;
        while (true) {
            Result<Obj, String> parsed = JsoncSyntax.parse(current);
            if (parsed instanceof Result.Err<Obj, String>(String reason)) {
                return Result.err(reason);
            }
            Optional<String> removed = new Edit(current, parsed.value().orElseThrow()).removeLast(path.keys());
            if (removed.isEmpty()) {
                return Result.ok(current);
            }
            current = removed.get();
        }
    }

    /** JSON 표기. 배열 · 객체는 한 줄로 쓴다. */
    static String render(JsonValue value) {
        return switch (value) {
            case JsonValue.Text(String text) -> quote(text);
            case JsonValue.Int(long number) -> Long.toString(number);
            case JsonValue.Real(double number) -> Double.toString(number);
            case JsonValue.Bool(boolean bool) -> Boolean.toString(bool);
            case JsonValue.Null() -> "null";
            case JsonValue.Array(List<JsonValue> items) ->
                items.stream().map(JsoncEditor::render).collect(Collectors.joining(", ", "[", "]"));
            case JsonValue.Obj(Map<String, JsonValue> fields) ->
                fields.entrySet().stream()
                        .map(field -> quote(field.getKey()) + ": " + render(field.getValue()))
                        .collect(Collectors.joining(", ", "{", "}"));
        };
    }

    /** JSON 문자열 표기. 한글 등은 그대로 두고 따옴표 · 역슬래시 · 제어 문자만 이스케이프한다. */
    static String quote(String text) {
        StringBuilder out = new StringBuilder(text.length() + 2).append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    /** 읽은 글 하나에 대한 고치기 한 번. 줄바꿈 · 들여쓰기 단위는 그 글에서 정한다. */
    private static final class Edit {
        private final String text;
        private final Obj root;
        private final String newline;
        private final String unit;

        Edit(String text, Obj root) {
            this.text = text;
            this.root = root;
            this.newline = text.contains("\r\n") ? "\r\n" : "\n";
            this.unit = indentUnit(root).orElse(DEFAULT_UNIT);
        }

        // ---- 쓰기 ----

        String set(List<String> keys, JsonValue value) {
            Obj object = root;
            for (int i = 0; i < keys.size(); i++) {
                Optional<Member> found = object.last(keys.get(i));
                if (found.isEmpty()) {
                    return insert(object, keys.subList(i, keys.size()), value);
                }
                Member member = found.get();
                if (i == keys.size() - 1) {
                    return replace(member.value(), render(value));
                }
                if (!(member.value() instanceof Obj inner)) {
                    // 객체가 아닌 중간 값은 읽을 때도 경고와 함께 무시했다 — 객체로 바꾼다(전의 save 와 같다)
                    return replace(
                            member.value(),
                            nested(keys.subList(i + 1, keys.size()), value, lineIndent(member.keyStart())));
                }
                object = inner;
            }
            throw new IllegalArgumentException("키 경로가 비었다");
        }

        private String replace(Node node, String with) {
            return text.substring(0, node.start()) + with + text.substring(node.end());
        }

        private String insertAt(int at, String inserted) {
            return text.substring(0, at) + inserted + text.substring(at);
        }

        // "key": value — 남은 키가 더 있으면 그 키들로 된 새 객체가 값이다
        private String memberText(List<String> keys, JsonValue value, String indent) {
            String head = quote(keys.getFirst()) + ": ";
            if (keys.size() == 1) {
                return head + render(value);
            }
            return head + nested(keys.subList(1, keys.size()), value, indent);
        }

        private String nested(List<String> keys, JsonValue value, String indent) {
            String inner = indent + unit;
            return "{" + newline + inner + memberText(keys, value, inner) + newline + indent + "}";
        }

        private String insert(Obj object, List<String> keys, JsonValue value) {
            if (object.members().isEmpty()) {
                return insertIntoEmpty(object, keys, value);
            }
            Member last = object.members().getLast();
            String indent = lineIndent(last.keyStart());
            String member = memberText(keys, value, indent);
            boolean trailingComma = last.comma().isPresent();
            if (isLineStart(last.keyStart())) {
                return appendLine(last, indent + member + (trailingComma ? "," : ""));
            }
            if (trailingComma) {
                return insertAt(last.comma().getAsInt() + 1, " " + member + ",");
            }
            return insertAt(last.value().end(), ", " + member);
        }

        // 한 줄에 키 하나 — 마지막 멤버의 줄(같은 줄 주석까지) 다음 줄로 넣는다. 그 줄의 줄바꿈은 그대로 둔다.
        // 끝 쉼표를 쓰지 않는 파일이면 쉼표는 마지막 값 바로 뒤(같은 줄 주석 앞)에 단다.
        private String appendLine(Member last, String line) {
            int tail = tailEnd(last);
            int lineBreak = lineBreakAt(tail);
            int at = tail + lineBreak;
            String inserted = lineBreak > 0 ? line + newline : newline + line;
            if (last.comma().isPresent()) {
                return insertAt(at, inserted);
            }
            int valueEnd = last.value().end();
            return text.substring(0, valueEnd) + "," + text.substring(valueEnd, at) + inserted + text.substring(at);
        }

        private String insertIntoEmpty(Obj object, List<String> keys, JsonValue value) {
            String outer = lineIndent(object.start());
            String inner = outer + unit;
            String member = memberText(keys, value, inner);
            int open = object.start() + 1;
            int close = object.end() - 1;
            OptionalInt lastBreak = lastLineBreak(open, close);
            if (lastBreak.isPresent()) {
                // 안에 줄(주석 등)이 있다 — 닫는 괄호 줄의 맨 앞에 한 줄로 넣는다. 앞 줄의 줄바꿈은 그대로 둔다.
                return insertAt(lastBreak.getAsInt() + 1, inner + member + newline);
            }
            if (text.substring(open, close).isBlank()) {
                return text.substring(0, open) + newline + inner + member + newline + outer + text.substring(close);
            }
            return insertAt(close, member + " ");
        }

        // ---- 지우기 ----

        /** 그 키의 마지막 것을 지운 글. 키나 중간 객체가 없으면 비어 있다. */
        Optional<String> removeLast(List<String> keys) {
            Obj object = root;
            for (String key : keys.subList(0, keys.size() - 1)) {
                Optional<Member> found = object.last(key);
                if (found.isEmpty() || !(found.get().value() instanceof Obj inner)) {
                    return Optional.empty();
                }
                object = inner;
            }
            List<Member> members = object.members();
            for (int i = members.size() - 1; i >= 0; i--) {
                if (members.get(i).key().equals(keys.getLast())) {
                    return Optional.of(delete(members, i));
                }
            }
            return Optional.empty();
        }

        private String cut(int from, int to) {
            return text.substring(0, from) + text.substring(to);
        }

        private String delete(List<Member> members, int index) {
            Member member = members.get(index);
            boolean last = index == members.size() - 1;
            Optional<Member> previous = index > 0 ? Optional.of(members.get(index - 1)) : Optional.empty();
            int tail = tailEnd(member);
            int lineBreak = lineBreakAt(tail);
            if (isLineStart(member.keyStart()) && lineBreak > 0) {
                // 한 줄에 키 하나 — 그 줄(같은 줄 주석 포함)을 통째로 지운다. 끝 쉼표를 쓰지 않는 파일이면 앞 줄의 쉼표도 지운다.
                String withoutLine = cut(lineStart(member.keyStart()), tail + lineBreak);
                if (last && member.comma().isEmpty() && previous.isPresent()) {
                    int comma = previous.get().comma().orElseThrow();
                    return withoutLine.substring(0, comma) + withoutLine.substring(comma + 1);
                }
                return withoutLine;
            }
            if (!last) {
                return cut(member.keyStart(), members.get(index + 1).keyStart());
            }
            if (previous.isPresent()) {
                int comma = previous.get().comma().orElseThrow();
                return member.comma().isPresent()
                        ? cut(comma + 1, member.comma().getAsInt() + 1)
                        : cut(comma, member.value().end());
            }
            int end = afterMember(member);
            while (end < text.length() && isBlank(text.charAt(end))) {
                end++;
            }
            return cut(member.keyStart(), end);
        }

        // 값 뒤 쉼표까지(쉼표가 없으면 값 끝)
        private static int afterMember(Member member) {
            return member.comma().isPresent()
                    ? member.comma().getAsInt() + 1
                    : member.value().end();
        }

        // ---- 줄 ----

        private static boolean isBlank(char c) {
            return c == ' ' || c == '\t';
        }

        private int lineStart(int at) {
            return text.lastIndexOf('\n', at - 1) + 1;
        }

        private boolean isLineStart(int at) {
            for (int i = lineStart(at); i < at; i++) {
                if (!isBlank(text.charAt(i))) {
                    return false;
                }
            }
            return true;
        }

        private String lineIndent(int at) {
            int start = lineStart(at);
            int end = start;
            while (end < at && isBlank(text.charAt(end))) {
                end++;
            }
            return text.substring(start, end);
        }

        // [from, to) 의 공백 · 주석 사이에서 블록 주석 밖의 마지막 줄바꿈(\n)
        private OptionalInt lastLineBreak(int from, int to) {
            OptionalInt found = OptionalInt.empty();
            int at = from;
            while (at < to) {
                if (text.startsWith("/*", at)) {
                    at = text.indexOf("*/", at + 2) + 2;
                } else if (text.startsWith("//", at)) {
                    at = text.indexOf('\n', at);
                } else {
                    if (text.charAt(at) == '\n') {
                        found = OptionalInt.of(at);
                    }
                    at++;
                }
            }
            return found;
        }

        private int lineBreakAt(int at) {
            if (text.startsWith("\r\n", at)) {
                return 2;
            }
            return text.startsWith("\n", at) ? 1 : 0;
        }

        // 멤버 뒤 쉼표와 같은 줄의 공백 · 주석까지. 줄바꿈 앞(CRLF 면 \r 앞)이나 다음 토큰 앞에서 멈춘다.
        private int tailEnd(Member member) {
            int at = afterMember(member);
            while (at < text.length()) {
                if (isBlank(text.charAt(at))) {
                    at++;
                } else if (text.startsWith("//", at)) {
                    int lineEnd = text.indexOf('\n', at);
                    if (lineEnd < 0) {
                        return text.length();
                    }
                    return text.charAt(lineEnd - 1) == '\r' ? lineEnd - 1 : lineEnd;
                } else if (text.startsWith("/*", at)) {
                    int close = text.indexOf("*/", at + 2);
                    int lineEnd = text.indexOf('\n', at);
                    if (lineEnd >= 0 && lineEnd < close) {
                        return at;
                    }
                    at = close + 2;
                } else {
                    return at;
                }
            }
            return at;
        }

        // 한 줄에 키 하나씩 쓴 첫 객체에서, 키 줄 들여쓰기가 여는 괄호 줄보다 더 들어간 만큼
        private Optional<String> indentUnit(Obj object) {
            for (Member member : object.members()) {
                if (isLineStart(member.keyStart())) {
                    String parent = lineIndent(object.start());
                    String child = lineIndent(member.keyStart());
                    if (child.length() > parent.length() && child.startsWith(parent)) {
                        return Optional.of(child.substring(parent.length()));
                    }
                }
            }
            for (Member member : object.members()) {
                if (member.value() instanceof Obj inner) {
                    Optional<String> found = indentUnit(inner);
                    if (found.isPresent()) {
                        return found;
                    }
                }
            }
            return Optional.empty();
        }
    }
}
