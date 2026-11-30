package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.JsonValue;
import tanager.domain.shared.Result;

/** 주석 · 끝 쉼표를 허용하는 JSON 을 글자 수준으로 고친다(#272). 표 하나가 한 행위다. */
class JsoncEditorTest {

    private static Arguments row(String name, String before, ConfigPath path, JsonValue value, String after) {
        return Arguments.of(name, before, path, Optional.of(value), after);
    }

    private static Arguments removal(String name, String before, ConfigPath path, String after) {
        return Arguments.of(name, before, path, Optional.empty(), after);
    }

    private static ConfigPath path(String... keys) {
        return ConfigPath.of(keys[0], java.util.Arrays.copyOfRange(keys, 1, keys.length));
    }

    private static JsonValue text(String s) {
        return new JsonValue.Text(s);
    }

    private static JsonValue integer(long n) {
        return new JsonValue.Int(n);
    }

    static Stream<Arguments> replacements() {
        Map<String, JsonValue> fields = new LinkedHashMap<>();
        fields.put("b", integer(1));
        fields.put("a", new JsonValue.Null());
        return Stream.of(
                row(
                        "있는 값만 바꾸고 주석 · 끝 쉼표 · 모르는 키는 그대로",
                        "{\n  // 테마\n  \"appearance\": { \"theme\": \"light\" /* 지금 */ },\n  \"x\": 1,\n}\n",
                        path("appearance", "theme"),
                        text("dark"),
                        "{\n  // 테마\n  \"appearance\": { \"theme\": \"dark\" /* 지금 */ },\n  \"x\": 1,\n}\n"),
                row(
                        "문자열은 따옴표 · 역슬래시 · 제어 문자를 이스케이프하고 한글은 그대로",
                        "{ \"d\": 1 }",
                        path("d"),
                        text("C:\\작업\"\n\u0001"),
                        "{ \"d\": \"C:\\\\작업\\\"\\n\\u0001\" }"),
                row("정수", "{ \"n\": \"x\" }", path("n"), integer(-14), "{ \"n\": -14 }"),
                row("실수", "{ \"n\": 1 }", path("n"), new JsonValue.Real(1.5), "{ \"n\": 1.5 }"),
                row("참거짓", "{ \"n\": 1 }", path("n"), new JsonValue.Bool(false), "{ \"n\": false }"),
                row("null", "{ \"n\": 1 }", path("n"), new JsonValue.Null(), "{ \"n\": null }"),
                row(
                        "배열은 한 줄로",
                        "{ \"n\": [\n  1\n] }",
                        path("n"),
                        new JsonValue.Array(List.of(text("CPU"), text("DISK"))),
                        "{ \"n\": [\"CPU\", \"DISK\"] }"),
                row("빈 배열", "{ \"n\": 1 }", path("n"), new JsonValue.Array(List.of()), "{ \"n\": [] }"),
                row(
                        "객체 값은 넣은 순서대로 한 줄로",
                        "{ \"n\": 1 }",
                        path("n"),
                        new JsonValue.Obj(fields),
                        "{ \"n\": {\"b\": 1, \"a\": null} }"),
                row("빈 객체", "{ \"n\": 1 }", path("n"), new JsonValue.Obj(Map.of()), "{ \"n\": {} }"),
                row(
                        "같은 키가 두 번이면 읽히는 쪽(나중 것)을 바꾼다",
                        "{ \"a\": 1, \"a\": 2 }",
                        path("a"),
                        integer(3),
                        "{ \"a\": 1, \"a\": 3 }"),
                row("이스케이프로 쓴 키도 같은 키다", "{ \"\\u0061\": 1 }", path("a"), integer(2), "{ \"\\u0061\": 2 }"),
                row(
                        "문자열 안의 괄호 · 주석 기호는 구조가 아니다",
                        "{\n  \"u\": \"http://x/*y*/{\",\n  \"a\": 1\n}",
                        path("a"),
                        integer(2),
                        "{\n  \"u\": \"http://x/*y*/{\",\n  \"a\": 2\n}"),
                row(
                        "BOM 과 루트 앞 주석을 지킨다",
                        "\uFEFF// 머리\n{\n  \"a\": 1\n}",
                        path("a"),
                        integer(2),
                        "\uFEFF// 머리\n{\n  \"a\": 2\n}"));
    }

