package tanager.application.port.out;

import java.util.Locale;
import java.util.Objects;

/**
 * 화면 글자 언어(config {@code appearance.language}, #302 · ADR-0017 개정). 시작할 때 한 번 정한다 — 실행 중에 바꾸면 다시 시작해야 적용된다.
 * 파일에는 {@code system|en|ko} 를 대소문자 가리지 않고 쓴다.
 */
public enum UiLanguage {
    /** 시스템 표시 언어를 따른다(기본). */
    SYSTEM,
    /** 영어. */
    EN,
    /** 한국어. */
    KO;

    /** 이 선택으로 쓸 화면 Locale. {@code system} 은 시스템 표시 언어. */
    public Locale locale(Locale system) {
        Objects.requireNonNull(system, "system");
        return switch (this) {
            case SYSTEM -> system;
            case EN -> Locale.ENGLISH;
            case KO -> Locale.KOREAN;
        };
    }
}
