package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.i18n.Messages;

/** 일 줄 오른쪽의 짧은 경과 시간(#378). */
class TaskElapsedTest {
    private static final Messages KO = Messages.of(Locale.KOREAN);
    private static final Messages EN = Messages.of(Locale.ENGLISH);

    @Test
    @DisplayName("1분 전에는 초, 1시간 전에는 분, 그 뒤는 시간 · 분으로 줄여 쓴다")
    void compactKorean() {
        assertThat(TaskElapsed.compact(Duration.ZERO, KO)).isEqualTo("0초");
        assertThat(TaskElapsed.compact(Duration.ofSeconds(59), KO)).isEqualTo("59초");
        assertThat(TaskElapsed.compact(Duration.ofSeconds(60), KO)).isEqualTo("1분");
        assertThat(TaskElapsed.compact(Duration.ofSeconds(3599), KO)).isEqualTo("59분");
        assertThat(TaskElapsed.compact(Duration.ofHours(1), KO)).isEqualTo("1시간 0분");
        assertThat(TaskElapsed.compact(Duration.ofMinutes(125), KO)).isEqualTo("2시간 5분");
    }

    @Test
    @DisplayName("영어 화면은 s · m · h 로 쓰고 큰 수에도 자리 구분 쉼표가 없다")
    void compactEnglish() {
        assertThat(TaskElapsed.compact(Duration.ofSeconds(42), EN)).isEqualTo("42s");
        assertThat(TaskElapsed.compact(Duration.ofMinutes(7), EN)).isEqualTo("7m");
        assertThat(TaskElapsed.compact(Duration.ofHours(1234).plusMinutes(3), EN))
                .isEqualTo("1234h 3m");
    }

    @Test
    @DisplayName("음수(시계 어긋남)는 0 으로 본다")
    void negativeIsZero() {
        assertThat(TaskElapsed.compact(Duration.ofSeconds(-5), KO)).isEqualTo("0초");
    }
}
