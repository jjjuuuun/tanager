package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.OpenChoices;
import tanager.domain.history.ConversationId;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.VisitedDirectory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.PaneId;
import tanager.ui.i18n.Msg;

/** 노드의 열기 메뉴 항목(순수, #91, SDD §8.4). */
class OpenMenuTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellProfile WSL_U = profile("wsl:U", "Ubuntu", new ShellEnvironment.Wsl("U"));
    private static final ShellProfile POWERSHELL = profile("powershell", "Windows PowerShell", WIN);
    private static final ShellProfile CMD = profile("cmd", "명령 프롬프트", WIN);
    private static final WorkspacePath WORK =
            WorkspacePath.of(WIN, "C:\\work").value().orElseThrow();
    private static final MenuTarget FOLDER = new MenuTarget.Folder(WORK, Optional.empty());

    private static ShellProfile profile(String id, String name, ShellEnvironment env) {
        return new ShellProfile(
                new ProfileId(id), name, ShellKind.CMD, env, new LaunchTemplate("x", List.of()), IntegrationMode.NONE);
    }

    @Test
    @DisplayName("열 수 있는 폴더: 여기서 열기 ▸ 오른쪽 · 아래, 다른 프로파일로 열기 ▸ 후보 셸들")
    void folderWithChoices() {
        // when
        List<MenuEntry> entries =
                OpenMenu.entries(FOLDER, new OpenChoices(Optional.of(CMD), List.of(WSL_U, POWERSHELL)));

        // then
        Submenu here = (Submenu) entries.get(0);
        assertThat(here.enabled()).isTrue();
        assertThat(here.items())
                .extracting(MenuItem::action)
                .containsExactly(MenuAction.OPEN_RIGHT, MenuAction.OPEN_DOWN);
        Submenu other = (Submenu) entries.get(1);
        assertThat(other.enabled()).isTrue();
        assertThat(other.items()).extracting(MenuItem::label).containsExactly("Ubuntu", "Windows PowerShell");
        assertThat(other.items())
                .extracting(MenuItem::profile)
                .containsExactly(Optional.of(WSL_U.id()), Optional.of(POWERSHELL.id()));
        assertThat(other.items()).allMatch(item -> item.action() == MenuAction.OPEN_WITH);
    }

    @Test
    @DisplayName("다른 프로파일 후보가 없으면(WSL 홈) 그 메뉴만 비활성이고 이유가 있다")
    void noOtherProfiles() {
        // when
        List<MenuEntry> entries = OpenMenu.entries(FOLDER, new OpenChoices(Optional.of(WSL_U), List.of()));

        // then
        Submenu other = (Submenu) entries.get(1);
        assertThat(other.enabled()).isFalse();
        assertThat(other.reason()).isPresent();
        assertThat(((Submenu) entries.get(0)).enabled()).isTrue();
    }

    @Test
    @DisplayName("그 환경의 셸이 없으면(지운 배포판) 두 메뉴 모두 비활성이고 이유는 배포판을 찾을 수 없다는 것이다")
    void noShellForEnvironment() {
        // given
        WorkspacePath gone = WorkspacePath.of(new ShellEnvironment.Wsl("Z"), "/home/me")
                .value()
                .orElseThrow();

        // when
        List<MenuEntry> entries = OpenMenu.entries(
                new MenuTarget.Folder(gone, Optional.empty()), new OpenChoices(Optional.empty(), List.of()));

        // then
        assertThat(entries)
                .allSatisfy(entry -> assertThat(((Submenu) entry).enabled()).isFalse());
        assertThat(((Submenu) entries.get(0)).reason())
                .hasValueSatisfying(r -> assertThat(r).contains("Z"));
    }

    @Test
    @DisplayName("환경 노드는 새 창 하나")
    void environment() {
        assertThat(OpenMenu.entries(
                        new MenuTarget.Environment(WIN, false), new OpenChoices(Optional.empty(), List.of())))
                .containsExactly(new MenuItem(MenuAction.NEW_PANE, Msg.MENU_NEW_PANE.text(), true));
    }

    private static List<MenuEntry> sessionMenu(Optional<WorkspacePath> cwd, boolean exited) {
        return OpenMenu.entries(
                new MenuTarget.Session(new PaneId("p2"), cwd, exited), new OpenChoices(Optional.empty(), List.of()));
    }

    @Test
    @DisplayName("실행 중인 세션: 포커스 · 같은 경로에 새 창 ▸ 오른쪽 · 아래 · 재시작(비활성) · 닫기(#92)")
    void runningSession() {
        // when
        List<MenuEntry> entries = sessionMenu(Optional.of(WORK), false);

        // then
        assertThat(entries)
                .containsExactly(
                        new MenuItem(MenuAction.FOCUS, Msg.MENU_FOCUS.text(), true),
                        new Submenu(
                                Msg.MENU_OPEN_SAME.text(),
                                List.of(
                                        new MenuItem(MenuAction.OPEN_RIGHT, Msg.MENU_OPEN_RIGHT.text(), true),
                                        new MenuItem(MenuAction.OPEN_DOWN, Msg.MENU_OPEN_DOWN.text(), true)),
                                Optional.empty()),
                        new MenuItem(MenuAction.RESTART, Msg.MENU_RESTART.text(), false),
                        new MenuItem(MenuAction.CLOSE, Msg.MENU_CLOSE.text(), true));
    }

    @Test
    @DisplayName("끝난 세션은 재시작이 활성이다(#92)")
    void exitedSessionCanRestart() {
        // when
        List<MenuEntry> entries = sessionMenu(Optional.of(WORK), true);

        // then
        assertThat(entries).contains(new MenuItem(MenuAction.RESTART, Msg.MENU_RESTART.text(), true));
    }

    @Test
    @DisplayName("경로를 모르는 세션(홈)도 같은 경로에 새 창을 열 수 있다 — 그 프로파일의 홈에서 연다(#92)")
    void sessionWithoutCwdCanOpenSame() {
        // when
        List<MenuEntry> entries = sessionMenu(Optional.empty(), false);

        // then
        assertThat(entries)
                .filteredOn(Submenu.class::isInstance)
                .singleElement()
                .satisfies(entry -> assertThat(((Submenu) entry).enabled()).isTrue());
    }

    private static VisitedDirectory visitBy(java.util.Set<VisitSource> sources) {
        Instant t0 = Instant.parse("2026-11-27T00:00:00Z");
        return new VisitedDirectory(WORK, t0, t0, 1, false, Optional.empty(), false, sources);
    }

    private static final MenuItem CONTINUE =
            new MenuItem(MenuAction.CONTINUE_HERE, Msg.MENU_CONTINUE_HERE.text(), true);

    @Test
    @DisplayName("claude-code 출처가 있는 폴더에만 '여기서 claude --continue' 가 있다(#219)")
    void continueOnlyForClaudeFolders() {
        // given
        OpenChoices choices = new OpenChoices(Optional.of(CMD), List.of());
        MenuTarget claude = new MenuTarget.Folder(
                WORK, Optional.of(visitBy(java.util.Set.of(VisitSource.SHELL, VisitSource.CLAUDE_CODE))));
        MenuTarget shell = new MenuTarget.Folder(WORK, Optional.of(visitBy(java.util.Set.of(VisitSource.SHELL))));

        // when · then
        assertThat(OpenMenu.entries(claude, choices)).contains(CONTINUE);
        assertThat(OpenMenu.entries(shell, choices)).doesNotContain(CONTINUE);
        assertThat(OpenMenu.entries(FOLDER, choices)).doesNotContain(CONTINUE);
        assertThat(Msg.MENU_CONTINUE_HERE.text()).isEqualTo("여기서 claude --continue");
    }

    @Test
    @DisplayName("대화 메뉴: 이어서 하기 ▸ 오른쪽 · 아래 · 새 탭(#219)")
    void conversationResumeSubmenu() {
        // given
        PastConversation talk = new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId("c1"), WORK, Optional.of("요약"), Instant.EPOCH);

        // when
        List<MenuEntry> entries =
                OpenMenu.entries(new MenuTarget.Conversation(talk), new OpenChoices(Optional.empty(), List.of()));

        // then
        assertThat(entries)
                .containsExactly(new Submenu(
                        Msg.MENU_RESUME.text(),
                        List.of(
                                new MenuItem(MenuAction.OPEN_RIGHT, Msg.MENU_OPEN_RIGHT.text(), true),
                                new MenuItem(MenuAction.OPEN_DOWN, Msg.MENU_OPEN_DOWN.text(), true),
                                new MenuItem(MenuAction.OPEN_NEW_TAB, Msg.MENU_OPEN_NEW_TAB.text(), true)),
                        Optional.empty()));
        assertThat(Msg.MENU_RESUME.text()).isEqualTo("이어서 하기");
    }

    @Test
    @DisplayName("묶음 메뉴는 Claude 대화 묶음일 때 '여기서 claude --continue' 하나다(#219)")
    void groupMenuContinues() {
        // when · then
        assertThat(OpenMenu.entries(
                        new MenuTarget.ConversationGroup(WORK, true), new OpenChoices(Optional.empty(), List.of())))
                .containsExactly(CONTINUE);
        assertThat(OpenMenu.entries(
                        new MenuTarget.ConversationGroup(WORK, false), new OpenChoices(Optional.empty(), List.of())))
                .isEmpty();
    }
}
