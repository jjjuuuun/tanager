package tanager.application.port.in;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsSection;

/**
 * 설정 창이 화면을 만드는 원본(#274, ADR-0006 개정 설정 창 S1 확장 모델) — 섹션과 항목의 읽기 전용 목록. 앱의 섹션과 모듈이 더한 섹션({@code
 * SettingsContributor})이 함께 있다. UI 는 이것만 보고 목록 · 찾기 · 폼을 만든다. 순수 · 빠르다 — 어느 스레드에서 불러도 된다.
 */
public interface SettingsRegistry {

    /** 목록 순서(order, 같으면 id)의 섹션들. */
    List<SettingsSection> sections();

    /** 키 경로의 항목. */
    Optional<SettingField> field(ConfigPath key);

    /**
     * 이름 · 설명 · JSON 키(점으로 이은 글자) · 별칭으로 찾는다(대소문자 무시). 섹션 제목이 걸리면 그 섹션의 항목은 모두, 아니면 걸린 항목만 담고, 걸린
     * 항목이 없는 섹션은 뺀다. 빈 글자면 모든 섹션 · 항목을 강조 없이 돌려준다.
     *
     * @param texts 글자 키의 화면 글자(화면 언어) — 레지스트리는 글자를 모른다
     */
    List<SectionMatch> search(String query, SettingsTexts texts);

    /** 섹션 글자 모음의 키 → 화면 글자. */
    @FunctionalInterface
    interface SettingsTexts {
        String text(SettingsSection section, String key);
    }

    /** 글자 안의 걸린 범위 [start, end). */
    record TextRange(int start, int end) {
        public TextRange {
            if (start < 0 || end < start) {
                throw new IllegalArgumentException("범위가 틀렸다: " + start + ", " + end);
            }
        }
    }

    /** 찾기에 남은 섹션과 강조할 제목 범위 · 항목들. */
    record SectionMatch(SettingsSection section, List<TextRange> titleHits, List<FieldMatch> fields) {
        public SectionMatch {
            Objects.requireNonNull(section, "section");
            titleHits = List.copyOf(titleHits);
            fields = List.copyOf(fields);
        }
    }

    /** 찾기에 남은 항목과 강조할 이름 범위. */
    record FieldMatch(SettingField field, List<TextRange> labelHits) {
        public FieldMatch {
            Objects.requireNonNull(field, "field");
            labelHits = List.copyOf(labelHits);
        }
    }
}
