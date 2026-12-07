package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.HistoryStoreError;
import tanager.application.port.out.LoadedHistory;
import tanager.application.port.out.WorkspaceLoadNotice;
import tanager.domain.history.Alias;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationKey;
import tanager.domain.history.ConversationLabel;
import tanager.domain.history.ConversationLabels;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.ImportOrigin;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkHistory;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** state.json v4 의 대화 이름 · 보관(history.conversationLabels, #377). 대화 기록 파일이 아니라 Tanager 저장 파일에만 둔다. */
class JsonStateConversationLabelsTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant NOW = Instant.parse("2026-12-07T01:02:03Z");
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu-24.04");
    private static final ConversationId ID = new ConversationId("7f3a9c2e-0000-4000-8000-000000000001");
    private static final ConversationKey IN_WINDOWS =
            new ConversationKey(new ImportOrigin(VisitSource.CLAUDE_CODE, WINDOWS), ID);
    private static final ConversationKey IN_UBUNTU =
            new ConversationKey(new ImportOrigin(VisitSource.CLAUDE_CODE, UBUNTU), ID);

    @TempDir
    Path dir;

    private final List<JsonStateRepository> opened = new ArrayList<>();

    @AfterEach
    void closeAll() {
        opened.forEach(JsonStateRepository::close);
    }

    private Path file() {
        return dir.resolve("state.json");
    }

    private JsonStateRepository repository() {
        JsonStateRepository repository =
                new JsonStateRepository(file(), HistoryPolicy.DEFAULT, InstantSource.fixed(NOW));
        opened.add(repository);
        return repository;
    }

    private static String fixture(String name) {
        try (InputStream in = JsonStateConversationLabelsTest.class.getResourceAsStream("/state/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void write(String text) throws IOException {
        Files.writeString(file(), text, StandardCharsets.UTF_8);
    }

    private JsonNode saved() throws IOException {
        return JSON.readTree(Files.readAllBytes(file()));
    }

    private static LoadedHistory loaded(Result<LoadedHistory, HistoryStoreError> result) {
        return result.value().orElseThrow(() -> new AssertionError("load 가 실패했다: " + result.error()));
    }

    private static String v4With(String labelsJson) {
        return "{ \"schemaVersion\": 4, \"history\": { \"entries\": [], \"conversationLabels\": " + labelsJson + " } }";
    }

    @Test
    @DisplayName("v4 예시의 이름 · 보관을 환경별로 읽는다 — 같은 ID 라도 환경이 다르면 따로다")
    void readsV4Fixture() throws IOException {
        // given
        write(fixture("v4.json"));

        // when
        LoadedHistory result = loaded(repository().load());

        // then
        ConversationLabels labels = result.history().conversationLabels();
        assertThat(labels.of(IN_WINDOWS)).isEqualTo(new ConversationLabel(Optional.empty(), true));
        assertThat(labels.of(IN_UBUNTU)).isEqualTo(new ConversationLabel(Optional.of(new Alias("로그인 버그")), false));
        assertThat(result.notices()).isEmpty();
    }

    @Test
    @DisplayName("v3 파일은 이름 · 보관 없이 읽고 Migrated(3, 4) 를 알리며, 저장하면 schemaVersion 4 다")
    void migratesV3() throws IOException {
        // given
        write(fixture("v3.json"));
        JsonStateRepository repository = repository();

        // when
        LoadedHistory result = loaded(repository.load());
        var workspace = repository.loadWorkspace().value().orElseThrow();
        repository.save(result.history());

        // then
        assertThat(result.history().conversationLabels()).isEqualTo(ConversationLabels.empty());
        assertThat(result.history().entries()).hasSize(2);
        assertThat(workspace.notices()).containsExactly(new WorkspaceLoadNotice.Migrated(3, 4));
        assertThat(saved().get("schemaVersion").intValue()).isEqualTo(4);
        assertThat(saved().get("history").has("conversationLabels")).isFalse();
    }

    @Test
    @DisplayName("저장하면 출처 → 환경 → ID 순으로 쓰고 다시 읽으면 같다 — 이름이 없으면 name 을 쓰지 않는다")
    void roundTrip() throws IOException {
        // given
        JsonStateRepository repository = repository();
        repository.load();
        WorkHistory history = WorkHistory.empty(HistoryPolicy.DEFAULT)
                .recordVisit(WorkspacePath.of(WINDOWS, "C:\\w").value().orElseThrow(), NOW)
                .renameConversation(IN_UBUNTU, Optional.of("로그인 버그"))
                .value()
                .orElseThrow()
                .archiveConversation(IN_WINDOWS, true);

        // when
        repository.save(history);
        repository.close();
        LoadedHistory reloaded = loaded(repository().load());

        // then
        assertThat(reloaded.history().conversationLabels()).isEqualTo(history.conversationLabels());
        JsonNode labels = saved().get("history").get("conversationLabels");
        assertThat(labels).hasSize(2);
        assertThat(labels.get(0).get("env").get("kind").stringValue()).isEqualTo("windows");
        assertThat(labels.get(0).has("name")).isFalse();
        assertThat(labels.get(0).get("archived").booleanValue()).isTrue();
        assertThat(labels.get(1).get("name").stringValue()).isEqualTo("로그인 버그");
        assertThat(labels.get(1).get("archived").booleanValue()).isFalse();
    }

    @Test
    @DisplayName("틀린 원소는 버리고, 틀린 이름은 이름만 버리며, 같은 대화가 여럿이면 합친다(보관은 하나라도 보관이면 보관)")
    void malformedEntries() throws IOException {
        // given
        String windows = "{ \"kind\": \"windows\" }";
        write(v4With("["
                + "7, null,"
                + "{ \"source\": \"Bad Source\", \"env\": " + windows + ", \"id\": \"a\", \"archived\": true },"
                + "{ \"source\": \"claude-code\", \"env\": { \"kind\": \"solaris\" }, \"id\": \"a\", \"archived\": true },"
                + "{ \"source\": \"claude-code\", \"env\": " + windows + ", \"id\": \"-bad\", \"archived\": true },"
                + "{ \"source\": \"claude-code\", \"env\": " + windows + ", \"id\": \"b\", \"name\": \"줄\\n바꿈\","
                + " \"archived\": true },"
                + "{ \"source\": \"claude-code\", \"env\": " + windows + ", \"id\": \"c\", \"name\": \"  이름 \" },"
                + "{ \"source\": \"claude-code\", \"env\": " + windows + ", \"id\": \"c\", \"archived\": true },"
                + "{ \"source\": \"claude-code\", \"env\": " + windows + ", \"id\": \"d\", \"archived\": \"yes\" }"
                + "]"));

        // when
        ConversationLabels labels = loaded(repository().load()).history().conversationLabels();

        // then
        ImportOrigin origin = new ImportOrigin(VisitSource.CLAUDE_CODE, WINDOWS);
        assertThat(labels.labels())
                .containsOnlyKeys(
                        new ConversationKey(origin, new ConversationId("b")),
                        new ConversationKey(origin, new ConversationId("c")));
        assertThat(labels.of(new ConversationKey(origin, new ConversationId("b"))))
                .isEqualTo(new ConversationLabel(Optional.empty(), true));
        assertThat(labels.of(new ConversationKey(origin, new ConversationId("c"))))
                .isEqualTo(new ConversationLabel(Optional.of(new Alias("이름")), true));
    }

    @Test
    @DisplayName("conversationLabels 가 배열이 아니면 없는 것으로 읽는다 — 이력은 그대로")
    void nonArrayIgnored() throws IOException {
        // given
        write(v4With("{ \"x\": 1 }"));

        // when
        LoadedHistory result = loaded(repository().load());

        // then
        assertThat(result.history().conversationLabels()).isEqualTo(ConversationLabels.empty());
        assertThat(result.notices()).isEmpty();
    }
}
