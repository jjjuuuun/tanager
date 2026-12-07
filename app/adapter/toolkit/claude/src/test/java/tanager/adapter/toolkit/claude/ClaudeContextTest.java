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
import tanager.application.port.out.ConversationQuery;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ContextUsage;

/** 상태줄 스크립트가 대화마다 남긴 컨텍스트 파일({@code ~/.claude/tanager-context/<세션 ID>.json}) 읽기(#376). */
class ClaudeContextTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath HOME =
            WorkspacePath.of(UBUNTU, "/home/me").value().orElseThrow();
    private static final ConversationId S1 = new ConversationId("11111111-1111-4111-8111-111111111111");
    private static final ConversationId S2 = new ConversationId("22222222-2222-4222-8222-222222222222");

    @TempDir
    Path hostHome;

    private Path dir;
    private final List<String> opened = new ArrayList<>();
    private final ClaudeProjectsImporter importer = new ClaudeProjectsImporter(file -> {
        opened.add(file.getFileName().toString());
        return Files.newInputStream(file);
    });

    @BeforeEach
    void folder() throws IOException {
        dir = Files.createDirectories(hostHome.resolve(".claude").resolve("tanager-context"));
    }

    private ConversationQuery query() {
        return new ConversationQuery(
                UBUNTU, HOME, Map.of(), Map.of(), path -> path.equals(HOME) ? Optional.of(hostHome) : Optional.empty());
    }

    private void write(ConversationId id, String json) throws IOException {
        Files.writeString(dir.resolve(id.value() + ".json"), json);
    }

    private static String file(ConversationId id, String percent) {
        return "{\"session_id\":\"" + id.value() + "\",\"context_window\":{\"total_input_tokens\":15234,"
                + "\"context_window_size\":200000,\"used_percentage\":" + percent + ",\"remaining_percentage\":55,"
                + "\"current_usage\":{\"input_tokens\":8500,\"cache_read_input_tokens\":2000}}}\n";
    }

    @Test
    @DisplayName("그 대화의 파일 하나만 열어 context_window.used_percentage 를 읽는다")
    void readsOwnFileOnly() throws IOException {
        // given
        write(S1, file(S1, "45"));
        write(S2, file(S2, "91.5"));

        // when
        Optional<ContextUsage> usage = importer.context(query(), S1);

        // then
        assertThat(usage).contains(ContextUsage.ofPercent(45));
        assertThat(opened).containsExactly(S1.value() + ".json");
    }

    @Test
    @DisplayName("PowerShell 이 남긴 모양(키 순서 · 공백이 다름)도 읽는다")
    void readsPowerShellShape() throws IOException {
        // given
        write(
                S1,
                "{\"context_window\":{\"used_percentage\":12.7,\"current_usage\":null},\"session_id\":\"" + S1.value()
                        + "\"}");

        // then
        assertThat(importer.context(query(), S1)).contains(ContextUsage.ofPercent(12.7));
    }

    @Test
    @DisplayName("값이 없으면 없다 — 파일 없음 · 이른 때의 null · 다른 대화의 파일 · 깨진 파일 · 폴더 없음")
    void nothingWithoutValue() throws IOException {
        // 파일 없음
        assertThat(importer.context(query(), S1)).isEmpty();

        // null
        write(S1, file(S1, "null"));
        assertThat(importer.context(query(), S1)).isEmpty();

        // 다른 대화의 값이 그 이름으로 남음
        write(S1, file(S2, "45"));
        assertThat(importer.context(query(), S1)).isEmpty();

        // 쓰는 중 · 깨짐
        write(S1, "{\"session_id\":\"" + S1.value() + "\",\"context_window\":{\"used_perc");
        assertThat(importer.context(query(), S1)).isEmpty();

        // 홈을 모름
        ConversationQuery unknown = new ConversationQuery(UBUNTU, HOME, Map.of(), Map.of(), path -> Optional.empty());
        assertThat(importer.context(unknown, S1)).isEmpty();
    }

    @Test
    @DisplayName("너무 큰 파일은 끝까지 읽지 않는다")
    void boundedRead() throws IOException {
        // given — 앞에 큰 값을 둔 파일
        write(S1, "{\"pad\":\"" + "x".repeat(200_000) + "\"," + file(S1, "45").substring(1));

        // then
        assertThat(importer.context(query(), S1)).isEmpty();
    }
}
