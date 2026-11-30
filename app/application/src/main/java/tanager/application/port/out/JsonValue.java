package tanager.application.port.out;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** config.json 에 쓸 값(#272). application 이 Jackson 을 모르게 하는 JSON 값 모양이다. */
public sealed interface JsonValue {

    /** 문자열. */
    record Text(String value) implements JsonValue {
        public Text {
            Objects.requireNonNull(value, "value");
        }
    }

    /** 정수. */
    record Int(long value) implements JsonValue {}

    /** 실수. 유한해야 한다(JSON 에 NaN · 무한이 없다). */
    record Real(double value) implements JsonValue {
        public Real {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("유한한 실수가 아니다: " + value);
            }
        }
    }

    /** 참 · 거짓. */
    record Bool(boolean value) implements JsonValue {}

    /** {@code null} — 예: prefix 를 끈다. */
    record Null() implements JsonValue {}

    /** 배열. */
    record Array(List<JsonValue> items) implements JsonValue {
        public Array {
            items = List.copyOf(items);
        }
    }

    /** 객체. 넣은 순서대로 쓴다. */
    record Obj(Map<String, JsonValue> fields) implements JsonValue {
        public Obj {
            Map<String, JsonValue> copy = new LinkedHashMap<>();
            for (Map.Entry<String, JsonValue> field : fields.entrySet()) {
                copy.put(
                        Objects.requireNonNull(field.getKey(), "key"),
                        Objects.requireNonNull(field.getValue(), "value"));
            }
            fields = Collections.unmodifiableMap(copy);
        }
    }
}
