package tanager.ui.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.ArtifactReport;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationLabels;
import tanager.domain.history.PastConversation;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ChangeSummary;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.TouchedFile;
import tanager.ui.i18n.Msg;

/** 산출물 보고 → 화면 줄(FR-TK-12, #330). 글자는 테스트 JVM 의 한국어다. */
class ArtifactNodesTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath WORK = path("/home/user/work");
    private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");
    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final ConversationId ID = new ConversationId("0a1b2c3d-0000-4000-8000-000000000001");

    private static WorkspacePath path(String raw) {
        return WorkspacePath.of(UBUNTU, raw).value().orElseThrow();
    }

    private static List<FileNode> nodes(ArtifactPart... parts) {
        return ArtifactNodes.of(
                new ArtifactReport(ConversationScope.of(WORK), List.of(parts), true),
                ConversationTitles.NONE,
                NOW,
                UTC);
    }

    @Test
    @DisplayName("대화마다 만든 파일 · 고친 파일로 나누고, 이름 뒤에 담긴 폴더(고른 폴더 안은 상대 경로)를 붙이며 지금 없는 파일은 흐리게 보인다")
    void splitsCreatedAndEdited() {
        // when
        List<FileNode> groups = nodes(
                new ArtifactPart.Files(new ConversationFiles(
                        new ProviderId("claude-code"),
                        ID,
                        NOW,
                        List.of(
                                new TouchedFile(path("/home/user/work/src/A.java"), TouchedFile.Change.CREATED, true),
                                new TouchedFile(path("/etc/hosts"), TouchedFile.Change.EDITED, false)),
                        3)),
                new ArtifactPart.OlderConversations(7));

        // then
        assertThat(groups).hasSize(1);
        assertThat(groups.getFirst().detail()).isEqualTo("5");
        FileNode conversation = groups.getFirst().children().getFirst();
        assertThat(conversation.label()).isEqualTo("대화 0a1b2c3d");
        assertThat(conversation.detail()).isEqualTo("오늘 03:00");
        assertThat(conversation.children()).extracting(FileNode::label).containsExactly("만든 파일", "고친 파일", "그 밖에 3개");
        FileNode created = conversation.children().get(0).children().getFirst();
        FileNode edited = conversation.children().get(1).children().getFirst();
        assertThat(created.label()).isEqualTo("A.java · src");
        assertThat(created.dim()).isFalse();
        assertThat(edited.label()).isEqualTo("hosts · /etc");
        assertThat(edited.dim()).isTrue();
        assertThat(edited.target().orElseThrow().exists()).isFalse();
        assertThat(groups.getFirst().children().getLast().label()).isEqualTo("더 오래된 대화 7개는 읽지 않았다");
    }

    @Test
    @DisplayName("임시 폴더 · 작업 폴더는 크기 · 시각이 붙은 폴더 줄이고, 빈 묶음은 없다")
    void foldersHaveSizes() {
        // when
        List<FileNode> groups = nodes(
                new ArtifactPart.Temporary(
                        ID,
                        ArtifactPart.TemporaryKind.TASKS,
                        new StoredItem(path("/tmp/t"), 3 * 1024 * 1024 / 2, 4, false, Optional.of(NOW))),
                new ArtifactPart.Worktree(new StoredItem(
                        path("/home/user/work/.claude/worktrees/agent-a1"), 5L << 30, 9, true, Optional.empty())));

        // then
        assertThat(groups).extracting(FileNode::id).containsExactly("temporary", "worktrees");
        FileNode tasks = groups.getFirst().children().getFirst();
        assertThat(tasks.label()).isEqualTo("작업 출력 · 대화 0a1b2c3d");
        assertThat(tasks.detail()).isEqualTo("1.5 MB · 오늘 03:00");
        assertThat(tasks.target()).contains(new FileNode.Target(path("/tmp/t"), FileNode.Opens.FOLDER, true));
        assertThat(groups.getLast().children().getFirst().label()).isEqualTo("agent-a1");
        assertThat(groups.getLast().children().getFirst().detail()).isEqualTo("5.0 GB 이상");
    }

    @Test
    @DisplayName("사이드바가 가진 대화 제목이 있으면 대화 묶음 · 임시 폴더 줄의 이름으로 쓰고, ID 는 툴팁에 남긴다")
    void usesKnownTitles() {
        // given
        ConversationTitles titles = ConversationTitlesTest.titles(UBUNTU, ID, Optional.of("로그인 고치기"));
        List<ArtifactPart> parts = List.of(
                new ArtifactPart.Files(new ConversationFiles(
                        new ProviderId("claude-code"),
                        ID,
                        NOW,
                        List.of(new TouchedFile(path("/etc/hosts"), TouchedFile.Change.EDITED, true)),
                        0)),
                new ArtifactPart.Temporary(
                        ID,
                        ArtifactPart.TemporaryKind.TASKS,
                        new StoredItem(path("/tmp/t"), 1, 1, false, Optional.empty())));

        // when
        List<FileNode> groups =
                ArtifactNodes.of(new ArtifactReport(ConversationScope.of(WORK), parts, true), titles, NOW, UTC);

        // then
        FileNode conversation = groups.getFirst().children().getFirst();
        assertThat(conversation.label()).isEqualTo("로그인 고치기");
        assertThat(conversation.id()).isEqualTo(ID.value());
        assertThat(conversation.detail()).isEqualTo("오늘 03:00");
        assertThat(conversation.tooltip()).startsWith("로그인 고치기").contains(ID.value());
        assertThat(groups.getLast().children().getFirst().label()).isEqualTo("작업 출력 · 로그인 고치기");
    }

    @Test
    @DisplayName("보관한 대화는 사이드바처럼 흐리게, 툴팁에 보관 표시와 함께 보인다 — 숨기지 않고 그 대화의 파일 줄은 그대로다(#408)")
    void archivedConversationsAreDim() {
        // given
        PastConversation archived =
                ConversationTitlesTest.conversation(UBUNTU, ID, Optional.of("요약"), Optional.empty());
        ConversationTitles titles = ConversationTitles.of(
                ConversationTitlesTest.listed(archived),
                ConversationLabels.empty()
                        .rename(archived.key(), Optional.of("로그인 버그"))
                        .value()
                        .orElseThrow()
                        .archive(archived.key(), true));
        List<ArtifactPart> parts = List.of(
                new ArtifactPart.Files(new ConversationFiles(
                        new ProviderId("claude-code"),
                        ID,
                        NOW,
                        List.of(new TouchedFile(path("/etc/hosts"), TouchedFile.Change.EDITED, true)),
                        0)),
                new ArtifactPart.Temporary(
                        ID,
                        ArtifactPart.TemporaryKind.TASKS,
                        new StoredItem(path("/tmp/t"), 1, 1, false, Optional.empty())));

        // when
        List<FileNode> groups =
                ArtifactNodes.of(new ArtifactReport(ConversationScope.of(WORK), parts, true), titles, NOW, UTC);

        // then
        FileNode conversation = groups.getFirst().children().getFirst();
        assertThat(conversation.label()).isEqualTo("로그인 버그");
        assertThat(conversation.dim()).isTrue();
        assertThat(conversation.tooltip()).contains("보관한 대화");
        FileNode file = conversation.children().getFirst().children().getFirst();
        assertThat(file.dim()).isFalse();
        FileNode tasks = groups.getLast().children().getFirst();
        assertThat(tasks.label()).isEqualTo("작업 출력 · 로그인 버그");
        assertThat(tasks.dim()).isTrue();
        assertThat(tasks.tooltip()).contains("보관한 대화");
    }

    @Test
    @DisplayName("보관하지 않은 대화는 흐리지 않다(#408)")
    void keptConversationsAreNotDim() {
        // when
        List<FileNode> groups = nodes(new ArtifactPart.Files(new ConversationFiles(
                new ProviderId("claude-code"),
                ID,
                NOW,
                List.of(new TouchedFile(path("/etc/hosts"), TouchedFile.Change.EDITED, true)),
                0)));

        // then
        FileNode conversation = groups.getFirst().children().getFirst();
        assertThat(conversation.dim()).isFalse();
        assertThat(conversation.tooltip()).doesNotContain("보관한 대화");
    }

    @Test
    @DisplayName("담긴 폴더는 폴더 경계로 자른다 — 이름이 비슷한 옆 폴더는 밖이다")
    void relativePaths() {
        assertThat(ArtifactNodes.fileLabel(WORK, path("/home/user/work2/a"))).isEqualTo("a · /home/user/work2");
        assertThat(ArtifactNodes.fileLabel(WORK, path("/home/user/work/a"))).isEqualTo("a");
        assertThat(ArtifactNodes.fileLabel(WORK, path("/home/user/work/x/y/a"))).isEqualTo("a · x/y");
    }

    private static final ProviderId CLAUDE = new ProviderId("claude-code");
    private static final TouchedFile A =
            new TouchedFile(path("/home/user/work/a.txt"), TouchedFile.Change.EDITED, true);
    private static final TouchedFile B =
            new TouchedFile(path("/home/user/work/b.bin"), TouchedFile.Change.EDITED, true);
    private static final TouchedFile C =
            new TouchedFile(path("/home/user/work/c.txt"), TouchedFile.Change.EDITED, false);
    private static final TouchedFile D =
            new TouchedFile(path("/home/user/work/d.txt"), TouchedFile.Change.EDITED, true);

    private static FileNode file(FileNode conversation, String label) {
        return conversation.children().stream()
                .flatMap(group -> group.children().stream())
                .filter(node -> node.label().equals(label))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("바뀐 줄을 세었으면 파일 옆에 +N −M, 대화 옆에 합계를 보이고 바뀐 내용을 볼 수 있다")
    void showsChangedLines() {
        // when
        List<FileNode> groups = nodes(
                new ArtifactPart.Files(new ConversationFiles(CLAUDE, ID, NOW, List.of(A, B, C, D), 0)),
                new ArtifactPart.Changes(
                        ID,
                        Map.of(
                                A.file(), ChangeSummary.counted(12, 1),
                                B.file(), ChangeSummary.of(ChangeSummary.Kind.BINARY),
                                C.file(), ChangeSummary.counted(0, 4),
                                D.file(), ChangeSummary.of(ChangeSummary.Kind.TOO_LARGE))));

        // then
        FileNode conversation = groups.getFirst().children().getFirst();
        assertThat(conversation.detail()).isEqualTo("+12 −5 · 2개 못 셈 · 오늘 03:00");
        assertThat(conversation.tooltip()).contains(Msg.ARTIFACTS_LINES_BASIS.text());
        FileNode a = file(conversation, "a.txt");
        assertThat(a.detail()).isEqualTo("+12 −1");
        assertThat(a.tooltip()).isEqualTo(A.file().path() + " · " + Msg.ARTIFACTS_LINES_BASIS.text());
        assertThat(file(conversation, "b.bin").tooltip()).isEqualTo(B.file().path());
        assertThat(a.target().orElseThrow().change()).contains(new ChangedFile(CLAUDE, ID, A));
        assertThat(file(conversation, "b.bin").detail()).isEqualTo("이진 파일");
        assertThat(file(conversation, "b.bin").target().orElseThrow().change()).isPresent();
        assertThat(file(conversation, "c.txt").detail()).isEqualTo("+0 −4 · 지금 없음");
        assertThat(file(conversation, "d.txt").detail()).isEqualTo("너무 커서 세지 않음");
    }

    @Test
    @DisplayName("스냅샷이 없는 파일은 숫자 대신 비교할 이전 내용이 없다고 보이고 바뀐 내용을 열 수 없다")
    void noSnapshot() {
        // when
        List<FileNode> groups = nodes(
                new ArtifactPart.Files(new ConversationFiles(CLAUDE, ID, NOW, List.of(A), 0)),
                new ArtifactPart.Changes(ID, Map.of(A.file(), ChangeSummary.of(ChangeSummary.Kind.NO_SNAPSHOT))));

        // then
        FileNode conversation = groups.getFirst().children().getFirst();
        FileNode a = file(conversation, "a.txt");
        assertThat(a.detail()).isEqualTo("비교할 이전 내용 없음");
        assertThat(a.target().orElseThrow().change()).isEmpty();
        assertThat(conversation.detail()).isEqualTo("1개 못 셈 · 오늘 03:00");
        assertThat(conversation.tooltip()).doesNotContain(Msg.ARTIFACTS_LINES_BASIS.text());
    }

    @Test
    @DisplayName("세는 시간을 넘어 한 파일도 못 센 대화도 못 셈을 보인다 — 아직 세지 않은 대화에는 없다(#374)")
    void notCountedConversation() {
        // when
        List<FileNode> counted = nodes(
                new ArtifactPart.Files(new ConversationFiles(CLAUDE, ID, NOW, List.of(A, C), 0)),
                new ArtifactPart.Changes(ID, Map.of()));
        List<FileNode> waiting =
                nodes(new ArtifactPart.Files(new ConversationFiles(CLAUDE, ID, NOW, List.of(A, C), 0)));

        // then
        assertThat(counted.getFirst().children().getFirst().detail()).isEqualTo("2개 못 셈 · 오늘 03:00");
        assertThat(waiting.getFirst().children().getFirst().detail()).isEqualTo("오늘 03:00");
    }

    @Test
    @DisplayName("계산 예산을 넘어 근사로 센 수는 ≈ 를 붙인다 — 대화 합계도(#374)")
    void approximate() {
        // when
        List<FileNode> groups = nodes(
                new ArtifactPart.Files(new ConversationFiles(CLAUDE, ID, NOW, List.of(A, C), 0)),
                new ArtifactPart.Changes(
                        ID, Map.of(A.file(), ChangeSummary.estimated(3, 3), C.file(), ChangeSummary.counted(1, 0))));

        // then
        FileNode conversation = groups.getFirst().children().getFirst();
        assertThat(file(conversation, "a.txt").detail()).isEqualTo("≈+3 −3");
        assertThat(conversation.detail()).isEqualTo("≈+4 −3 · 오늘 03:00");
    }

    @Test
    @DisplayName("아직 세지 않은 파일은 숫자 없이 보이고 바뀐 내용은 열 수 있다")
    void notCountedYet() {
        // when
        List<FileNode> groups = nodes(new ArtifactPart.Files(new ConversationFiles(CLAUDE, ID, NOW, List.of(A), 0)));

        // then
        FileNode a = file(groups.getFirst().children().getFirst(), "a.txt");
        assertThat(a.detail()).isEmpty();
        assertThat(a.target().orElseThrow().change()).contains(new ChangedFile(CLAUDE, ID, A));
    }
}
