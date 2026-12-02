package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ScanSink;
import tanager.application.port.out.ToolDataSource;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ToolDataPart;
import tanager.domain.toolkit.ToolDataPart.Kind;

/** Claude 데이터의 크기(FR-TK-13, #330). 홈은 합성이다. */
class ClaudeDataSourceTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final String ID = "00000000-0000-4000-8000-000000000001";
    private static final String LOST = "00000000-0000-4000-8000-000000000009";
    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");

    @TempDir
    Path root;

    private final List<Path> opened = new ArrayList<>();
    private final List<ToolDataPart> parts = new ArrayList<>();
    private boolean cancelled;
    private Path claude;

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    @BeforeEach
    void home() throws IOException {
        claude = Files.createDirectories(root.resolve("home/user/.claude"));
        write("projects/-w-app/" + ID + ".jsonl", Transcripts.call("/w/app", "t1", "Write", "/w/app/a") + "\n");
        write("projects/-w-app/" + ID + "/subagents/agent-1.jsonl", "12345");
        write("projects/-w-app/" + ID + "/tool-results/r.txt", "123");
        write("file-history/" + ID + "/abc@v1", "12");
        write("file-history/" + LOST + "/abc@v1", "1234");
        write("sessions/1.json", "{}");
        write("sessions/1.key", "secret");
        write("paste-cache/a.txt", "1");
        write(".credentials.json", "secret");
    }

    private void write(String name, String content) throws IOException {
        Path file = claude.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, FileTime.from(T0));
    }

    private List<ToolDataPart> scan() {
        new ClaudeDataSource(file -> {
                    opened.add(file);
                    return Files.newInputStream(file);
                })
                .scan(
                        new ProviderQuery(
                                UBUNTU,
                                path("/home/user"),
                                Map.of(),
                                Map.of(),
                                p -> Optional.of(root.resolve(String.join("/", p.segments())))),
                        new ScanSink<>() {
                            @Override
                            public void found(ToolDataPart part) {
                                parts.add(part);
                            }

                            @Override
                            public boolean cancelled() {
                                return cancelled;
                            }
                        });
        return parts;
    }

    private List<ToolDataPart> of(Kind kind) {
        return parts.stream().filter(part -> part.kind() == kind).toList();
    }

    @Test
    @DisplayName("대화 기록은 딸린 서브에이전트 기록 · 도구 결과까지 더한 크기이고 프로젝트 폴더를 안다")
    void conversationsByProject() throws IOException {
        // when
        scan();

        // then
        assertThat(of(Kind.CONVERSATION)).hasSize(1);
        ToolDataPart conversation = of(Kind.CONVERSATION).getFirst();
        assertThat(conversation.folder()).isEqualTo("-w-app");
        assertThat(conversation.project()).contains(path("/w/app"));
        assertThat(conversation.conversation()).contains(new ConversationId(ID));
        assertThat(conversation.item().files()).isEqualTo(3);
        assertThat(conversation.item().bytes())
                .isEqualTo(Files.size(claude.resolve("projects/-w-app/" + ID + ".jsonl")) + 8);
        assertThat(conversation.item().modified()).contains(T0);
    }

    @Test
    @DisplayName("되감기 스냅샷은 세션별 크기이고, 대화 기록이 남아 있으면 그 프로젝트에 잇는다")
    void rewindBySession() {
        // when
        scan();

        // then
        assertThat(of(Kind.REWIND))
                .extracting(part ->
                        part.folder() + " " + part.project() + " " + part.item().bytes())
                .containsExactly(ID + " " + Optional.of(path("/w/app")) + " 2", LOST + " " + Optional.empty() + " 4");
    }

    @Test
    @DisplayName("내부 파일은 폴더별 크기만 — 파일을 여는 것은 대화 기록의 앞부분뿐이다(.key · 로그인 정보는 열지 않는다)")
    void internalsAreNeverOpened() {
        // when
        scan();

        // then
        assertThat(of(Kind.INTERNAL)).extracting(ToolDataPart::folder).containsExactly("paste-cache", "sessions");
        assertThat(opened).containsExactly(claude.resolve("projects/-w-app/" + ID + ".jsonl"));
        assertThat(parts.toString()).doesNotContain(Transcripts.SECRET);
    }

    @Test
    @DisplayName("취소됐으면 아무것도 열지 않는다")
    void cancelled() {
        // given
        cancelled = true;

        // when · then
        assertThat(scan()).isEmpty();
        assertThat(opened).isEmpty();
    }

    @Test
    @DisplayName("ServiceLoader 로 등록돼 있다")
    void registered() {
        // when
        List<ToolDataSource> found = new ArrayList<>();
        ServiceLoader.load(ToolDataSource.class).forEach(found::add);

        // then
        assertThat(found).hasSize(1).first().isInstanceOf(ClaudeDataSource.class);
    }
}
