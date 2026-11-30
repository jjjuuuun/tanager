package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.ui.toolkit.Items.CLAUDE;
import static tanager.ui.toolkit.Items.UBUNTU;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.ui.toolkit.ToolkitTyping.Decision;
import tanager.ui.toolkit.ToolkitTyping.Reason;

/** "터미널에 입력" 판정(FR-TK-06 · SDD §7.2, #218): 종류 · 이름 · 포커스 창의 셸 · 환경 표. 순수. */
class ToolkitTypingTest {
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final ShellEnvironment DEBIAN = new ShellEnvironment.Wsl("Debian");

    private static WorkspacePath at(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    private static ToolkitItem item(ToolkitKind kind, String name, ToolkitScope scope, WorkspacePath source) {
        return new ToolkitItem(
                CLAUDE, kind, name, scope, Optional.empty(), new SourceRef(source), List.<Attribute>of(), false);
    }

    private static ToolkitItem wslSkill(String name) {
        return item(
                ToolkitKind.SKILL,
                name,
                ToolkitScope.PROJECT,
                at(UBUNTU, "/home/me/work/.claude/skills/" + name + "/SKILL.md"));
    }

    @Test
    @DisplayName("WSL 프로젝트의 스킬 tdd · 같은 배포판에서 실행 중인 창이면 '/tdd ' 를 보낸다(줄바꿈 없음)")
    void skillInSameDistroSendsSlashName() {
        // when
        Decision decision = ToolkitTyping.decide(wslSkill("tdd"), UBUNTU, Optional.of(UBUNTU));

        // then
        assertThat(decision).isEqualTo(new Decision.Send("/tdd "));
    }

    @Test
    @DisplayName("커맨드 git:push 는 '/git:push ' 다")
    void commandWithNamespace() {
        // given
        ToolkitItem command = item(
                ToolkitKind.COMMAND,
                "git:push",
                ToolkitScope.PROJECT,
                at(UBUNTU, "/home/me/work/.claude/commands/git/push.md"));

        // when
        Decision decision = ToolkitTyping.decide(command, UBUNTU, Optional.of(UBUNTU));

        // then
        assertThat(decision).isEqualTo(new Decision.Send("/git:push "));
    }

    @Test
    @DisplayName("포커스 창이 PowerShell(Windows) 이면 보내지 않고 다른 환경 경고다")
    void windowsPaneWarns() {
        // when
        Decision decision = ToolkitTyping.decide(wslSkill("tdd"), UBUNTU, Optional.of(WINDOWS));

        // then
        assertThat(decision).isEqualTo(new Decision.Warn(UBUNTU, WINDOWS));
    }

    @Test
    @DisplayName("다른 배포판의 창도 다른 환경이다")
    void otherDistroWarns() {
        // when
        Decision decision = ToolkitTyping.decide(wslSkill("tdd"), UBUNTU, Optional.of(DEBIAN));

        // then
        assertThat(decision).isEqualTo(new Decision.Warn(UBUNTU, DEBIAN));
    }

    @Test
    @DisplayName("포커스 창에 실행 중인 셸이 없으면 비활성이다")
    void noRunningSessionDisables() {
        // when
        Decision decision = ToolkitTyping.decide(wslSkill("tdd"), UBUNTU, Optional.empty());

        // then
        assertThat(decision).isEqualTo(new Decision.Disabled(Reason.NO_SESSION));
    }

    @Test
    @DisplayName("스킬 · 커맨드가 아닌 종류(MCP · 메모리 · 훅 등)는 셸이 있어도 비활성이다")
    void otherKindsAreDisabled() {
        for (ToolkitKind kind : EnumSet.complementOf(EnumSet.of(ToolkitKind.SKILL, ToolkitKind.COMMAND))) {
            // given
            ToolkitItem other = item(kind, "github", ToolkitScope.PROJECT, at(UBUNTU, "/home/me/work/.mcp.json"));

            // when
            Decision decision = ToolkitTyping.decide(other, UBUNTU, Optional.of(UBUNTU));

            // then
            assertThat(decision).as(kind.name()).isEqualTo(new Decision.Disabled(Reason.NOT_TYPEABLE));
        }
    }

    @Test
    @DisplayName("이름에 공백 · 보이지 않는 서식 문자가 있으면 비활성이다 — 셸에 엉뚱한 글자가 가지 않게")
    void unsafeNamesAreDisabled() {
        for (String name : List.of("my skill", "tdd\u00a0x", "tdd\u202eevil", "a\u200bb")) {
            // when
            Decision decision = ToolkitTyping.decide(wslSkill(name), UBUNTU, Optional.of(UBUNTU));

            // then
            assertThat(decision).as(name).isEqualTo(new Decision.Disabled(Reason.BAD_NAME));
        }
    }

    @Test
    @DisplayName("셸이 없을 때도 종류 판정이 먼저다 — MCP 는 늘 '입력할 수 없는 종류'")
    void kindIsJudgedBeforeSession() {
        // given
        ToolkitItem mcp =
                item(ToolkitKind.MCP_SERVER, "github", ToolkitScope.USER, at(UBUNTU, "/home/me/.claude.json"));

        // when
        Decision decision = ToolkitTyping.decide(mcp, UBUNTU, Optional.empty());

        // then
        assertThat(decision).isEqualTo(new Decision.Disabled(Reason.NOT_TYPEABLE));
    }

    @Test
    @DisplayName("사용자 범위 항목은 조회한 경로의 환경으로 판단한다 — 원본이 Windows 쪽에 있어도 WSL 창에 보낸다")
    void userScopeUsesQueriedEnvironment() {
        // given
        ToolkitItem user = item(
                ToolkitKind.SKILL,
                "commit",
                ToolkitScope.USER,
                at(WINDOWS, "C:\\Users\\me\\.claude\\skills\\commit\\SKILL.md"));

        // when
        Decision inWsl = ToolkitTyping.decide(user, UBUNTU, Optional.of(UBUNTU));
        Decision inWindows = ToolkitTyping.decide(user, UBUNTU, Optional.of(WINDOWS));

        // then
        assertThat(inWsl).isEqualTo(new Decision.Send("/commit "));
        assertThat(inWindows).isEqualTo(new Decision.Warn(UBUNTU, WINDOWS));
    }

    @Test
    @DisplayName("프로젝트 범위 항목은 원본 파일의 환경으로 판단한다")
    void projectScopeUsesSourceEnvironment() {
        // given
        ToolkitItem windowsProject = item(
                ToolkitKind.SKILL,
                "build",
                ToolkitScope.PROJECT,
                at(WINDOWS, "C:\\work\\.claude\\skills\\build\\SKILL.md"));

        // when
        Decision decision = ToolkitTyping.decide(windowsProject, UBUNTU, Optional.of(UBUNTU));

        // then
        assertThat(decision).isEqualTo(new Decision.Warn(WINDOWS, UBUNTU));
    }
}
