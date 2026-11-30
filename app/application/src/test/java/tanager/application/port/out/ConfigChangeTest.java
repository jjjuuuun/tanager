package tanager.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.session.ProfileId;

/** 설정 고치기 묶음의 값 타입 — {@link ConfigPath} · {@link JsonValue}(#272). */
class ConfigChangeTest {

    @Test
    @DisplayName("키 경로는 마디를 순서대로 담고, 점이 든 마디(프로파일 id)도 한 마디다")
    void pathKeepsSegments() {
        // when
        ConfigPath path = ConfigPath.of("profiles", "wsl:Ubuntu-22.04", "startDir");

        // then
        assertThat(path.keys()).containsExactly("profiles", "wsl:Ubuntu-22.04", "startDir");
        assertThat(path).hasToString("profiles.wsl:Ubuntu-22.04.startDir");
        assertThat(ConfigPath.startDir(new ProfileId("wsl:Ubuntu-22.04"))).isEqualTo(path);
        assertThat(ConfigPath.DEFAULT_PROFILE).isEqualTo(ConfigPath.of("defaultProfile"));
    }

    @Test
    @DisplayName("빈 키 경로는 만들 수 없다")
    void emptyPathIsRejected() {
        assertThatThrownBy(() -> new ConfigPath(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("키 경로는 사전순으로 비교되고 앞마디가 같으면 짧은 쪽이 먼저다")
    void pathsCompareLexicographically() {
        assertThat(ConfigPath.of("a").compareTo(ConfigPath.of("a", "b"))).isNegative();
        assertThat(ConfigPath.of("a", "c").compareTo(ConfigPath.of("a", "b"))).isPositive();
        assertThat(ConfigPath.of("b").compareTo(ConfigPath.of("a", "z"))).isPositive();
        assertThat(ConfigPath.of("a", "b").compareTo(ConfigPath.of("a", "b"))).isZero();
    }

    @Test
    @DisplayName("값은 방어 복사되고 실수는 유한해야 한다")
    void valuesAreImmutableAndFinite() {
        // given
        List<JsonValue> items = new java.util.ArrayList<>(List.of(new JsonValue.Text("CPU")));
        Map<String, JsonValue> fields = new LinkedHashMap<>();
        fields.put("b", new JsonValue.Int(1));
        fields.put("a", new JsonValue.Bool(true));

        // when
        JsonValue.Array array = new JsonValue.Array(items);
        JsonValue.Obj obj = new JsonValue.Obj(fields);
        items.clear();
        fields.clear();

        // then
        assertThat(array.items()).containsExactly(new JsonValue.Text("CPU"));
        assertThat(obj.fields().keySet()).containsExactly("b", "a");
        assertThatThrownBy(() -> new JsonValue.Real(Double.NaN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JsonValue.Real(Double.POSITIVE_INFINITY))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new JsonValue.Null()).isEqualTo(new JsonValue.Null());
    }
}
