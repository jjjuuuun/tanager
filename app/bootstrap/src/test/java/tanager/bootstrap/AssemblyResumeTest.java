package tanager.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.in.StartRequest;
import tanager.application.port.in.StartedSession;
import tanager.application.port.out.DirectUiDispatcher;
import tanager.application.port.out.FakePlatformModule;
import tanager.application.port.out.ScriptedPtyLauncher;
import tanager.application.port.out.ScriptedTerminalStream;
import tanager.application.port.out.TerminalSize;
import tanager.domain.history.ConversationId;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.IntegrationMode;
import tanager.domain.session.LaunchTemplate;
import tanager.domain.session.ProfileId;
import tanager.domain.session.ShellKind;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.PaneId;
import tanager.domain.workspace.PaneSpec;

/**
 * 조립이 대화 이어 하기를 실제 Claude 공급자({@code ClaudeProjectsImporter})의 명령으로 잇는다. 시작 명령은 새 창의 셸에만 쓰이고
 * state.json 에는 남지 않는다(FR-TK-09, #216).
 */
class AssemblyResumeTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellProfile CMD = new ShellProfile(
            new ProfileId("cmd"),
            "cmd",
            ShellKind.CMD,
            WIN,
            new LaunchTemplate("cmd.exe", List.of()),
            IntegrationMode.NONE);
    private static final String SESSION_ID = "0d9c2a4e-2222-4000-8000-00000000beef";

    @TempDir
    Path appData;

    private final List<Assembly> assemblies = new ArrayList<>();
    private final ScriptedPtyLauncher launcher = new ScriptedPtyLauncher();

    @AfterEach
    void shutdownAssemblies() {
        assemblies.forEach(Assembly::shutdown);
    }

    private Assembly assemble() {
        FakePlatformModule platform = new FakePlatformModule(List.of(CMD)).withAppData(appData);
        Assembly assembly = Assembly.assemble(platform, launcher, new DirectUiDispatcher());
        assemblies.add(assembly);
        assembly.startStore();
        assembly.startSettings();
        return assembly;
    }

    private static PastConversation conversation() {
        WorkspacePath cwd = WorkspacePath.of(WIN, "C:\\work\\talk").value().orElseThrow();
        return new PastConversation(
                VisitSource.CLAUDE_CODE, new ConversationId(SESSION_ID), cwd, Optional.empty(), Instant.EPOCH);
    }

    @Test
    @DisplayName("이어 하기로 연 cmd 창에 1.5초쯤 뒤 claude --resume <id> 와 Enter 가 한 번 쓰이고, 저장된 state.json 에는 창만 있고 명령은 없다")
    void resumeWritesClaudeCommandButStateHasNoTrace() throws Exception {
        // given
        Assembly assembly = assemble();

        // when
        PaneSpec spec = assembly.resumeConversation()
                .resume(conversation(), Optional.empty())
                .toCompletableFuture()
                .join()
                .value()
                .orElseThrow();
        StartedSession session = assembly.sessions()
                .start(new StartRequest(
                        spec.pane(),
                        spec.profile(),
                        false,
                        spec.dir().map(WorkingDir.At::new),
                        new TerminalSize(80, 24)))
                .value()
                .orElseThrow();
        session.stream().start();

        // then
        ScriptedTerminalStream stream = (ScriptedTerminalStream) session.stream();
        await().atMost(Duration.ofSeconds(10)).until(() -> !stream.written().isEmpty());
        assertThat(stream.written())
                .extracting(bytes -> new String(bytes, StandardCharsets.UTF_8))
                .containsExactly("claude --resume " + SESSION_ID + "\r");
        Path stateFile = appData.resolve("state.json");
        await().atMost(Duration.ofSeconds(10))
                .until(() -> Files.exists(stateFile)
                        && Files.readString(stateFile, StandardCharsets.UTF_8).contains("\"p2\""));
        assertThat(Files.readString(stateFile, StandardCharsets.UTF_8))
                .contains("talk")
                .doesNotContain(SESSION_ID, "--resume", "claude --");
    }

    /** 창 p1(cmd, C:\work\talk)에서 대화가 돌던 채로 닫힌 state.json(v3). */
    private void storedWithConversation(String config) throws Exception {
        Files.writeString(appData.resolve("state.json"), """
                { "schemaVersion": 3,
                  "history": { "entries": [] },
                  "workspace": { "activeTab": 0,
                    "tabs": [ { "id": "t1", "name": null, "focused": "p1", "zoomed": null, "layout": { "pane": "p1" } } ],
                    "panes": { "p1": { "profile": "cmd",
                      "lastCwd": { "env": { "kind": "windows" }, "path": "C:\\\\work\\\\talk" },
                      "conversation": { "source": "claude-code", "id": "%s" } } } } }
                """.formatted(SESSION_ID), StandardCharsets.UTF_8);
        Files.writeString(appData.resolve("config.json"), config, StandardCharsets.UTF_8);
    }

    private ScriptedTerminalStream startRestored(Assembly assembly) {
        PaneSpec spec =
                assembly.state().snapshot().workspace().spec(new PaneId("p1")).orElseThrow();
        StartedSession session = assembly.sessions()
                .start(new StartRequest(
                        spec.pane(),
                        spec.profile(),
                        false,
                        spec.dir().map(WorkingDir.At::new),
                        new TerminalSize(80, 24)))
                .value()
                .orElseThrow();
        session.stream().start();
        return (ScriptedTerminalStream) session.stream();
    }

    @Test
    @DisplayName("다시 켜면 대화가 돌던 창 p1 이 마지막 경로에서 열리고 claude --resume <id> 가 한 번 쓰인다(#386)")
    void restoreResumesConversationInPane() throws Exception {
        // given
        storedWithConversation("{ \"schemaVersion\": 1 }");

        // when
        ScriptedTerminalStream stream = startRestored(assemble());

        // then
        await().atMost(Duration.ofSeconds(10)).until(() -> !stream.written().isEmpty());
        assertThat(stream.written())
                .extracting(bytes -> new String(bytes, StandardCharsets.UTF_8))
                .containsExactly("claude --resume " + SESSION_ID + "\r");
    }

    @Test
    @DisplayName("설정 toolkit.resumeOnRestore 를 끄면 다시 켜도 셸만 열린다(#386)")
    void restoreWithResumeOffOpensShell() throws Exception {
        // given
        storedWithConversation("{ \"schemaVersion\": 1, \"toolkit\": { \"resumeOnRestore\": false } }");

        // when
        ScriptedTerminalStream stream = startRestored(assemble());

        // then: 추적하지 않는 셸에 쓰는 지연(1.5초)이 지나도 쓰지 않는다
        await().during(Duration.ofSeconds(3))
                .atMost(Duration.ofSeconds(5))
                .until(() -> stream.written().isEmpty());
    }

    @Test
    @DisplayName("다른 인스턴스가 저장소를 쥐고 있으면(읽기 전용) 같은 대화를 또 이어 열지 않는다 — 셸만(#386)")
    void lockedStoreDoesNotResume() throws Exception {
        // given: 다른 인스턴스가 state.lock 을 쥐고 있다
        storedWithConversation("{ \"schemaVersion\": 1 }");
        try (FileChannel other = FileChannel.open(
                        appData.resolve("state.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                FileLock held = other.lock()) {

            // when
            ScriptedTerminalStream stream = startRestored(assemble());

            // then: 추적하지 않는 셸에 쓰는 지연(1.5초)이 지나도 쓰지 않는다
            await().during(Duration.ofSeconds(3))
                    .atMost(Duration.ofSeconds(5))
                    .until(() -> stream.written().isEmpty());
            assertThat(held.isValid()).isTrue();
        }
    }

    @Test
    @DisplayName("종료 훅은 실행 중 대화 감시를 멈춘다 — 셸이 끝나는 중의 확인이 저장할 창별 대화를 바꾸지 않게(#386)")
    void shutdownStopsConversationWatcher() {
        // given
        Assembly assembly = assemble();
        assertThat(assembly.watchingConversations()).isTrue();

        // when
        assembly.shutdown();

        // then
        assertThat(assembly.watchingConversations()).isFalse();
    }
}