    static Stream<Arguments> insertions() {
        return Stream.of(
                row(
                        "객체 끝에 들여쓰기를 맞춰 한 줄 넣고 앞 줄 주석 앞에 쉼표를 단다",
                        "{\n  \"terminal\": {\n    \"font\": \"D2Coding\" // 글꼴\n  }\n}\n",
                        path("terminal", "size"),
                        integer(14),
                        "{\n  \"terminal\": {\n    \"font\": \"D2Coding\", // 글꼴\n    \"size\": 14\n  }\n}\n"),
                row(
                        "끝 쉼표를 쓰는 파일이면 새 줄에도 끝 쉼표를 단다",
                        "{\n  \"a\": 1,\n}\n",
                        path("b"),
                        integer(2),
                        "{\n  \"a\": 1,\n  \"b\": 2,\n}\n"),
                row(
                        "없는 중간 객체는 최상위에 만든다",
                        "{\n  \"schemaVersion\": 1\n}\n",
                        path("terminal", "size"),
                        integer(14),
                        "{\n  \"schemaVersion\": 1,\n  \"terminal\": {\n    \"size\": 14\n  }\n}\n"),
                row(
                        "네 칸 들여쓰기를 따른다",
                        "{\n    \"a\": 1\n}",
                        path("b", "c"),
                        new JsonValue.Bool(true),
                        "{\n    \"a\": 1,\n    \"b\": {\n        \"c\": true\n    }\n}"),
                row(
                        "탭 들여쓰기를 따른다",
                        "{\n\t\"a\": {\n\t\t\"x\": 1\n\t}\n}",
                        path("a", "y"),
                        integer(2),
                        "{\n\t\"a\": {\n\t\t\"x\": 1,\n\t\t\"y\": 2\n\t}\n}"),
                row("빈 최상위 객체", "{}", path("a"), integer(1), "{\n  \"a\": 1\n}"),
                row(
                        "주석만 있는 빈 객체는 주석 다음 줄에 넣는다",
                        "{\n  \"keys\": {\n    // 아직 없음\n  }\n}",
                        path("keys", "prefix"),
                        text("ctrl B"),
                        "{\n  \"keys\": {\n    // 아직 없음\n    \"prefix\": \"ctrl B\"\n  }\n}"),
                row(
                        "블록 주석 안의 줄바꿈은 줄로 보지 않는다",
                        "{\n  \"k\": { /* 한 줄\n  두 줄 */ }\n}",
                        path("k", "a"),
                        integer(1),
                        "{\n  \"k\": { /* 한 줄\n  두 줄 */ \"a\": 1 }\n}"),
                row(
                        "중첩된 빈 객체는 그 줄 들여쓰기에 한 단계 더한다",
                        "{\n  \"keys\": {}\n}",
                        path("keys", "prefix"),
                        text("ctrl B"),
                        "{\n  \"keys\": {\n    \"prefix\": \"ctrl B\"\n  }\n}"),
                row("한 줄 객체는 한 줄로 넣는다", "{ \"a\": 1 }", path("b"), integer(2), "{ \"a\": 1, \"b\": 2 }"),
                row("한 줄 객체의 끝 쉼표를 따른다", "{ \"a\": 1, }", path("b"), integer(2), "{ \"a\": 1, \"b\": 2, }"),
                row(
                        "CRLF 파일에는 CRLF 로 넣는다",
                        "{\r\n  \"a\": 1\r\n}\r\n",
                        path("b"),
                        integer(2),
                        "{\r\n  \"a\": 1,\r\n  \"b\": 2\r\n}\r\n"),
                row(
                        "CRLF 빈 객체",
                        "{\r\n  \"k\": {\r\n  }\r\n}",
                        path("k", "a"),
                        integer(1),
                        "{\r\n  \"k\": {\r\n    \"a\": 1\r\n  }\r\n}"),
                row(
                        "점이 든 키(프로파일 id)도 한 마디로 넣는다",
                        "{\n  \"profiles\": {\n  }\n}",
                        path("profiles", "wsl:Ubuntu-22.04", "startDir"),
                        text("/home/me"),
                        "{\n  \"profiles\": {\n    \"wsl:Ubuntu-22.04\": {\n      \"startDir\": \"/home/me\"\n    }\n  }\n}"));
    }

