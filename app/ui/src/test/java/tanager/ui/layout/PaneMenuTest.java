package tanager.ui.layout;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ShellChoices;
import tanager.application.port.out.OpenPlacement;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.layout.Direction;
import tanager.domain.layout.LayoutNode;
import tanager.domain.layout.Orientation;
import tanager.domain.layout.Rect;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.ui.keys.Keymap;
import tanager.ui.keys.LayoutAction;

class PaneMenuTest {
    private static final Rect AREA = new Rect(0, 0, 800, 600);
    private static final int GAP = 6;
    private static final PaneId P1 = new PaneId("p1");
    private static final PaneId P2 = new PaneId("p2");
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellProfile CMD = profile("cmd", ShellKind.CMD, WIN);
    private static final ShellProfile POWERSHELL = profile("powershell", ShellKind.WINDOWS_POWERSHELL, WIN);
    private static final ShellProfile UBUNTU =
            profile("wsl:Ubuntu", ShellKind.BASH, new ShellEnvironment.Wsl("Ubuntu"));
    private static final List<ShellProfile> ALL = List.of(UBUNTU, POWERSHELL, CMD);
    private static final ShellChoices CHOICES = new ShellChoices(ALL, Optional.of(POWERSHELL.id()));

    private static ShellProfile profile(String id, ShellKind kind, ShellEnvironment env) {
        return new ShellProfile(
                new ProfileId(id), id, kind, env, new LaunchTemplate(id + ".exe", List.of()), IntegrationMode.NONE);
    }

    private static final LayoutNode ONE = new LayoutNode.Leaf(P1);
    // p1 | p2
    private static final LayoutNode TWO =
            ONE.split(P1, Orientation.ROW, P2).value().orElseThrow();

