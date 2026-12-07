package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.ui.toolkit.Items.CLAUDE;
import static tanager.ui.toolkit.Items.UBUNTU;
import static tanager.ui.toolkit.Items.WORK;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.Attribute;
import tanager.domain.toolkit.SourceRef;
import tanager.domain.toolkit.ToolkitItem;
import tanager.domain.toolkit.ToolkitKind;
import tanager.domain.toolkit.ToolkitScope;
import tanager.domain.toolkit.ToolkitView;
import tanager.ui.i18n.Msg;
import tanager.ui.notice.Notice;

/** 도구함 동작(FR-TK-06, #218): 터미널에 입력 · 파일 열기 · 경로 복사. 가짜 창 · 열기기 · 클립보드 · 손으로 비우는 실행기. */
class ToolkitCommandsTest {
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final WorkspacePath SKILL_FILE = path("/home/me/.claude/skills/tdd/SKILL.md");
    private static final ToolkitItem TDD = item(ToolkitKind.SKILL, "tdd", ToolkitScope.USER, SKILL_FILE);
    private static final ToolkitItem MCP =
            item(ToolkitKind.MCP_SERVER, "github", ToolkitScope.PROJECT, path("/home/me/work/.mcp.json"));
    private static final Path HOST = Path.of("\\\\wsl.localhost\\Ubuntu\\home\\me\\.claude\\skills\\tdd\\SKILL.md");

    private final FakeToolkitQuery query = new FakeToolkitQuery();
    private final FakeTerminal terminal = new FakeTerminal();
    private final List<Path> opened = new ArrayList<>();
    private final List<String> clipboard = new ArrayList<>();
    private final List<Notice> notices = new ArrayList<>();
    private final QueueExecutor background = new QueueExecutor();
    private final QueueExecutor ui = new QueueExecutor();
    private Optional<ToolkitView> view = Optional.of(new ToolkitView(WORK, List.of(TDD, MCP), List.of()));
    private boolean openFails;

    private final ToolkitCommands commands = new ToolkitCommands(
            query,
            () -> view,
            terminal,
            file -> {
                if (openFails) {
                    throw new IOException("연결된 프로그램 없음");
                }
                opened.add(file);
            },
            clipboard::add,
            background,
            ui,
            notices::add);

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private static ToolkitItem item(ToolkitKind kind, String name, ToolkitScope scope, WorkspacePath source) {
        return new ToolkitItem(
                CLAUDE, kind, name, scope, Optional.empty(), new SourceRef(source), List.<Attribute>of(), false);
    }

    private void drain() {
        while (background.runAll() | ui.runAll()) {
            // 둘 다 빌 때까지
        }
    }

    @Test
    @DisplayName("같은 배포판에서 실행 중인 창이면 '/tdd ' 바이트를 그 창에 쓰고(줄바꿈 없음) 포커스를 그 창으로 돌린다")
    void typeSendsToFocusedPane() {
        // given
        terminal.running = Optional.of(UBUNTU);

        // when
        boolean enabled = commands.canType(TDD);
        commands.typeIntoTerminal(TDD);

        // then
        assertThat(enabled).isTrue();
        assertThat(terminal.sent).containsExactly("/tdd ");
        assertThat(terminal.focused).isEqualTo(1);
        assertThat(notices).isEmpty();
    }

    @Test
    @DisplayName("포커스 창이 Windows 셸이면 보내지 않고 '다른 환경의 창' 경고를 알린다")
    void typeIntoOtherEnvironmentWarns() {
        // given
        terminal.running = Optional.of(WINDOWS);

        // when
        boolean enabled = commands.canType(TDD);
        commands.typeIntoTerminal(TDD);

        // then
        assertThat(enabled).isTrue();
        assertThat(terminal.sent).isEmpty();
        assertThat(notices)
                .containsExactly(Notice.warning(Msg.TOOLKIT_TYPE_OTHER_ENV.text("tdd", "WSL · Ubuntu", "Windows")));
    }

    @Test
    @DisplayName("포커스 창의 셸이 끝났으면 버튼이 비활성이고 눌러도 아무것도 보내지 않는다")
    void exitedPaneDisablesTyping() {
        // given
        terminal.running = Optional.empty();

        // when
        boolean enabled = commands.canType(TDD);
        commands.typeIntoTerminal(TDD);

        // then
        assertThat(enabled).isFalse();
        assertThat(terminal.sent).isEmpty();
        assertThat(terminal.focused).isZero();
        assertThat(notices).isEmpty();
    }