    static Stream<Arguments> removals() {
        return Stream.of(
                removal(
                        "가운데 줄을 지운다",
                        "{\n  \"a\": 1,\n  \"b\": 2,\n  \"c\": 3\n}",
                        path("b"),
                        "{\n  \"a\": 1,\n  \"c\": 3\n}"),
                removal(
                        "지운 키 줄 끝의 주석은 남긴다",
                        "{\n  \"a\": 1,\n  \"b\": 2, // 비\n  \"c\": 3\n}",
                        path("b"),
                        "{\n  \"a\": 1,\n  // 비\n  \"c\": 3\n}"),
                removal(
                        "지운 마지막 키 줄 끝의 주석도 남기고 앞 줄의 쉼표는 지운다",
                        "{\n  \"a\": 1,\n  \"b\": 2 // 비\n}",
                        path("b"),
                        "{\n  \"a\": 1\n  // 비\n}"),
                removal(
                        "한 줄 객체에서 지운 키 뒤의 주석은 남긴다",
                        "{ \"a\": 1, /* 가 */ \"b\": 2 }",
                        path("a"),
                        "{ /* 가 */ \"b\": 2 }"),
                removal(
                        "한 줄 객체에서 지운 마지막 키 앞의 주석은 남긴다",
                        "{ \"a\": 1, /* 가 */ \"b\": 2 }",
                        path("b"),
                        "{ \"a\": 1 /* 가 */ }"),
                removal("마지막 줄을 지우면 앞 줄의 쉼표도 지운다", "{\n  \"a\": 1,\n  \"b\": 2\n}", path("b"), "{\n  \"a\": 1\n}"),
                removal("끝 쉼표를 쓰는 파일이면 앞 줄의 쉼표를 둔다", "{\n  \"a\": 1,\n  \"b\": 2,\n}", path("b"), "{\n  \"a\": 1,\n}"),
                removal(
                        "하나뿐인 키를 지워도 빈 객체는 남긴다",
                        "{\n  \"appearance\": {\n    \"theme\": \"dark\"\n  }\n}",
                        path("appearance", "theme"),
                        "{\n  \"appearance\": {\n  }\n}"),
                removal(
                        "지운 키 위 줄의 주석은 남긴다",
                        "{\n  // 테마\n  \"theme\": \"dark\",\n  \"x\": 1\n}",
                        path("theme"),
                        "{\n  // 테마\n  \"x\": 1\n}"),
                removal("한 줄 객체의 가운데", "{ \"a\": 1, \"b\": 2, \"c\": 3 }", path("b"), "{ \"a\": 1, \"c\": 3 }"),
                removal("한 줄 객체의 마지막", "{ \"a\": 1, \"b\": 2 }", path("b"), "{ \"a\": 1 }"),
                removal("한 줄 객체의 끝 쉼표 뒤 마지막", "{ \"a\": 1, \"b\": 2, }", path("b"), "{ \"a\": 1, }"),
                removal("한 줄 객체의 하나뿐인 키", "{ \"a\": 1 }", path("a"), "{ }"),
                removal("여는 괄호 줄의 첫 키", "{ \"a\": 1,\n  \"b\": 2\n}", path("a"), "{ \"b\": 2\n}"),
                removal("같은 키가 여러 번이면 모두 지운다", "{\n  \"a\": 1,\n  \"a\": 2\n}", path("a"), "{\n}"),
                removal(
                        "여러 줄 값(객체)을 통째로 지운다",
                        "{\n  \"k\": {\n    \"x\": 1\n  },\n  \"z\": 0\n}",
                        path("k"),
                        "{\n  \"z\": 0\n}"),
                removal("CRLF 줄을 지운다", "{\r\n  \"a\": 1,\r\n  \"b\": 2\r\n}", path("a"), "{\r\n  \"b\": 2\r\n}"),
                removal("없는 키는 그대로", "{ \"a\": 1 } // 끝", path("b"), "{ \"a\": 1 } // 끝"),
                removal("중간이 없는 키는 그대로", "{ \"a\": 1 }", path("x", "y"), "{ \"a\": 1 }"),
                removal("중간이 객체가 아닌 키는 그대로", "{ \"x\": 5 }", path("x", "y"), "{ \"x\": 5 }"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource({"replacements", "insertions", "removals"})
    @DisplayName("표: 바꾸기 · 넣기 · 지우기는 그 자리만 고친다")
    void edits(String name, String before, ConfigPath path, Optional<JsonValue> value, String after) {
        // when
        Result<String, JsoncEditor.Failure> edited = JsoncEditor.edit(before, path, value);

        // then
        assertThat(edited.value()).as(name).contains(after);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{ \"a\": 1",
                "{ \"a\" 1 }",
                "[1]",
                "\"a\"",
                "{ /* 닫히지 않음 }",
                "{ \"a\": \"끝나지 않음 }",
                "{ \"a\": 1 } x",
                "{,}",
                "{ \"a\": 1,, }",
                "{ \"a\": [1,, 2] }",
                "{ a: 1 }",
                "{ \"a\": }",
                "",
                "{ \"a\": \"\\x\" }",
                "{ \"a\": \"\\u12\" }"
            })
    @DisplayName("고칠 수 없는 글(문법 오류 · 루트가 객체가 아님)은 고치지 않고 이유를 돌려준다")
    void refusesUnparsableText(String before) {
        // when
        Result<String, JsoncEditor.Failure> edited = JsoncEditor.edit(before, path("a"), Optional.of(integer(2)));

        // then
        assertThat(edited.error().orElseThrow())
                .as(before)
                .isInstanceOfSatisfying(
                        JsoncEditor.Failure.Unparsable.class,
                        u -> assertThat(u.detail()).isNotBlank());
    }

    static Stream<Arguments> nonObjectAncestors() {
        return Stream.of(
                Arguments.of("{\n  \"terminal\": 5\n}\n", path("terminal", "size"), path("terminal")),
                Arguments.of("{ \"a\": { \"b\": [1] } }", path("a", "b", "c", "d"), path("a", "b")),
                Arguments.of("{ \"a\": null }", path("a", "b"), path("a")));
    }

    @ParameterizedTest
    @MethodSource("nonObjectAncestors")
    @DisplayName("써야 할 키의 조상 자리에 객체가 아닌 값이 있으면 덮지 않고 그 자리를 알린다(ADR-0009 개정 #272)")
    void refusesNonObjectAncestor(String before, ConfigPath target, ConfigPath blocking) {
        // when
        Result<String, JsoncEditor.Failure> edited = JsoncEditor.edit(before, target, Optional.of(integer(14)));

        // then
        assertThat(edited.error()).contains(new JsoncEditor.Failure.NotAnObject(blocking));
    }

    @Test
    @DisplayName("문법 오류의 이유에는 줄:칸 위치가 있다")
    void errorHasLocation() {
        // when
        Result<String, JsoncEditor.Failure> edited = JsoncEditor.edit("{\n  \"a\" 1\n}", path("a"), Optional.empty());

        // then
        assertThat(edited.error()).contains(new JsoncEditor.Failure.Unparsable("':' 가 필요하다 (2:7)"));
    }
}
