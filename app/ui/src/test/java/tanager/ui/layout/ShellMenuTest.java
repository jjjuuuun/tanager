package tanager.ui.layout;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ShellChoices;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;

/** 셸 고르기 메뉴(#270) — 키(Ctrl+Shift+Space)로 여는 팝업과 이후 제목 표시줄 "+ ▾" 가 같이 쓴다. */
class ShellMenuTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellProfile UBUNTU = profile("wsl:Ubuntu", "Ubuntu", new ShellEnvironment.Wsl("Ubuntu"));
    private static final ShellProfile POWERSHELL = profile("powershell", "Windows PowerShell", WIN);
    private static final ShellProfile CMD = profile("cmd", "cmd", WIN);
    private static final ShellChoices CHOICES =
            new ShellChoices(List.of(UBUNTU, POWERSHELL, CMD), Optional.of(UBUNTU.id()));

    private static ShellProfile profile(String id, String name, ShellEnvironment env) {
        return new ShellProfile(
                new ProfileId(id), name, ShellKind.BASH, env, new LaunchTemplate(id, List.of()), IntegrationMode.NONE);
    }

    private static PaneMenu.Submenu sub(PaneMenu.Entry entry) {
        return (PaneMenu.Submenu) entry;
    }

    @Test
    @DisplayName("팝업: 새 탭에 ▸ · 오른쪽에 ▸ · 아래에 ▸ · 다른 셸로 다시 열기 ▸ · 기본 셸로 지정 ▸ 순서다")
    void popupOrder() {
        // when
        List<PaneMenu.Entry> entries = ShellMenu.popup(CHOICES, Optional.of(CMD));

        // then
        assertThat(entries)
                .extracting(entry -> sub(entry).label())
                .containsExactly("새 탭에", "오른쪽에", "아래에", "다른 셸로 다시 열기", "기본 셸로 지정");
    }

    @Test
    @DisplayName("새 탭에 ▸ 는 모든 셸을 탐지 순서로, 기본 셸에는 (기본) 을 붙인다")
    void newTabListsEveryShell() {
        // when
        PaneMenu.Submenu newTab = sub(ShellMenu.popup(CHOICES, Optional.of(CMD)).getFirst());

        // then
        assertThat(newTab.items())
                .containsExactly(
                        new PaneMenu.Item(
                                "Ubuntu (기본)", true, new PaneMenu.Command.OpenWith(OpenPlacement.NEW_TAB, UBUNTU)),
                        new PaneMenu.Item(
                                "Windows PowerShell",
                                true,
                                new PaneMenu.Command.OpenWith(OpenPlacement.NEW_TAB, POWERSHELL)),
                        new PaneMenu.Item("cmd", true, new PaneMenu.Command.OpenWith(OpenPlacement.NEW_TAB, CMD)));
    }

    @Test
    @DisplayName("기본 셸로 지정 ▸ 는 모든 셸이고 지금 기본 셸만 비활성이다")
    void makeDefaultSubmenu() {
        // when
        PaneMenu.Submenu makeDefault =
                sub(ShellMenu.popup(CHOICES, Optional.of(CMD)).get(4));

        // then
        assertThat(makeDefault.items())
                .containsExactly(
                        new PaneMenu.Item("Ubuntu (기본)", false, new PaneMenu.Command.MakeDefault(UBUNTU)),
                        new PaneMenu.Item("Windows PowerShell", true, new PaneMenu.Command.MakeDefault(POWERSHELL)),
                        new PaneMenu.Item("cmd", true, new PaneMenu.Command.MakeDefault(CMD)));
    }

    @Test
    @DisplayName("포커스 창의 셸을 모르면 다시 열기는 비활성, 나머지는 그대로 쓸 수 있다")
    void unknownCurrentShell() {
        // when
        List<PaneMenu.Entry> entries = ShellMenu.popup(CHOICES, Optional.empty());

        // then
        assertThat(sub(entries.get(3)).enabled()).isFalse();
        assertThat(sub(entries.get(0)).enabled()).isTrue();
        assertThat(sub(entries.get(4)).enabled()).isTrue();
    }

    @Test
    @DisplayName("탐지한 셸이 없으면 모든 하위 메뉴가 비활성이다")
    void noShells() {
        // when
        List<PaneMenu.Entry> entries = ShellMenu.popup(new ShellChoices(List.of(), Optional.empty()), Optional.empty());

        // then
        assertThat(entries).allSatisfy(entry -> assertThat(sub(entry).enabled()).isFalse());
    }
}
