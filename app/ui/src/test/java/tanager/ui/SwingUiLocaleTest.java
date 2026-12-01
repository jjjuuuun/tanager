package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import javax.swing.JComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;

/** 시작할 때 고른 화면 언어(#302)를 화면 글자 · Swing 기본 대화 상자에 쓴다 — JVM 기본값을 바꾸므로 끝나면 되돌린다. */
class SwingUiLocaleTest {
    private Locale display;
    private Locale format;
    private Locale swing;

    @BeforeEach
    void remember() {
        display = Locale.getDefault(Locale.Category.DISPLAY);
        format = Locale.getDefault(Locale.Category.FORMAT);
        swing = JComponent.getDefaultLocale();
    }

    @AfterEach
    void restore() {
        Locale.setDefault(Locale.Category.DISPLAY, display);
        JComponent.setDefaultLocale(swing);
    }

    @Test
    @DisplayName("English 를 고르면 표시 언어 · Swing 컴포넌트 기본 언어가 영어가 되고 숫자 · 날짜 형식 언어는 그대로다")
    void englishOnKoreanSystem() {
        // when
        SwingUi.useLocale(Locale.ENGLISH);

        // then
        assertThat(Locale.getDefault(Locale.Category.DISPLAY)).isEqualTo(Locale.ENGLISH);
        assertThat(JComponent.getDefaultLocale()).isEqualTo(Locale.ENGLISH);
        assertThat(Locale.getDefault(Locale.Category.FORMAT)).isEqualTo(format);
        assertThat(Messages.of(Locale.getDefault(Locale.Category.DISPLAY)).text(Msg.DIALOG_CANCEL))
                .isEqualTo("Cancel");
    }

    @Test
    @DisplayName("한국어를 고르면 표시 언어가 한국어다")
    void korean() {
        // when
        SwingUi.useLocale(Locale.KOREAN);

        // then
        assertThat(Locale.getDefault(Locale.Category.DISPLAY)).isEqualTo(Locale.KOREAN);
        assertThat(Messages.of(Locale.getDefault(Locale.Category.DISPLAY)).text(Msg.DIALOG_CANCEL))
                .isEqualTo("취소");
    }
}
