package tanager.ui.brand;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Dimension;
import java.awt.Rectangle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 제목 표시줄 왼쪽 로고 칸(ADR-0006 개정 시안 A): 폭 44, 로고 24×24 를 왼쪽 10 · 위 8 에. */
class TitleBarLogoTest {
    @Test
    @DisplayName("칸은 폭 44 · 제목 표시줄 높이로 고정이다")
    void size_fixedSlot() {
        // when
        TitleBarLogo logo = new TitleBarLogo(40);

        // then
        assertThat(logo.getPreferredSize()).isEqualTo(new Dimension(44, 40));
        assertThat(logo.getMinimumSize()).isEqualTo(new Dimension(44, 40));
        assertThat(logo.getMaximumSize()).isEqualTo(new Dimension(44, 40));
    }

    @Test
    @DisplayName("로고는 왼쪽 10 · 위 8 의 24×24 다")
    void logoBounds() {
        assertThat(TitleBarLogo.logoBounds()).isEqualTo(new Rectangle(10, 8, 24, 24));
    }
}
