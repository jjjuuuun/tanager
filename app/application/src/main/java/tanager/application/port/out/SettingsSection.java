package tanager.application.port.out;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 설정 창 왼쪽 목록의 섹션 하나와 그 항목들(#274, ADR-0006 개정 설정 창 S1). 섹션을 더하면 목록 · 찾기 · 폼에 저절로 나온다.
 *
 * @param id 섹션 id(예 {@code appearance}). 레지스트리 안에서 하나다
 * @param titleKey 제목 글자 키
 * @param icon 목록에 그릴 아이콘 이름(예 {@code appearance}). 화면이 모르는 이름이면 기본 아이콘
 * @param order 목록 순서(작을수록 위). 앱의 섹션은 10 단위다
 * @param source 섹션을 더한 곳(예 {@code core} · {@code adapter/toolkit/claude}) — 기록 · 진단용
 * @param texts 글자 키를 찾을 글자 모음({@code ResourceBundle} 기본 이름). 비면 앱의 설정 글자 모음이다. 다른 모듈은 제 모음을 같이 싣는다
 * @param fields 항목(폼 순서)
 */
public record SettingsSection(
        String id,
        String titleKey,
        String icon,
        int order,
        String source,
        Optional<String> texts,
        List<SettingField> fields) {
    public SettingsSection {
        requireText(id, "id");
        requireText(titleKey, "titleKey");
        requireText(icon, "icon");
        requireText(source, "source");
        Objects.requireNonNull(texts, "texts");
        fields = List.copyOf(fields);
    }

    /** 항목만 바꾼 새 섹션. */
    public SettingsSection withFields(List<SettingField> replaced) {
        return new SettingsSection(id, titleKey, icon, order, source, texts, replaced);
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " 가 비어 있다");
        }
    }
}
