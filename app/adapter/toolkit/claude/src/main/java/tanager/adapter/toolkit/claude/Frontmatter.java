package tanager.adapter.toolkit.claude;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ToolkitWarning.Malformed.Problem;
import tools.jackson.core.JacksonException;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Markdown 파일 맨 앞의 YAML 프런트매터({@code ---} 와 {@code ---} 사이). 글자로 쓸 수 있는 값(글자 · 숫자 · 참거짓, 그 목록)만 든다.
 * {@code metadata} 아래 맵의 값은 {@code metadata.<아래 키>} 로 든다. 앞부분 {@link #MAX_BYTES} 바이트 넘게 읽지 않는다.
 *
 * <p>판정 기준은 Claude Code 다(사용자 결정, #325). 엄격한 YAML 로 읽히지 않으면 맨 위 {@code 키: 값} 줄을 첫 {@code ": "} 에서만 나눠 값을
 * 글자 그대로 본 다음 다시 읽는다. 그래도 안 되면 형식 오류다 — 어느 파일이 되고 안 되는지는 {@code claude plugin validate} 로 맞춰 보았다.
 */
record Frontmatter(Map<String, String> values) {

    /** 한 파일에서 읽는 최대 바이트. 닫는 {@code ---} 가 이 안에 없으면 형식 오류다. */
    static final int MAX_BYTES = 64 * 1024;

    private static final String FENCE = "---";
    private static final char BOM = '﻿';

    /** 맨 위(들여쓰지 않은) {@code 키: 값} 줄. */
    private static final Pattern FIELD = Pattern.compile("([A-Za-z_-]+):[ \\t]+(\\S.*)");

    /** 따옴표 없는 값에 있으면 YAML 이 글자로 보지 않을 수 있는 기호. */
    private static final Pattern SPECIAL = Pattern.compile(":\\s|[{}\\[\\]*&#!|>%@`]");

    /** 아래 키를 {@code metadata.<키>} 로 펴는 맵. */
    static final String METADATA = "metadata";

    /** 프런트매터가 없는 파일. */
    static final Frontmatter EMPTY = new Frontmatter(Map.of());

    private static final YAMLMapper YAML = YAMLMapper.builder().build();

    Frontmatter {
        values = Map.copyOf(values);
    }

    /** 스트림을 읽고 닫는다. 첫 줄이 {@code ---} 가 아니면 빈 값. */
    static Result<Frontmatter, FormatError> read(InputStream raw) throws IOException {
        List<String> lines = new ArrayList<>();
        boolean closed = false;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new BoundedInputStream(raw, MAX_BYTES), StandardCharsets.UTF_8))) {
            String first = reader.readLine();
            if (first == null || !isFence(stripBom(first))) {
                return Result.ok(EMPTY);
            }
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (isFence(line)) {
                    closed = true;
                    break;
                }
                lines.add(line);
            }
        }
        if (!closed) {
            return Result.err(new FormatError(OptionalInt.of(1), Problem.FRONTMATTER_NOT_CLOSED));
        }
        return parse(lines);
    }

    /**
     * 그 키의 값을 한 줄 글자로. 제어 문자 · 줄바꿈 · 연속 공백은 공백 하나로 펴고, {@code max} 코드 포인트를 넘으면 끝을 {@code …} 로 자른다. 없거나
     * 비면 empty.
     */
    Optional<String> text(String key, int max) {
        return Optional.ofNullable(values.get(key)).flatMap(value -> clean(value, max));
    }

    /** {@link #text} 와 같은 규칙으로 아무 글자나 한 줄로 편다. */
    static Optional<String> clean(String value, int max) {
        StringBuilder flat = new StringBuilder();
        boolean space = false;
        for (int cp : value.codePoints().toArray()) {
            if (Character.isISOControl(cp) || Character.isWhitespace(cp)) {
                space = true;
                continue;
            }
            if (space && !flat.isEmpty()) {
                flat.append(' ');
            }
            space = false;
            flat.appendCodePoint(cp);
        }
        String text = flat.toString();
        int length = text.codePointCount(0, text.length());
        if (length > max) {
            text = text.substring(0, text.offsetByCodePoints(0, max - 1)) + "…";
        }
        return text.isEmpty() ? Optional.empty() : Optional.of(text);
    }

    private static Result<Frontmatter, FormatError> parse(List<String> lines) {
        if (lines.stream().allMatch(String::isBlank)) {
            return Result.ok(EMPTY);
        }
        try {
            return of(YAML.readTree(String.join("\n", lines)));
        } catch (JacksonException strict) {
            return parseLeniently(lines);
        }
    }

    private static Result<Frontmatter, FormatError> parseLeniently(List<String> lines) {
        List<String> quoted = lines.stream().map(Frontmatter::quoteValue).toList();
        try {
            return of(YAML.readTree(String.join("\n", quoted)));
        } catch (JacksonException e) {
            OptionalInt line = lineOf(e.getLocation());
            boolean quote = line.isPresent() && startsWithQuote(lines, line.getAsInt() - 2);
            return Result.err(new FormatError(line, quote ? Problem.QUOTES : Problem.YAML));
        }
    }

    // 줄 수를 바꾸지 않는다 — 오류의 줄 번호가 원래 파일과 맞게
    private static String quoteValue(String line) {
        Matcher field = FIELD.matcher(line);
        if (!field.matches()) {
            return spacesForTabs(line);
        }
        String value = field.group(2).strip();
        if (isQuoted(value) || !SPECIAL.matcher(value).find()) {
            return line;
        }
        return field.group(1) + ": \"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    // Claude Code 는 탭 들여쓰기도 읽는다. YAML 표준은 막는다
    private static String spacesForTabs(String line) {
        String body = line.stripLeading();
        return line.substring(0, line.length() - body.length()).replace("\t", "  ") + body;
    }

    private static boolean isQuoted(String value) {
        return value.length() > 1
                && (value.startsWith("\"") && value.endsWith("\"") || value.startsWith("'") && value.endsWith("'"));
    }

    private static boolean startsWithQuote(List<String> lines, int index) {
        if (index < 0 || index >= lines.size()) {
            return false;
        }
        Matcher field = FIELD.matcher(lines.get(index));
        return field.matches()
                && (field.group(2).startsWith("\"") || field.group(2).startsWith("'"));
    }

    private static Result<Frontmatter, FormatError> of(JsonNode root) {
        if (root == null || root.isMissingNode() || root.isNull()) {
            return Result.ok(EMPTY);
        }
        if (!root.isObject()) {
            return Result.err(new FormatError(OptionalInt.empty(), Problem.NOT_KEY_VALUE));
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> field : root.properties()) {
            textOf(field.getValue()).ifPresent(text -> values.put(field.getKey(), text));
            // metadata 아래 맵은 metadata.<아래 키> 로 — 자동 메모리의 metadata.type(#379). 다른 맵 · 더 깊은 값은 버린다
            if (field.getKey().equals(METADATA) && field.getValue().isObject()) {
                for (Map.Entry<String, JsonNode> child : field.getValue().properties()) {
                    textOf(child.getValue()).ifPresent(text -> values.put(field.getKey() + "." + child.getKey(), text));
                }
            }
        }
        return Result.ok(new Frontmatter(values));
    }

    // 여는 --- 가 1번 줄이므로 YAML 의 줄 번호(1부터)에 1을 더한다
    private static OptionalInt lineOf(TokenStreamLocation location) {
        if (location == null || location.getLineNr() < 1) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(location.getLineNr() + 1);
    }

    private static Optional<String> textOf(JsonNode node) {
        if (node.isValueNode() && !node.isNull()) {
            return Optional.of(node.asString());
        }
        if (!node.isArray()) {
            return Optional.empty();
        }
        List<String> parts = new ArrayList<>();
        for (JsonNode element : node) {
            if (element.isValueNode() && !element.isNull()) {
                parts.add(element.asString());
            }
        }
        return parts.isEmpty() ? Optional.empty() : Optional.of(String.join(", ", parts));
    }

    private static boolean isFence(String line) {
        return line.stripTrailing().equals(FENCE);
    }

    private static String stripBom(String line) {
        return !line.isEmpty() && line.charAt(0) == BOM ? line.substring(1) : line;
    }
}
