package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.OptionalInt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ToolkitWarning.Malformed.Problem;

class FrontmatterTest {

    private static Result<Frontmatter, FormatError> read(String text) throws IOException {
        return Frontmatter.read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static Frontmatter ok(String text) throws IOException {
        Result<Frontmatter, FormatError> result = read(text);
        assertThat(result.error()).isEmpty();
        return result.value().orElseThrow();
    }

    @Test
    @DisplayName("첫 줄이 --- 가 아니면 프런트매터가 없는 빈 값이다")
    void noFrontmatter() throws IOException {
        // when
        Frontmatter fm = ok("# Title\nname: not-frontmatter\n");

        // then
        assertThat(fm.text("name", 100)).isEmpty();
    }

    @Test
    @DisplayName("--- 사이의 YAML 에서 글자 · 숫자 · 참거짓 값을 글자로 읽는다")
    void readsScalars() throws IOException {
        // when
        Frontmatter fm = ok("---\nname: tdd\nversion: 3\nhidden: true\nempty:\n---\nbody\n");

        // then
        assertThat(fm.text("name", 100)).contains("tdd");
        assertThat(fm.text("version", 100)).contains("3");
        assertThat(fm.text("hidden", 100)).contains("true");
        assertThat(fm.text("empty", 100)).isEmpty();
        assertThat(fm.text("missing", 100)).isEmpty();
    }

    @Test
    @DisplayName("metadata 아래 맵의 글자 값은 metadata.<아래 키> 로 읽고 더 깊은 값은 버린다(#379 자동 메모리 metadata)")
    void nestedOneLevel() throws IOException {
        // when
        Frontmatter fm =
                ok("---\nname: n\nmetadata:\n  type: feedback\n  tags: [a, b]\n  deep:\n    x: 1\n---\nbody\n");

        // then
        assertThat(fm.text("metadata.type", 100)).contains("feedback");
        assertThat(fm.text("metadata.tags", 100)).contains("a, b");
        assertThat(fm.text("metadata.deep", 100)).isEmpty();
        assertThat(fm.text("metadata.deep.x", 100)).isEmpty();
        assertThat(fm.text("metadata", 100)).isEmpty();
    }

    @Test
    @DisplayName("metadata 밖의 아래 맵(hooks 등)은 펴지 않는다")
    void onlyMetadataIsFlattened() throws IOException {
        // when
        Frontmatter fm = ok("---\nname: n\nhooks:\n  type: command\n---\nbody\n");

        // then
        assertThat(fm.text("hooks.type", 100)).isEmpty();
    }

    @Test
    @DisplayName("BOM 과 CRLF 줄바꿈이 있어도 프런트매터를 알아본다")
    void bomAndCrlf() throws IOException {
        // when
        Frontmatter fm = ok("﻿---\r\nname: windows\r\n---\r\nbody\r\n");

        // then
        assertThat(fm.text("name", 100)).contains("windows");
    }

    @Test
    @DisplayName("목록 값은 쉼표로 잇고, 중첩 맵은 글자로 읽지 않는다")
    void listsAndMaps() throws IOException {
        // when
        Frontmatter fm = ok("---\ntools:\n  - Read\n  - Grep\nmetadata:\n  k: v\n---\n");

        // then
        assertThat(fm.text("tools", 100)).contains("Read, Grep");
        assertThat(fm.text("metadata", 100)).isEmpty();
    }

    @Test
    @DisplayName("글자 값의 제어 문자 · 줄바꿈은 공백 하나로 펴고, 상한을 넘으면 … 로 자른다")
    void flattensAndClips() throws IOException {
        // when
        Frontmatter fm = ok("---\nd: \"a\\n\\tb\\u0007  c\"\nlong: abcdefghij\n---\n");

        // then
        assertThat(fm.text("d", 100)).contains("a b c");
        assertThat(fm.text("long", 5)).contains("abcd…");
        assertThat(fm.text("long", 10)).contains("abcdefghij");
    }

    @Test
    @DisplayName("닫는 --- 가 없으면 1번 줄의 형식 오류다")
    void unclosed() throws IOException {
        // when / then
        assertThat(read("---\nname: x\n").error())
                .contains(new FormatError(OptionalInt.of(1), Problem.FRONTMATTER_NOT_CLOSED));
    }

    @Test
    @DisplayName("YAML 이 깨지면 그 파일 안의 줄 번호(여는 --- 가 1번 줄)를 준다")
    void brokenYamlLine() throws IOException {
        // when / then
        assertThat(read("---\ndescription: fine\nname: \"unterminated\n---\n").error())
                .contains(new FormatError(OptionalInt.of(3), Problem.QUOTES));
    }

    @Test
    @DisplayName("YAML 의 맨 위가 맵이 아니면 줄 번호 없는 형식 오류다")
    void notAMapping() throws IOException {
        // when / then
        assertThat(read("---\n- a\n- b\n---\n").error())
                .contains(new FormatError(OptionalInt.empty(), Problem.NOT_KEY_VALUE));
    }

    @Test
    @DisplayName("비어 있는 프런트매터는 빈 값이다")
    void emptyFrontmatter() throws IOException {
        // when
        Frontmatter fm = ok("---\n---\nbody\n");

        // then
        assertThat(fm.text("name", 100)).isEmpty();
    }

    @Test
    @DisplayName("따옴표 없는 값 안에 ': ' 가 있으면 첫 ': ' 에서만 나눠 읽는다 — Claude Code 가 읽는 SKILL.md(#325)")
    void colonInsidePlainValue() throws IOException {
        // when
        Frontmatter fm = ok("---\nname: release\ndescription: PR(chore(release): vX.Y.Z)을 열고, a: b # c\n"
                + "argument-hint: \"[vX.Y.Z]\"\n---\n");

        // then
        assertThat(fm.text("name", 100)).contains("release");
        assertThat(fm.text("description", 100)).contains("PR(chore(release): vX.Y.Z)을 열고, a: b # c");
        assertThat(fm.text("argument-hint", 100)).contains("[vX.Y.Z]");
    }

    @Test
    @DisplayName("다시 읽을 때도 다른 줄의 목록 · 여러 줄 값은 YAML 로 읽는다")
    void colonInsidePlainValueKeepsOtherFields() throws IOException {
        // when
        Frontmatter fm = ok("---\ndescription: C:\\work \"quoted\": yes\nname: one\n  two\n"
                + "tools:\n  - Read\n  - Grep\nmetadata:\n  k: v\n---\n");

        // then
        assertThat(fm.text("description", 100)).contains("C:\\work \"quoted\": yes");
        assertThat(fm.text("name", 100)).contains("one two");
        assertThat(fm.text("tools", 100)).contains("Read, Grep");
        assertThat(fm.text("metadata", 100)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[a] b c",
                "@foo and `x`",
                "*.java files",
                "`a` b",
                "%x",
                "{a} b",
                "> a b",
                "| a",
            })
    @DisplayName("따옴표 없는 값이 YAML 기호로 시작해도 글자 그대로 읽는다(claude plugin validate 가 통과시키는 값)")
    void indicatorAtValueStart(String value) throws IOException {
        // when
        Frontmatter fm = ok("---\nname: x\ndescription: " + value + "\n---\n");

        // then
        assertThat(fm.text("description", 100)).contains(value);
    }

    @Test
    @DisplayName("탭 들여쓰기 · CRLF 와 ': ' 값이 같이 있어도 읽는다")
    void tabIndentAndCrlf() throws IOException {
        // when
        Frontmatter fm = ok("---\r\nname: x\r\ndescription: a: b\r\ntools:\r\n\t- Read\r\n\t- Grep\r\n---\r\n");

        // then
        assertThat(fm.text("description", 100)).contains("a: b");
        assertThat(fm.text("tools", 100)).contains("Read, Grep");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "description: first: one\n  second line: two",
                "metadata:\n  k: a: b",
                "tools:\n  - a: b: c",
                "description: use when:",
                "no colon here\ndescription: a: b",
            })
    @DisplayName("Claude Code 도 못 읽는 프런트매터(claude plugin validate 오류)는 그대로 형식 오류다")
    void stillBroken(String yaml) throws IOException {
        // when / then
        assertThat(read("---\nname: x\n" + yaml + "\n---\n").error())
                .hasValueSatisfying(error -> assertThat(error.problem()).isEqualTo(Problem.YAML));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"a\" and b", "'it's fine'"})
    @DisplayName("따옴표로 시작했는데 짝이 안 맞는 값은 따옴표 문제로 알린다")
    void mismatchedQuotes(String value) throws IOException {
        // when / then
        assertThat(read("---\nname: x\ndescription: " + value + "\n---\n").error())
                .contains(new FormatError(OptionalInt.of(3), Problem.QUOTES));
    }
}
