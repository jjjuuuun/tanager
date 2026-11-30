package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.KeyConfig;
import tanager.ui.keys.Keymap;

/** 패널 토글 ◧ ◨ 의 모양 · 툴팁(#273, ADR-0006 개정 창 구성 A "패널 토글"). 켜짐 = 채운 아이콘 + select 바탕, 꺼짐 = 윤곽선만. */
class PanelToggleTest {

    @Test
    @DisplayName("사이드바가 보이면 채운 아이콘 · select 바탕이고 툴팁은 '사이드바 숨기기 (Ctrl+Shift+E)'")
    void sidebarShown() {
        // when
        PanelToggle.Look look = PanelToggle.look(PanelToggle.Side.SIDEBAR, true, Keymap.defaults());

        // then
        assertThat(look.filled()).isTrue();
        assertThat(look.tooltip()).isEqualTo("사이드바 숨기기 (Ctrl+Shift+E)");
    }

    @Test
    @DisplayName("도구함이 숨으면 윤곽선만이고 툴팁은 '도구함 보이기 (Ctrl+Shift+K)'")
    void toolkitHidden() {
        // when
        PanelToggle.Look look = PanelToggle.look(PanelToggle.Side.TOOLKIT, false, Keymap.defaults());

        // then
        assertThat(look.filled()).isFalse();
        assertThat(look.tooltip()).isEqualTo("도구함 보이기 (Ctrl+Shift+K)");
    }

    @Test
    @DisplayName("툴팁의 키는 지금 키 표를 따르고, 키가 없으면 이름만이다")
    void tooltipFollowsKeymap() {
        // given: 사이드바 키를 다른 동작이 가져갔다
        Keymap keymap = Keymap.resolve(
                        Keymap.defaults(), new KeyConfig(Optional.empty(), Map.of("tree.search", "ctrl shift E")))
                .keymap();

        // when
        PanelToggle.Look look = PanelToggle.look(PanelToggle.Side.SIDEBAR, false, keymap);

        // then
        assertThat(look.tooltip()).isEqualTo("사이드바 보이기");
    }
}
