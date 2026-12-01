package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.ThemeColors;

/**
 * 왼쪽 레일 48(#273, ADR-0006 개정 창 구성 A "활동 레일" · #287). 레일 아이콘 · 단축키 · 보기 메뉴가 같은 동작을 부르고, 켜짐 표시는 사이드바가
 * 보이는 화면을 따른다.
 */
class ActivityRailTest {
    private final List<String> calls = new ArrayList<>();
    private LookAndFeel previous;

    @BeforeEach
    void installTheme() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private ActivityRail rail() {
        return new ActivityRail(new ActivityRail.Actions() {
            @Override
            public void toggleSidebar() {
                calls.add("sidebar");
            }

            @Override
            public void toggleToolkit() {
                calls.add("toolkit");
            }

            @Override
            public void gear(JComponent invoker) {
                calls.add("gear");
            }
        });
    }

    @Test
    @DisplayName("레일은 폭 48 · header 바탕이고, 작업 폴더 · 도구함 · ⚙ 를 누르면 그 동작을 부른다 — 버튼은 포커스를 받지 않는다")
    void railButtonsCallActions() {
        // given
        ActivityRail rail = rail();

        // when
        rail.foldersButton().doClick();
        rail.toolkitButton().doClick();
        rail.gearButton().doClick();

        // then
        assertThat(calls).containsExactly("sidebar", "toolkit", "gear");
        assertThat(rail.component().getPreferredSize().width).isEqualTo(48);
        assertThat(rail.component().getBackground()).isEqualTo(ThemeColors.get(ColorToken.HEADER));
        assertThat(rail.foldersButton().isFocusable()).isFalse();
        assertThat(rail.gearButton().getToolTipText()).isEqualTo("설정");
    }

    @Test
    @DisplayName("켜진 패널의 레일 아이콘에 표시가 붙는다(왼쪽 2px accent 막대)")
    void railMarksShownPanels() {
        // given
        ActivityRail rail = rail();

        // when
        rail.shown(true, false);

        // then
        assertThat(rail.foldersButton().isSelected()).isTrue();
        assertThat(rail.toolkitButton().isSelected()).isFalse();
    }
}
