package tanager.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 설정 창이 쓰기 전에 보는 값 검사(#274). 범위 · 형식은 설정 읽기 규칙과 같은 상수 · 도메인 규칙을 쓴다. */
class FieldTypeTest {
    private static JsonValue.Text text(String value) {
        return new JsonValue.Text(value);
    }

    @Test
    @DisplayName("정수 항목은 범위 안의 정수만 받는다")
    void integer() {
        FieldType size = new FieldType.Int(8, 32, Optional.empty());
        assertThat(size.check(new JsonValue.Int(14))).isEmpty();
        assertThat(size.check(new JsonValue.Int(33))).contains(FieldProblem.OUT_OF_RANGE);
        assertThat(size.check(new JsonValue.Int(7))).contains(FieldProblem.OUT_OF_RANGE);
        assertThat(size.check(new JsonValue.Real(14.5))).contains(FieldProblem.WRONG_TYPE);
    }

    @Test
    @DisplayName("실수 항목은 범위 안의 숫자를 받는다(정수도)")
    void decimal() {
        FieldType lineHeight = new FieldType.Decimal(1.0, 2.0, 0.1, Optional.empty());
        assertThat(lineHeight.check(new JsonValue.Real(1.2))).isEmpty();
        assertThat(lineHeight.check(new JsonValue.Int(2))).isEmpty();
        assertThat(lineHeight.check(new JsonValue.Real(2.5))).contains(FieldProblem.OUT_OF_RANGE);
        assertThat(lineHeight.check(text("1.2"))).contains(FieldProblem.WRONG_TYPE);
    }

    @Test
    @DisplayName("고르기 항목은 목록에 있는 값만 받는다")
    void choice() {
        FieldType theme = new FieldType.Choice(
                List.of(new FieldType.Option("DARK", "settings.a"), new FieldType.Option("LIGHT", "settings.b")));
        assertThat(theme.check(text("DARK"))).isEmpty();
        assertThat(theme.check(text("BLUE"))).contains(FieldProblem.NOT_AN_OPTION);
        assertThat(theme.check(new JsonValue.Bool(true))).contains(FieldProblem.WRONG_TYPE);
    }

    @Test
    @DisplayName("여러 개 고르기는 목록의 값으로 된 배열만 받는다")
    void flags() {
        FieldType items = new FieldType.Flags(
                List.of(new FieldType.Option("CPU", "settings.a"), new FieldType.Option("DISK", "settings.b")));
        assertThat(items.check(new JsonValue.Array(List.of(text("CPU"))))).isEmpty();
        assertThat(items.check(new JsonValue.Array(List.of()))).isEmpty();
        assertThat(items.check(new JsonValue.Array(List.of(text("GPU"))))).contains(FieldProblem.NOT_AN_OPTION);
    }

    @Test
    @DisplayName("글자 · 글꼴 · 경로는 빈 글자를 받지 않는다")
    void text() {
        assertThat(new FieldType.Font().check(text("D2Coding"))).isEmpty();
        assertThat(new FieldType.Font().check(text("  "))).contains(FieldProblem.BLANK);
        assertThat(new FieldType.Path().check(text(""))).contains(FieldProblem.BLANK);
        assertThat(new FieldType.Text().check(new JsonValue.Int(1))).contains(FieldProblem.WRONG_TYPE);
    }

    @Test
    @DisplayName("제외 목록은 이력 규칙이 읽을 수 있는 절대 경로 glob 만 받는다")
    void globs() {
        FieldType exclude = new FieldType.TextList(FieldType.Item.GLOB);
        assertThat(exclude.check(new JsonValue.Array(List.of(text("/tmp/**"), text("**/node_modules/**")))))
                .isEmpty();
        assertThat(exclude.check(new JsonValue.Array(List.of(text("relative/*")))))
                .contains(FieldProblem.INVALID_GLOB);
        assertThat(exclude.check(new JsonValue.Array(List.of(text(" "))))).contains(FieldProblem.BLANK);
    }

    @Test
    @DisplayName("id 목록은 공급자 id 형식만 받는다")
    void ids() {
        FieldType providers = new FieldType.TextList(FieldType.Item.ID);
        assertThat(providers.check(new JsonValue.Array(List.of(text("claude-code")))))
                .isEmpty();
        assertThat(providers.check(new JsonValue.Array(List.of(text("Claude Code")))))
                .contains(FieldProblem.INVALID_ID);
    }

    @Test
    @DisplayName("색 구성표는 구성표 id 형식의 글자만 받는다")
    void scheme() {
        FieldType scheme = new FieldType.ColorScheme(Theme.DARK);
        assertThat(scheme.check(text("soft-midnight"))).isEmpty();
        assertThat(scheme.check(text("../evil"))).contains(FieldProblem.INVALID_ID);
    }

    @Test
    @DisplayName("참 · 거짓 항목은 Bool 만 받는다")
    void bool() {
        assertThat(new FieldType.Bool().check(new JsonValue.Bool(true))).isEmpty();
        assertThat(new FieldType.Bool().check(text("true"))).contains(FieldProblem.WRONG_TYPE);
    }

    @Test
    @DisplayName("범위가 뒤집힌 숫자 항목 · 빈 고르기 값은 만들 수 없다")
    void invariants() {
        assertThatThrownBy(() -> new FieldType.Int(5, 1, Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FieldType.Option(" ", "settings.a")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SettingField(
                        ConfigPath.of("a"), new FieldType.Bool(), Optional.empty(), "", "settings.h", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
