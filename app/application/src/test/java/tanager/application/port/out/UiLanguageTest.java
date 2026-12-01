package tanager.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 화면 언어 선택(config {@code appearance.language}, #302) — 시작할 때 화면 글자의 Locale 을 정한다. */
class UiLanguageTest {

    @Test
    @DisplayName("SYSTEM 은 시스템 표시 언어를 그대로 쓴다")
    void systemFollowsOs() {
        // then
        assertThat(UiLanguage.SYSTEM.locale(Locale.JAPAN)).isEqualTo(Locale.JAPAN);
        assertThat(UiLanguage.SYSTEM.locale(Locale.KOREA)).isEqualTo(Locale.KOREA);
    }

    @Test
    @DisplayName("EN · KO 는 시스템 언어와 상관없이 영어 · 한국어다")
    void explicitLanguages() {
        // then
        assertThat(UiLanguage.EN.locale(Locale.KOREA)).isEqualTo(Locale.ENGLISH);
        assertThat(UiLanguage.KO.locale(Locale.US)).isEqualTo(Locale.KOREAN);
    }

    @Test
    @DisplayName("기본값은 SYSTEM 이고, 언어를 주지 않은 외관 설정도 SYSTEM 이다")
    void defaultIsSystem() {
        // then
        assertThat(AppearanceConfig.defaults().language()).isEqualTo(UiLanguage.SYSTEM);
        assertThat(new AppearanceConfig(ThemeMode.DARK, AnimationMode.OFF).language())
                .isEqualTo(UiLanguage.SYSTEM);
    }
}
