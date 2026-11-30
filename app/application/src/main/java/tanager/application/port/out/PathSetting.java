package tanager.application.port.out;

import java.util.List;
import java.util.Objects;

/**
 * 설정 {@code toolkit.paths.<공급자>} 의 값 하나(#251). 원문 그대로다 — 변수({@code ${home}} 등)를 풀고 그 환경의 경로로 읽는 일은 공급자가 한다.
 * 키와 값의 뜻은 공급자가 정한다({@link ToolkitProvider#pathKeys()}).
 */
public sealed interface PathSetting {

    /** 원문 목록(값 하나면 그 하나). */
    List<String> values();

    /** 경로 · 이름 하나. 불변식: 비어 있지 않다. */
    record Single(String raw) implements PathSetting {
        public Single {
            Objects.requireNonNull(raw, "raw");
            if (raw.isBlank()) {
                throw new IllegalArgumentException("위치 값이 비어 있다");
            }
        }

        @Override
        public List<String> values() {
            return List.of(raw);
        }
    }

    /** 경로 여러 개(파일 순서). 불변식: 원소가 비어 있지 않다. */
    record Multiple(List<String> raw) implements PathSetting {
        public Multiple {
            raw = List.copyOf(raw);
            for (String value : raw) {
                if (value.isBlank()) {
                    throw new IllegalArgumentException("위치 값이 비어 있다");
                }
            }
        }

        @Override
        public List<String> values() {
            return raw;
        }
    }

    /** 공급자가 정한 키의 값 모양 — 저장소가 읽을 때 형식을 본다. */
    enum Shape {
        /** 그 환경의 절대 경로 하나(변수를 쓸 수 있다). */
        PATH,
        /** 절대 경로 목록. */
        PATHS,
        /** 폴더 이름 하나(구분자 · {@code .} · {@code ..} 없음). */
        NAME
    }
}
