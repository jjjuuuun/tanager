package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ConversationProcess;
import tanager.application.port.out.ConversationQuery;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** 실행 중 프로세스 기록({@code ~/.claude/sessions/<pid>.json}) 읽기(#322). */
class ClaudeProcessesTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath HOME =
            WorkspacePath.of(UBUNTU, "/home/me").value().orElseThrow();

    @TempDir
    Path hostHome;

    private Path sessions;
    private final List<String> opened = new ArrayList<>();
    private final ClaudeProjectsImporter importer = new ClaudeProjectsImporter(file -> {
        opened.add(file.getFileName().toString());
        return Files.newInputStream(file);
    });

    @BeforeEach
    void folder() throws IOException {
        sessions = Files.createDirectories(hostHome.resolve(".claude").resolve("sessions"));
    }

    private ConversationQuery query() {
        return new ConversationQuery(
                UBUNTU, HOME, Map.of(), Map.of(), path -> path.equals(HOME) ? Optional.of(hostHome) : Optional.empty());
    }

    private List<ConversationProcess> processes() {
        return importer.processes(query());
    }

    @Test
    @DisplayName("대화 ID · pid · 시작 시각을 읽는다 — 상태 글자는 보지 않는다")
    void readsProcesses() throws IOException {
        // given
        Files.writeString(
                sessions.resolve("1497.json"),
                "{\"pid\":1497,\"sessionId\":\"c-1\",\"cwd\":\"/home/user\",\"procStart\":\"33394\",\"status\":\"busy\","
                        + "\"peerFeatures\":{\"a\":[1,2]}}");
        Files.writeString(
                sessions.resolve("20.json"), "{\"procStart\":134378098923222051,\"sessionId\":\"c-2\",\"pid\":20}");

        // when / then
        assertThat(processes())
                .containsExactlyInAnyOrder(
                        new ConversationProcess(new ConversationId("c-1"), 1497, "33394"),
                        new ConversationProcess(new ConversationId("c-2"), 20, "134378098923222051"));
    }

    @Test
    @DisplayName("<숫자>.json 이 아닌 파일(.key 등)은 열지 않는다")
    void neverOpensOtherFiles() throws IOException {
        // given
        Files.writeString(sessions.resolve("1497.key"), "secret");
        Files.writeString(sessions.resolve("abc.json"), "{}");
        Files.writeString(sessions.resolve("1497.json.key"), "secret");

        // when
        List<ConversationProcess> found = processes();

        // then
        assertThat(found).isEmpty();
        assertThat(opened).isEmpty();
    }

    @Test
    @DisplayName("깨진 파일 · 값이 빠진 파일 · 틀린 ID 는 건너뛰고 나머지는 읽는다")
    void skipsBrokenFiles() throws IOException {
        // given
        Files.writeString(sessions.resolve("1.json"), "{\"pid\":1,");
        Files.writeString(sessions.resolve("2.json"), "{\"pid\":2,\"sessionId\":\"c-2\"}");
        Files.writeString(sessions.resolve("3.json"), "{\"pid\":3,\"sessionId\":\"a;b\",\"procStart\":\"1\"}");
        Files.writeString(sessions.resolve("4.json"), "{\"pid\":4,\"sessionId\":\"c-4\",\"procStart\":\"9\"}");

        // when / then
        assertThat(processes()).containsExactly(new ConversationProcess(new ConversationId("c-4"), 4, "9"));
    }

    @Test
    @DisplayName("sessions 폴더가 없으면(옛 Claude Code) 비어 있다")
    void missingFolder() throws IOException {
        // given
        Files.delete(sessions);

        // when / then
        assertThat(processes()).isEmpty();
    }

    // ---- 이어 열 대화의 기록(#386) ----

    @Test
    @DisplayName("projects/<아무 폴더>/<id>.jsonl 이 있으면 기록이 있다 — 지금 폴더가 아니어도(claude --resume 이 모든 프로젝트에서 찾는다)(#386)")
    void hasRecordInAnyProject() throws IOException {
        // given
        Path other = Files.createDirectories(
                hostHome.resolve(".claude").resolve("projects").resolve("-home-me-other"));
        Files.writeString(other.resolve("c-1.jsonl"), "{}\n");
        Files.createDirectories(other.resolve("c-2"));
        Files.writeString(other.getParent().resolve("c-3.jsonl"), "{}\n");

        // when / then
        assertThat(importer.hasRecord(query(), new ConversationId("c-1"))).isTrue();
        assertThat(importer.hasRecord(query(), new ConversationId("c-2")))
                .as("같은 이름 폴더는 기록이 아니다")
                .isFalse();
        assertThat(importer.hasRecord(query(), new ConversationId("c-3")))
                .as("projects/ 바로 아래 파일 · 그 파일을 폴더로 본 경로는 기록이 아니다")
                .isFalse();
    }

    @Test
    @DisplayName("projects/ 가 없으면 기록이 없고, 홈을 앱 경로로 바꿀 수 없으면(위치를 모름) 있다고 본다(#386)")
    void hasRecordWithoutProjects() {
        // when / then
        assertThat(importer.hasRecord(query(), new ConversationId("c-1"))).isFalse();
        ConversationQuery unknown = new ConversationQuery(UBUNTU, HOME, Map.of(), Map.of(), path -> Optional.empty());
        assertThat(importer.hasRecord(unknown, new ConversationId("c-1"))).isTrue();
    }
}