    @Test
    @DisplayName("MCP 항목은 터미널에 입력이 비활성이다")
    void mcpIsNotTypeable() {
        // given
        terminal.running = Optional.of(UBUNTU);

        // when / then
        assertThat(commands.canType(MCP)).isFalse();
    }

    @Test
    @DisplayName("보이는 도구함이 없으면 입력할 수 없다")
    void noViewDisablesTyping() {
        // given
        terminal.running = Optional.of(UBUNTU);
        view = Optional.empty();

        // when / then
        assertThat(commands.canType(TDD)).isFalse();
    }

    @Test
    @DisplayName("경로 복사는 원본 파일의 그 환경 경로 문자열을 클립보드에 넣는다")
    void copyPathUsesEnvironmentPath() {
        // when
        commands.copyPath(TDD);

        // then
        assertThat(clipboard).containsExactly("/home/me/.claude/skills/tdd/SKILL.md");
    }

    @Test
    @DisplayName("파일 열기는 \\\\wsl.localhost 호스트 경로를 백그라운드에서 열기기에 넘긴다")
    void openFileUsesHostPathInBackground() {
        // given
        query.withHost(TDD.source(), HOST);

        // when
        commands.openFile(TDD);

        // then
        assertThat(opened).isEmpty();
        drain();
        assertThat(opened).containsExactly(HOST);
        assertThat(notices).isEmpty();
    }

    @Test
    @DisplayName("열기가 실패하면 경로를 알린다 — 경로는 문장에서 찾지 않고 통째로 넘긴다(#391)")
    void openFailureNotifiesPath() {
        // given
        query.withHost(TDD.source(), HOST);
        openFails = true;

        // when
        commands.openFile(TDD);
        drain();

        // then
        assertThat(notices)
                .containsExactly(
                        Notice.warning(Msg.TOOLKIT_OPEN_FAILED.text(HOST)).at(HOST.toString()));
    }

    @Test
    @DisplayName("호스트 경로로 바꿀 수 없으면 열지 않고 원본 경로를 알린다")
    void unmappableSourceNotifies() {
        // when
        commands.openFile(TDD);
        drain();

        // then
        assertThat(opened).isEmpty();
        assertThat(notices)
                .containsExactly(Notice.warning(Msg.TOOLKIT_OPEN_FAILED.text(SKILL_FILE.path()))
                        .at(SKILL_FILE.path()));
    }

    @Test
    @DisplayName("문서 · 설정(.md · .json)이 아닌 원본은 실행될 수 있어 열지 않는다")
    void refusesNonDocumentFiles() {
        // given
        ToolkitItem script = item(ToolkitKind.HOOK, "PreToolUse", ToolkitScope.PROJECT, path("/home/me/work/hook.sh"));
        view = Optional.of(new ToolkitView(WORK, List.of(script), List.of()));
        query.withHost(script.source(), Path.of("\\\\wsl.localhost\\Ubuntu\\home\\me\\work\\hook.sh"));

        // when
        commands.openFile(script);
        drain();

        // then
        assertThat(opened).isEmpty();
        assertThat(notices)
                .containsExactly(Notice.warning(Msg.TOOLKIT_OPEN_REFUSED.text("/home/me/work/hook.sh"))
                        .at("/home/me/work/hook.sh"));
    }

    @Test
    @DisplayName("지금 도구함에 없는 항목(읽은 원본이 아닌 것)은 열지 않는다")
    void refusesItemsOutsideTheView() {
        // given
        ToolkitItem stranger =
                item(ToolkitKind.MEMORY, "CLAUDE.md", ToolkitScope.PROJECT, path("/home/other/CLAUDE.md"));
        query.withHost(stranger.source(), Path.of("\\\\wsl.localhost\\Ubuntu\\home\\other\\CLAUDE.md"));

        // when
        commands.openFile(stranger);
        drain();

        // then
        assertThat(opened).isEmpty();
    }

    private static final class FakeTerminal implements ToolkitCommands.Terminal {
        Optional<ShellEnvironment> running = Optional.empty();
        final List<String> sent = new ArrayList<>();
        int focused;

        @Override
        public Optional<ShellEnvironment> running() {
            return running;
        }

        @Override
        public void send(byte[] bytes) {
            sent.add(new String(bytes, StandardCharsets.UTF_8));
        }

        @Override
        public void focus() {
            focused++;
        }
    }

    private static final class QueueExecutor implements Executor {
        private final Queue<Runnable> tasks = new ArrayDeque<>();

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }

        boolean runAll() {
            boolean ran = false;
            Runnable task;
            while ((task = tasks.poll()) != null) {
                task.run();
                ran = true;
            }
            return ran;
        }
    }
}
