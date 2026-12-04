package tanager.ui.chrome;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
            public void press(SidebarView view) {
                calls.add(view.name());
            }

            @Override
            public void theme(JComponent invoker) {
                calls.add("theme");
            }
        });
    }

    @Test
    @DisplayName("레일은 폭 48 · header 바탕이고, 작업 폴더 · 도구함 · 산출물 · Claude 데이터 · 맨 아래 테마 버튼을 누르면 그 동작을 부른다 — 버튼은 포커스를 받지 않는다")
    void railButtonsCallActions() {
        // given
        ActivityRail rail = rail();

        // when
        for (SidebarView view : SidebarView.values()) {
            rail.button(view).doClick();
        }
        rail.themeButton().doClick();

        // then
        assertThat(calls).containsExactly("FOLDERS", "TOOLKIT", "ARTIFACTS", "DATA", "theme");
        assertThat(rail.component().getPreferredSize().width).isEqualTo(48);
        assertThat(rail.component().getBackground()).isEqualTo(ThemeColors.get(ColorToken.HEADER));
        assertThat(rail.button(SidebarView.FOLDERS).isFocusable()).isFalse();
        assertThat(rail.themeButton().getToolTipText()).isEqualTo("테마");
        assertThat(rail.usageButton().getToolTipText()).isEqualTo("Claude Code 사용률");
    }

    @Test
    @DisplayName("레일 아래쪽 묶음은 위에서부터 알림 → 사용률 → 테마다 — 알림 아이콘은 늘 있고 포커스를 받지 않는다(#391)")
    void bottomGroupOrder() {
        // given
        ActivityRail rail = rail();
        List<Component> children = List.of(rail.component().getComponents());

        // then
        int notice = children.indexOf(rail.noticeButton());
        assertThat(notice).isPositive();
        assertThat(children.indexOf(rail.usageButton())).isEqualTo(notice + 1);
        assertThat(children.indexOf(rail.themeButton())).isEqualTo(notice + 2);
        assertThat(children.getLast()).isSameAs(rail.themeButton());
        assertThat(rail.noticeButton().isFocusable()).isFalse();
    }

    @Test
    @DisplayName("테마 버튼 아이콘은 지금 테마를 나타낸다 — 다크면 달, 라이트면 해(#302)")
    void themeIconFollowsTheme() {
        // given
        ActivityRail rail = rail();

        // when · then
        rail.themeShown(true);
        assertThat(((ChromeIcon) rail.themeButton().getIcon()).shape()).isEqualTo(ChromeIcon.Shape.MOON);
        rail.themeShown(false);
        assertThat(((ChromeIcon) rail.themeButton().getIcon()).shape()).isEqualTo(ChromeIcon.Shape.SUN);
    }

    @Test
    @DisplayName("켜진 패널의 레일 아이콘에 표시가 붙는다(왼쪽 2px accent 막대)")
    void railMarksShownPanels() {
        // given
        ActivityRail rail = rail();

        // when
        rail.shown(Optional.of(SidebarView.ARTIFACTS));

        // then
        assertThat(rail.button(SidebarView.ARTIFACTS).isSelected()).isTrue();
        assertThat(rail.button(SidebarView.FOLDERS).isSelected()).isFalse();
        assertThat(rail.button(SidebarView.TOOLKIT).isSelected()).isFalse();

        // when
        rail.shown(Optional.empty());

        // then
        assertThat(rail.button(SidebarView.ARTIFACTS).isSelected()).isFalse();
    }
}
