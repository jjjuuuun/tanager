package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 상세의 동작 버튼은 패널 폭에 따라 모양만 바뀌고 늘 한 줄이다(#217, ADR-0006 개정 #203). */
class ActionLayoutTest {

    @Test
    @DisplayName("240 미만은 [입력] + 아이콘, 기본은 [/이름 입력] + 아이콘, 360 이상은 글자 버튼 셋")
    void byPanelWidth() {
        // then
        assertThat(ActionLayout.of(200)).isEqualTo(ActionLayout.COMPACT);
        assertThat(ActionLayout.of(239)).isEqualTo(ActionLayout.COMPACT);
        assertThat(ActionLayout.of(240)).isEqualTo(ActionLayout.ICONS);
        assertThat(ActionLayout.of(359)).isEqualTo(ActionLayout.ICONS);
        assertThat(ActionLayout.of(360)).isEqualTo(ActionLayout.TEXT);
        assertThat(ActionLayout.of(400)).isEqualTo(ActionLayout.TEXT);
    }

    @Test
    @DisplayName("설명은 패널 폭 360 이상에서만 이름 옆에 보인다")
    void descriptionOnlyWhenWide() {
        // then
        assertThat(ActionLayout.showsDescription(359)).isFalse();
        assertThat(ActionLayout.showsDescription(360)).isTrue();
    }
}
