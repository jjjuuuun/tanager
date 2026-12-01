package tanager.application.port.out;

import java.util.Objects;

/**
 * 외관 설정(config {@code appearance}). 모서리 반경({@code cornerRadius})은 테마 토큰이 정하므로 읽지 않는다.
 *
 * @param theme 테마
 * @param animations 전환 효과
 * @param language 화면 글자 언어(#302) — 시작할 때만 읽는다
 */
public record AppearanceConfig(ThemeMode theme, AnimationMode animations, UiLanguage language) {
    private static final AppearanceConfig DEFAULTS =
            new AppearanceConfig(ThemeMode.SYSTEM, AnimationMode.AUTO, UiLanguage.SYSTEM);

    public AppearanceConfig {
        Objects.requireNonNull(theme, "theme");
        Objects.requireNonNull(animations, "animations");
        Objects.requireNonNull(language, "language");
    }

    /** 언어는 시스템을 따르는 외관 설정. */
    public AppearanceConfig(ThemeMode theme, AnimationMode animations) {
        this(theme, animations, UiLanguage.SYSTEM);
    }

    /** SDD §9.3 의 기본값: SYSTEM · AUTO · 언어 SYSTEM. */
    public static AppearanceConfig defaults() {
        return DEFAULTS;
    }
}
