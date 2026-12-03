package tanager.ui.i18n;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 화면 글자 번들 고르기와 형식(#136). 테스트 JVM 은 한국어로 고정돼 있다(app/ui/build.gradle.kts). */
class MessagesTest {

    @Test
    @DisplayName("한국어 언어면 한국어, 영어 · 다른 언어면 영어 번들이다")
    void languageChoosesBundle() {
        assertThat(Messages.of(Locale.KOREA).text(Msg.PANE_STARTING)).isEqualTo("셸을 시작하는 중…");
        assertThat(Messages.of(Locale.US).text(Msg.PANE_STARTING)).isEqualTo("Starting shell…");
        assertThat(Messages.of(Locale.JAPAN).text(Msg.PANE_STARTING)).isEqualTo("Starting shell…");
    }

    @Test
    @DisplayName("영어를 고르면 JVM 기본 언어(한국어) 번들로 넘어가지 않는다")
    void englishDoesNotFallBackToDefaultLocale() {
        assertThat(Locale.getDefault(Locale.Category.DISPLAY).getLanguage()).isEqualTo("ko");
        assertThat(Messages.of(Locale.ENGLISH).text(Msg.MENU_COPY_PATH)).isEqualTo("Copy path");
    }

    @Test
    @DisplayName("도구함 안내는 트리에 없는 세션이 아니라 폴더 · 대화를 고르라고 한다(#352)")
    void toolkitHintNamesWhatTheTreeHas() {
        assertThat(Messages.of(Locale.KOREA).text(Msg.TOOLKIT_NO_TARGET)).isEqualTo("사이드바에서 폴더나 대화를 고르면 그 경로의 도구가 보인다");
        assertThat(Messages.of(Locale.US).text(Msg.TOOLKIT_NO_TARGET))
                .isEqualTo("Pick a folder or conversation in the sidebar to see its tools");
    }

    @Test
    @DisplayName("기본 번들은 JVM 의 표시 언어로 고른다")
    void defaultFollowsDisplayLocale() {
        assertThat(Msg.PANE_STARTING.text()).isEqualTo("셸을 시작하는 중…");
    }

    @Test
    @DisplayName("요일은 번들에서 온다 — 설치본 런타임에는 JDK 의 한국어 요일(jdk.localedata)이 없다(#366)")
    void weekdaysComeFromBundle() {
        assertThat(Arrays.stream(DayOfWeek.values()).map(Messages.of(Locale.KOREA)::weekday))
                .containsExactly("월", "화", "수", "목", "금", "토", "일");
        assertThat(Arrays.stream(DayOfWeek.values()).map(Messages.of(Locale.US)::weekday))
                .containsExactly("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun");
    }

    @Test
    @DisplayName("숫자 인자에 자리 구분 쉼표를 붙이지 않는다")
    void numbersAreNotGrouped() {
        assertThat(Messages.of(Locale.US).text(Msg.PANE_EXIT_CODE, -1073741510)).isEqualTo("Exit code -1073741510");
        assertThat(Messages.of(Locale.KOREA).text(Msg.PANE_EXIT_CODE, 1234)).isEqualTo("종료 코드 1234");
    }

    @Test
    @DisplayName("작은따옴표가 든 문장도 인자가 제자리에 들어간다")
    void apostrophesSurviveFormatting() {
        assertThat(Messages.of(Locale.KOREA).text(Msg.FORGET_CONFIRM, "api"))
                .isEqualTo("'api' 의 기록을 지울까요? 고정 · 별칭도 함께 사라진다.");
        assertThat(Messages.of(Locale.US).text(Msg.FORGET_CONFIRM, "api")).startsWith("Remove 'api' ");
    }
}
