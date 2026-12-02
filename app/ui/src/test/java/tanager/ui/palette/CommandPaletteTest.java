package tanager.ui.palette;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.swing.Action;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ThemeMode;
import tanager.ui.chrome.AppMenus;
import tanager.ui.chrome.SidebarView;
import tanager.ui.keys.Keymap;
import tanager.ui.tabs.TitleSearch;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.Spacing;

/**
 * 명령 팔레트(#275, ADR-0006 개정 창 구성 A "찾기 상자 (한 곳)"). 가운데 찾기 상자에 {@code >} 로 시작하는 글자를 치면 상자 아래에 명령 목록이 뜨고,
 * ↑ ↓ 로 고르고 Enter 로 실행, Esc 로 닫는다. headless 라 팝업을 화면에 띄우지 않고 목록 상태를 본다.
 */
class CommandPaletteTest {
    private static final AppMenus.State STATE =
            new AppMenus.State(Optional.of(SidebarView.FOLDERS), true, ThemeMode.SYSTEM);

    private final List<AppMenus.Command> menuRan = new ArrayList<>();
    private final TestCommandContributor extra = new TestCommandContributor();
    private final List<String> left = new ArrayList<>();
    private LookAndFeel previous;
    private JTextField field;
    private CommandPalette palette;

    @BeforeEach
    void setUp() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
        field = new JTextField();
        // MainWindow 와 같이 잇는다: 찾기 상자가 > 뒤 글자를 팔레트로 넘긴다
        TitleSearch search = new TitleSearch(field, Keymap.defaults());
        CommandContributor menus = () -> MenuCommands.of(AppMenus.menus(Keymap.defaults(), STATE), menuRan::add);
        palette = new CommandPalette(field, List.of(menus, extra), () -> left.add("leave"));
        search.onCommand(palette::typed);
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private void press(String key) {
        Object name = field.getInputMap().get(KeyStroke.getKeyStroke(key));
        Action action = field.getActionMap().get(name);
        action.actionPerformed(new ActionEvent(field, ActionEvent.ACTION_PERFORMED, key));
    }

    private List<String> labels() {
        return palette.shown().stream().map(PaletteCommand::label).toList();
    }

    @Test
    @DisplayName("> 만 넣으면(Ctrl+Shift+P) 명령 목록이 모두 보이고 첫 줄이 골라져 있다")
    void markAloneShowsAllCommands() {
        // when
        field.setText(">");

        // then
        assertThat(palette.showing()).isTrue();
        assertThat(labels()).contains("오른쪽으로 분할", "설정…", "키보드 단축키…", TestCommandContributor.LABEL);
        assertThat(palette.selected()).isZero();
    }

    @Test
    @DisplayName(">분할 이면 오른쪽으로 분할 · 아래로 분할 이 보이고 Enter 로 실행한다")
    void splitQueryRunsWithEnter() {
        // given
        field.setText(">분할");

        // when
        press("ENTER");

        // then
        assertThat(labels()).startsWith("오른쪽으로 분할", "아래로 분할");
        assertThat(menuRan).hasSize(1);
        assertThat(menuRan.getFirst()).isInstanceOf(AppMenus.Command.Run.class);
        assertThat(field.getText()).isEmpty();
        assertThat(palette.showing()).isFalse();
        assertThat(left).containsExactly("leave");
    }

    @Test
    @DisplayName("↓ ↑ 로 고른 줄을 옮기고(끝에서 멈춤) Enter 는 고른 명령을 실행한다")
    void arrowsMoveSelection() {
        // given
        field.setText(">분할");

        // when
        press("DOWN");
        press("DOWN");
        press("UP");
        press("DOWN");

        // then
        assertThat(palette.selected()).isEqualTo(1);
        press("ENTER");
        assertThat(menuRan).hasSize(1);
    }

    @Test
    @DisplayName("다른 모듈이 더한 명령(테스트 기여자)도 이름 · 별칭으로 찾고 실행한다")
    void contributedCommandIsListedAndRuns() {
        // given
        field.setText(">beep");

        // when
        press("ENTER");

        // then
        assertThat(extra.ran).containsExactly(TestCommandContributor.ID);
    }

    @Test
    @DisplayName("방금 쓴 명령은 다음에 열 때 맨 위에 온다")
    void recentlyUsedFirst() {
        // given
        field.setText(">beep");
        press("ENTER");

        // when
        field.setText(">");

        // then
        assertThat(palette.shown().getFirst().id()).isEqualTo(TestCommandContributor.ID);
    }

    @Test
    @DisplayName("Esc 는 목록을 닫고 찾기 칸의 원래 Esc(글자 지우기)도 한다")
    void escapeCloses() {
        // given
        List<String> escaped = new ArrayList<>();
        JTextField own = new JTextField();
        own.getInputMap().put(KeyStroke.getKeyStroke("ESCAPE"), "sidebar.escape");
        own.getActionMap().put("sidebar.escape", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                escaped.add("escape");
                own.setText("");
            }
        });
        field = own;
        palette = new CommandPalette(own, List.of(extra), () -> {});
        own.setText(">삑");
        palette.typed("삑");

        // when
        press("ESCAPE");

        // then
        assertThat(palette.showing()).isFalse();
        assertThat(escaped).containsExactly("escape");
        assertThat(extra.ran).isEmpty();
    }

    @Test
    @DisplayName("> 를 지워 폴더 찾기로 돌아가면 목록을 닫는다")
    void leavingCommandModeHides() {
        // given
        field.setText(">분할");

        // when
        field.setText("proj");

        // then
        assertThat(palette.showing()).isFalse();
    }

    @Test
    @DisplayName("맞는 명령이 없으면 빈 목록이고 Enter 는 아무것도 실행하지 않는다")
    void noMatchDoesNothing() {
        // given
        field.setText(">없는명령");

        // when
        press("ENTER");

        // then
        assertThat(palette.shown()).isEmpty();
        assertThat(menuRan).isEmpty();
        assertThat(extra.ran).isEmpty();
    }

    @Test
    @DisplayName("줄의 오른쪽에 단축키 글자를 보인다")
    void rowShowsKeyOnTheRight() {
        // given
        field.setText(">beep");

        // when
        List<JLabel> row = palette.rowLabels(0);

        // then
        assertThat(row).extracting(JLabel::getText).containsExactly(TestCommandContributor.LABEL, "F9");
        assertThat(row.get(1).getHorizontalAlignment()).isEqualTo(JLabel.RIGHT);
    }

    @Test
    @DisplayName("목록 위아래 · 줄 좌우 · \"맞는 명령 없음\" 여백이 공통 기준 이상이다 — 글자가 팝업 테두리에 붙지 않는다(#306)")
    void paddingFollowsStandard() {
        // given
        field.setText(">beep");

        // when
        List<Insets> paddings = palette.paddings();

        // then
        Insets list = paddings.get(0);
        Insets row = paddings.get(1);
        Insets empty = paddings.get(2);
        assertThat(list.top).isEqualTo(Spacing.POPUP_Y.px());
        assertThat(list.bottom).isEqualTo(Spacing.POPUP_Y.px());
        assertThat(row)
                .isEqualTo(new Insets(Spacing.ROW_Y.px(), Spacing.ROW_X.px(), Spacing.ROW_Y.px(), Spacing.ROW_X.px()));
        assertThat(empty.left).isEqualTo(Spacing.ROW_X.px());
        assertThat(empty.top).isGreaterThanOrEqualTo(Spacing.POPUP_Y.px());
    }
}