    private static PaneMenu.Submenu submenu(List<PaneMenu.Entry> entries, String label) {
        return entries.stream()
                .filter(PaneMenu.Submenu.class::isInstance)
                .map(PaneMenu.Submenu.class::cast)
                .filter(sub -> sub.label().equals(label))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("메뉴 순서: 분할 ▸ · 셸 골라 열기 ▸ · 교환 ▸ · 새 탭으로 옮기기 · 다른 셸로 다시 열기 ▸ · 기본 셸로 지정 · 닫기(테스트 언어는 한국어)")
    void order() {
        // when
        List<PaneMenu.Entry> entries = PaneMenu.entries(TWO, P1, AREA, GAP, Optional.of(CMD), ALL);

        // then
        assertThat(entries).hasSize(7);
        assertThat(entries.get(0)).isEqualTo(submenu(entries, "분할"));
        assertThat(entries.get(1)).isEqualTo(group(entries, "셸 골라 열기 (Ctrl+Shift+Space)"));
        assertThat(entries.get(2)).isEqualTo(submenu(entries, "교환"));
        assertThat(entries.get(3)).isEqualTo(new PaneMenu.Item("새 탭으로 옮기기", true, new PaneMenu.Command.ToNewTab()));
        assertThat(entries.get(4)).isEqualTo(submenu(entries, "다른 셸로 다시 열기"));
        assertThat(entries.get(5))
                .isEqualTo(new PaneMenu.Item("기본 셸로 지정", true, new PaneMenu.Command.MakeDefault(CMD)));
        assertThat(entries.get(6))
                .isEqualTo(new PaneMenu.Item(
                        "창 닫기 (Ctrl+Shift+W)", true, new PaneMenu.Command.Act(new LayoutAction.Close())));
    }

    private static PaneMenu.Group group(List<PaneMenu.Entry> entries, String label) {
        return entries.stream()
                .filter(PaneMenu.Group.class::isInstance)
                .map(PaneMenu.Group.class::cast)
                .filter(group -> group.label().equals(label))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("분할 ▸ 위 · 아래 · 왼쪽 · 오른쪽 — 아래 · 오른쪽은 키와 같은 분할, 위 · 왼쪽은 앞쪽에 분할")
    void splitSubmenu() {
        // when
        PaneMenu.Submenu split = submenu(PaneMenu.entries(ONE, P1, AREA, GAP, Optional.of(CMD), ALL), "분할");

        // then
        assertThat(split.enabled()).isTrue();
        assertThat(split.items())
                .containsExactly(
                        new PaneMenu.Item("위", true, new PaneMenu.Command.SplitBefore(Orientation.COLUMN)),
                        new PaneMenu.Item(
                                "아래 (Alt+Shift+-)",
                                true,
                                new PaneMenu.Command.Act(new LayoutAction.Split(Orientation.COLUMN))),
                        new PaneMenu.Item("왼쪽", true, new PaneMenu.Command.SplitBefore(Orientation.ROW)),
                        new PaneMenu.Item(
                                "오른쪽 (Alt+Shift+=)",
                                true,
                                new PaneMenu.Command.Act(new LayoutAction.Split(Orientation.ROW))));
    }

    @Test
    @DisplayName("창 하나면 교환은 비활성이고 그 아래 방향도 모두 비활성")
    void swapDisabledForSinglePane() {
        // when
        PaneMenu.Submenu swap = submenu(PaneMenu.entries(ONE, P1, AREA, GAP, Optional.of(CMD), ALL), "교환");

        // then
        assertThat(swap.enabled()).isFalse();
        assertThat(swap.items()).allSatisfy(item -> assertThat(item.enabled()).isFalse());
    }

    @Test
    @DisplayName("p1 | p2 의 p1 에서 교환은 오른쪽만 활성(키 이름 포함), p2 에서는 왼쪽만")
    void swapEnabledTowardsNeighbor() {
        // when
        PaneMenu.Submenu fromLeft = submenu(PaneMenu.entries(TWO, P1, AREA, GAP, Optional.of(CMD), ALL), "교환");
        PaneMenu.Submenu fromRight = submenu(PaneMenu.entries(TWO, P2, AREA, GAP, Optional.of(CMD), ALL), "교환");

        // then
        assertThat(fromLeft.enabled()).isTrue();
        assertThat(fromLeft.items())
                .containsExactly(
                        new PaneMenu.Item("위", false, new PaneMenu.Command.Act(new LayoutAction.Swap(Direction.UP))),
                        new PaneMenu.Item("아래", false, new PaneMenu.Command.Act(new LayoutAction.Swap(Direction.DOWN))),
                        new PaneMenu.Item(
                                "왼쪽 (Ctrl+Alt+Shift+←)",
                                false,
                                new PaneMenu.Command.Act(new LayoutAction.Swap(Direction.LEFT))),
                        new PaneMenu.Item(
                                "오른쪽 (Ctrl+Alt+Shift+→)",
                                true,
                                new PaneMenu.Command.Act(new LayoutAction.Swap(Direction.RIGHT))));
        assertThat(fromRight.items()).extracting(PaneMenu.Item::enabled).containsExactly(false, false, true, false);
    }

    @Test
    @DisplayName("셸 골라 열기 ▸ 오른쪽에 · 아래에 · 새 탭에 — 각각 탐지한 모든 셸(환경이 달라도, 탐지 순서), 기본 셸에는 표시(#270)")
    void openWithAnyShell() {
        // when
        PaneMenu.Group open = group(
                PaneMenu.entries(ONE, P1, AREA, GAP, Optional.of(CMD), CHOICES, Keymap.defaults()),
                "셸 골라 열기 (Ctrl+Shift+Space)");

        // then
        assertThat(open.enabled()).isTrue();
        assertThat(open.submenus()).extracting(PaneMenu.Submenu::label).containsExactly("오른쪽에", "아래에", "새 탭에");
        assertThat(open.submenus().get(0).items())
                .containsExactly(
                        new PaneMenu.Item(
                                "wsl:Ubuntu", true, new PaneMenu.Command.OpenWith(OpenPlacement.RIGHT, UBUNTU)),
                        new PaneMenu.Item(
                                "powershell (기본)",
                                true,
                                new PaneMenu.Command.OpenWith(OpenPlacement.RIGHT, POWERSHELL)),
                        new PaneMenu.Item("cmd", true, new PaneMenu.Command.OpenWith(OpenPlacement.RIGHT, CMD)));
        assertThat(open.submenus().get(1).items())
                .extracting(PaneMenu.Item::command)
                .containsExactly(
                        new PaneMenu.Command.OpenWith(OpenPlacement.DOWN, UBUNTU),
                        new PaneMenu.Command.OpenWith(OpenPlacement.DOWN, POWERSHELL),
                        new PaneMenu.Command.OpenWith(OpenPlacement.DOWN, CMD));
        assertThat(open.submenus().get(2).items())
                .extracting(PaneMenu.Item::command)
                .containsExactly(
                        new PaneMenu.Command.OpenWith(OpenPlacement.NEW_TAB, UBUNTU),
                        new PaneMenu.Command.OpenWith(OpenPlacement.NEW_TAB, POWERSHELL),
                        new PaneMenu.Command.OpenWith(OpenPlacement.NEW_TAB, CMD));
    }

    @Test
    @DisplayName("셸 골라 열기는 이 창의 셸을 몰라도(선택 화면 · 기동 중) 쓸 수 있다")
    void openWithWhileShellUnknown() {
        // when
        PaneMenu.Group open = group(
                PaneMenu.entries(ONE, P1, AREA, GAP, Optional.empty(), CHOICES, Keymap.defaults()),
                "셸 골라 열기 (Ctrl+Shift+Space)");

        // then
        assertThat(open.enabled()).isTrue();
    }

    @Test
    @DisplayName("다른 셸로 다시 열기 ▸ 는 이 창의 셸을 뺀 모든 셸(다른 환경 포함, 탐지 순서)이다(#270)")
    void reopenWithOtherShells() {
        // when
        PaneMenu.Submenu reopen = submenu(
                PaneMenu.entries(ONE, P1, AREA, GAP, Optional.of(UBUNTU), CHOICES, Keymap.defaults()), "다른 셸로 다시 열기");

        // then
        assertThat(reopen.enabled()).isTrue();
        assertThat(reopen.items())
                .containsExactly(
                        new PaneMenu.Item("powershell (기본)", true, new PaneMenu.Command.ReopenWith(POWERSHELL)),
                        new PaneMenu.Item("cmd", true, new PaneMenu.Command.ReopenWith(CMD)));
    }

    @Test
    @DisplayName("이 창의 셸을 모르면(선택 화면 · 기동 중) 다른 셸로 다시 열기 · 기본 셸로 지정은 비활성")
    void reopenAndMakeDefaultDisabledWhileUnknown() {
        // when
        List<PaneMenu.Entry> entries =
                PaneMenu.entries(ONE, P1, AREA, GAP, Optional.empty(), CHOICES, Keymap.defaults());
        PaneMenu.Submenu reopen = submenu(entries, "다른 셸로 다시 열기");

        // then
        assertThat(reopen.enabled()).isFalse();
        assertThat(reopen.items()).isEmpty();
        assertThat(entries.get(5)).isEqualTo(new PaneMenu.Item("기본 셸로 지정", false, new PaneMenu.Command.Nothing()));
    }

    @Test
    @DisplayName("이 창의 셸이 이미 기본 셸이면 기본 셸로 지정은 비활성, 아니면 그 셸을 기본으로 지정한다")
    void makeDefaultFollowsCurrentShell() {
        // when
        List<PaneMenu.Entry> onDefault =
                PaneMenu.entries(ONE, P1, AREA, GAP, Optional.of(POWERSHELL), CHOICES, Keymap.defaults());
        List<PaneMenu.Entry> onOther =
                PaneMenu.entries(ONE, P1, AREA, GAP, Optional.of(UBUNTU), CHOICES, Keymap.defaults());

        // then
        assertThat(onDefault.get(5))
                .isEqualTo(new PaneMenu.Item("기본 셸로 지정", false, new PaneMenu.Command.MakeDefault(POWERSHELL)));
        assertThat(onOther.get(5))
                .isEqualTo(new PaneMenu.Item("기본 셸로 지정", true, new PaneMenu.Command.MakeDefault(UBUNTU)));
    }

    @Test
    @DisplayName("없는 창이면 빈 메뉴(닫힌 창의 늦은 우클릭)")
    void unknownPane() {
        // when
        List<PaneMenu.Entry> entries = PaneMenu.entries(ONE, new PaneId("p9"), AREA, GAP, Optional.of(CMD), ALL);

        // then
        assertThat(entries).isEmpty();
    }

    @Test
    @DisplayName("새 탭으로 옮기기(#181, FR-LAY-10)는 탭의 유일한 창이면 흐리게 보이고 툴팁이 이유를 알린다(#332)")
    void toNewTabDisabledForSolePane() {
        // when
        List<PaneMenu.Entry> sole = PaneMenu.entries(ONE, P1, AREA, GAP, Optional.of(CMD), ALL);
        List<PaneMenu.Entry> two = PaneMenu.entries(TWO, P2, AREA, GAP, Optional.of(CMD), ALL);

        // then
        assertThat(sole.get(3))
                .isEqualTo(new PaneMenu.Item(
                        "새 탭으로 옮기기", false, new PaneMenu.Command.ToNewTab(), Optional.of("이 탭에 창이 하나뿐이라 옮길 필요가 없습니다")));
        assertThat(two.get(3)).isEqualTo(new PaneMenu.Item("새 탭으로 옮기기", true, new PaneMenu.Command.ToNewTab()));
    }
}
