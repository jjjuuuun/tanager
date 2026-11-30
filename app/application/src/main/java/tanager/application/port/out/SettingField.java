package tanager.application.port.out;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 설정 창의 항목 하나(#274). key 가 곧 config.json 경로라 JSON 과 화면이 어긋나지 않는다(SDD §9.3). 글자는 섹션의 글자 모음에서 찾는 키다.
 *
 * @param key config.json 의 키 경로
 * @param type 항목 종류(= 컨트롤)
 * @param defaultValue 키가 없을 때 쓰는 값 — 설정 읽기 규칙의 기본값({@code AppConfig.defaults()})에서 온다. 비면 "정하지 않음"이 기본이다
 * @param labelKey 이름 글자 키
 * @param helpKey 설명 글자 키
 * @param aliases 찾기에 걸릴 다른 이름(예 {@code theme} · {@code font})
 */
public record SettingField(
        ConfigPath key,
        FieldType type,
        Optional<JsonValue> defaultValue,
        String labelKey,
        String helpKey,
        List<String> aliases) {
    public SettingField {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(defaultValue, "defaultValue");
        requireText(labelKey, "labelKey");
        requireText(helpKey, "helpKey");
        aliases = List.copyOf(aliases);
    }

    /** 툴팁 · 찾기 · 문서에 쓰는 점으로 이은 키(예 {@code appearance.theme}). */
    public String id() {
        return key.toString();
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " 가 비어 있다");
        }
    }
}
