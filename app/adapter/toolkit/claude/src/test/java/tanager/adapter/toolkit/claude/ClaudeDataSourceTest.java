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
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ToolDataPart;
import tanager.domain.toolkit.ToolDataPart.Internal;
import tanager.domain.toolkit.ToolDataPart.OfConversation;
import tanager.domain.toolkit.ToolDataPart.Orphan;

/** Claude 데이터의 크기(FR-TK-13, #330). 홈은 합성이다. */
class ClaudeDataSourceTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final String ID = "00000000-0000-4000-8000-000000000001";
    private static final String SECOND = "00000000-0000-4000-8000-000000000002";
    private static final String OTHER = "00000000-0000-4000-8000-000000000003";
    private static final String TWIN = "00000000-0000-4000-8000-000000000004";
    private static final String LOST = "00000000-0000-4000-8000-000000000009";
    private static final ConversationScope APP = ConversationScope.of(path("/w/app"));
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
        write("projects/-w-app/" + SECOND + ".jsonl", Transcripts.call("/w/app", "t1", "Write", "/w/app/b") + "\n");
        Files.setLastModifiedTime(
                claude.resolve("projects/-w-app/" + SECOND + ".jsonl"), FileTime.from(T0.plusSeconds(60)));
        write("projects/-w-other/" + OTHER + ".jsonl", Transcripts.call("/w/other", "t1", "Write", "/w/a") + "\n");
        write("file-history/" + OTHER + "/abc@v1", "1234");
        write("file-history/" + LOST + "/abc@v1", "12345");
        write("file-history/old name/abc@v1", "1");
        write("shell-snapshots/a.sh", "1");
        Files.createDirectories(claude.resolve("session-env/" + ID));
        Files.createDirectories(claude.resolve("session-env/" + SECOND));
        Files.createDirectories(claude.resolve("session-env/" + OTHER));
        Files.createDirectories(claude.resolve("session-env/" + LOST));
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

    private List<ToolDataPart> scan(ConversationScope scope) {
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
                        scope,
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

    private List<OfConversation> conversations() {
        return of(OfConversation.class);
    }

    private <T extends ToolDataPart> List<T> of(Class<T> type) {
        return parts.stream().filter(type::isInstance).map(type::cast).toList();
    }

    @Test
    @DisplayName("폴더를 고르면 거기서 시작한 대화의 기록(딸린 서브에이전트 기록 · 도구 결과 포함) · 되감기 스냅샷 · session-env 크기만 준다")
    void folderScope() throws IOException {
        // when
        scan(APP);

        // then
        assertThat(conversations())
                .extracting(part -> part.kind() + " " + part.id().value())
                .containsExactly(
                        "CONVERSATION " + SECOND,
                        "CONVERSATION " + ID,
                        "REWIND " + ID,
                        "SESSION_ENV " + SECOND,
                        "SESSION_ENV " + ID);
        OfConversation conversation = conversations().get(1);
        assertThat(conversation.item().files()).isEqualTo(3);
        assertThat(conversation.item().bytes())
                .isEqualTo(Files.size(claude.resolve("projects/-w-app/" + ID + ".jsonl")) + 8);
        assertThat(conversation.item().modified()).contains(T0);
        assertThat(conversations().get(2).item().bytes()).isEqualTo(2);
    }

    @Test
    @DisplayName("다른 폴더의 기록 파일은 열지 않는다. 폴더 이름이 겹치면 기록 앞부분의 cwd 로 거른다 — 여는 것은 그 기록들뿐이다(#353)")
    void otherFoldersAreNotOpened() throws IOException {
        // given
        write("projects/-w-app/" + TWIN + ".jsonl", Transcripts.call("/w-app", "t1", "Write", "/w-app/a") + "\n");

        // when
        scan(APP);

        // then
        assertThat(conversations()).extracting(OfConversation::id).doesNotContain(new ConversationId(TWIN));
        assertThat(opened)
                .containsExactlyInAnyOrder(
                        claude.resolve("projects/-w-app/" + ID + ".jsonl"),
                        claude.resolve("projects/-w-app/" + SECOND + ".jsonl"),
                        claude.resolve("projects/-w-app/" + TWIN + ".jsonl"));
        assertThat(parts.toString()).doesNotContain(Transcripts.SECRET);
    }

    @Test
    @DisplayName("대화를 고르면 그 대화 것만 주고 다른 대화의 기록은 열지 않는다(#353)")
    void conversationScope() throws IOException {
        // when
        scan(new ConversationScope(path("/w/app"), Optional.of(new ConversationId(ID))));

        // then
        assertThat(conversations())
                .extracting(part -> part.kind() + " " + part.id().value())
                .containsExactly("CONVERSATION " + ID, "REWIND " + ID, "SESSION_ENV " + ID);
        assertThat(opened).containsExactly(claude.resolve("projects/-w-app/" + ID + ".jsonl"));
    }

    @Test
    @DisplayName("폴더와 이을 수 없는 것은 폴더를 골라도 대화를 골라도 준다 — 내부 폴더와, 기록이 없는 대화의 스냅샷 · session-env. 다른 폴더 대화의 것은 아니다(#353)")
    void sharedIsAlwaysGiven() {
        // when
        scan(APP);
        List<Internal> internals = of(Internal.class);
        List<Orphan> orphans = of(Orphan.class);
        parts.clear();
        opened.clear();
        scan(new ConversationScope(path("/w/app"), Optional.of(new ConversationId(ID))));

        // then
        assertThat(internals)
                .extracting(Internal::folder)
                .containsExactly("shell-snapshots", "paste-cache", "sessions");
        assertThat(orphans)
                .extracting(part ->
                        part.kind() + " " + part.folder() + " " + part.item().files())
                .containsExactly("REWIND " + LOST + " 1", "REWIND old name 1", "SESSION_ENV " + LOST + " 0");
        assertThat(of(Internal.class)).isEqualTo(internals);
        assertThat(of(Orphan.class)).isEqualTo(orphans);
        assertThat(opened).containsExactly(claude.resolve("projects/-w-app/" + ID + ".jsonl"));
    }

    @Test
    @DisplayName("대화 기록 폴더의 이름을 읽지 못하면 기록이 없다고 단정하지 않는다 — 다른 폴더의 것이 공용에 섞이지 않게")
    void unreadableProjectsMakeNoOrphans() throws IOException {
        // given: 폴더여야 할 곳이 파일이다
        Path elsewhere = claude.resolveSibling("moved");
        Files.move(claude.resolve("projects"), elsewhere);
        Files.writeString(claude.resolve("projects"), "");

        // when
        scan(APP);

        // then
        assertThat(of(Orphan.class)).isEmpty();
        assertThat(of(Internal.class)).hasSize(3);
    }

    @Test
    @DisplayName("취소됐으면 아무것도 열지 않는다")
    void cancelled() {
        // given
        cancelled = true;

        // when · then
        assertThat(scan(APP)).isEmpty();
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
