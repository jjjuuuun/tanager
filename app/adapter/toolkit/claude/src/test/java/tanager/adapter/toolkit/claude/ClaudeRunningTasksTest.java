package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ConversationProcess;
import tanager.application.port.out.ConversationQuery;
import tanager.domain.history.ConversationId;
import tanager.domain.history.RunningTask;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 실행 중인 대화의 서브에이전트 · 백그라운드 명령 읽기(#378). 파일은 모두 합성이다 — 키 모양만 실제 형식(Claude Code 2.1.3xx)을 따르고 값은 지어낸
 * 것이다.
 */
class ClaudeRunningTasksTest {
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");
    private static final WorkspacePath HOME =
            WorkspacePath.of(UBUNTU, "/home/me").value().orElseThrow();
    private static final ConversationId C1 = new ConversationId("c-1");
    private static final Instant SINCE = Instant.parse("2026-12-07T01:00:00Z");
    private static final ConversationProcess PROCESS = new ConversationProcess(C1, 1497, "777", Optional.of(SINCE));
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path hostHome;

    private Path project;
    private Path subagents;
    private Path transcript;
    private final AtomicReference<Instant> now = new AtomicReference<>(SINCE.plusSeconds(600));
    private final List<String> opened = new ArrayList<>();
    private final AtomicLong readBytes = new AtomicLong();
    // 서브에이전트 폴더 목록을 읽은 횟수
    private final AtomicInteger listings = new AtomicInteger();
    // 목록이 줄 속성을 바꿔 끼운다(파일 이름 → 수정 시각) — 판정이 목록의 속성을 쓰는지 본다
    private final Map<String, Instant> listedTimes = new HashMap<>();
    private ClaudeProjectsImporter importer;

    @BeforeEach
    void folders() throws IOException {
        project = Files.createDirectories(
                hostHome.resolve(".claude").resolve("projects").resolve("-home-me-app"));
        subagents = Files.createDirectories(project.resolve("c-1").resolve("subagents"));
        transcript = project.resolve("c-1.jsonl");
        Files.writeString(transcript, "");
        importer = new ClaudeProjectsImporter(
                file -> {
                    opened.add(file.getFileName().toString());
                    return new CountingStream(Files.newInputStream(file), readBytes);
                },
                now::get,
                new FolderEntries() {
                    @Override
                    public FileTime modified(Path folder) throws IOException {
                        return FolderEntries.SYSTEM.modified(folder);
                    }

                    @Override
                    public void list(Path folder, BiConsumer<Path, BasicFileAttributes> each) throws IOException {
                        if (folder.endsWith("subagents")) {
                            listings.incrementAndGet();
                        }
                        FolderEntries.SYSTEM.list(folder, (file, attributes) -> {
                            Instant at = listedTimes.get(file.getFileName().toString());
                            each.accept(file, at == null ? attributes : new Retimed(attributes, FileTime.from(at)));
                        });
                    }
                });
    }

    /** 수정 시각만 바꾼 속성. */
    private record Retimed(BasicFileAttributes base, FileTime modified) implements BasicFileAttributes {
        @Override
        public FileTime lastModifiedTime() {
            return modified;
        }

        @Override
        public FileTime lastAccessTime() {
            return base.lastAccessTime();
        }

        @Override
        public FileTime creationTime() {
            return base.creationTime();
        }

        @Override
        public boolean isRegularFile() {
            return base.isRegularFile();
        }

        @Override
        public boolean isDirectory() {
            return base.isDirectory();
        }

        @Override
        public boolean isSymbolicLink() {
            return base.isSymbolicLink();
        }

        @Override
        public boolean isOther() {
            return base.isOther();
        }

        @Override
        public long size() {
            return base.size();
        }

        @Override
        public Object fileKey() {
            return base.fileKey();
        }
    }

    private ConversationQuery query() {
        return new ConversationQuery(
                UBUNTU, HOME, Map.of(), Map.of(), path -> path.equals(HOME) ? Optional.of(hostHome) : Optional.empty());
    }

    private List<RunningTask> tasks() {
        return importer.tasks(query(), PROCESS).orElseThrow();
    }

    // ---- 서브에이전트 ----

    private void agent(String id, String meta, Instant firstLine, Instant lastWrite) throws IOException {
        Path log = subagents.resolve("agent-" + id + ".jsonl");
        ObjectNode first = JSON.createObjectNode()
                .put("parentUuid", (String) null)
                .put("isSidechain", true)
                .put("agentId", id)
                .put("type", "user");
        first.putObject("message").put("role", "user").put("content", "합성 지시문 ".repeat(50));
        first.put("timestamp", firstLine.toString());
        Files.writeString(log, first + "\n{\"type\":\"assistant\",\"timestamp\":\"" + lastWrite + "\"}\n");
        Files.setLastModifiedTime(log, FileTime.from(lastWrite));
        Path metaFile = subagents.resolve("agent-" + id + ".meta.json");
        Files.writeString(metaFile, meta);
        Files.setLastModifiedTime(metaFile, FileTime.from(firstLine));
    }

    private static String meta(String type, String description, boolean finished) {
        ObjectNode meta = JSON.createObjectNode()
                .put("agentType", type)
                .put("isBuiltIn", true)
                .put("description", description)
                .put("toolUseId", "toolu_synthetic")
                .put("spawnDepth", 1)
                .put("requestShape", "background");
        if (finished) {
            meta.put("finished", true);
        }
        return meta.toString();
    }

    @Test
    @DisplayName("끝났다는 표시가 없는 서브에이전트는 실행 중이다 — 이름은 설명, 종류, 시작은 기록 첫 줄의 시각")
    void runningSubagent() throws IOException {
        // given
        agent("a1", meta("reviewer", "PR 리뷰", false), SINCE.plusSeconds(60), SINCE.plusSeconds(500));

        // when / then
        assertThat(tasks())
                .containsExactly(new RunningTask(
                        RunningTask.Kind.SUBAGENT,
                        "a1",
                        "PR 리뷰",
                        Optional.of("reviewer"),
                        Optional.of(SINCE.plusSeconds(60))));
    }

    @Test
    @DisplayName("finished 가 true 인 서브에이전트는 끝났다 — 빠진다")
    void finishedSubagent() throws IOException {
        // given
        agent("a1", meta("reviewer", "PR 리뷰", true), SINCE.plusSeconds(60), SINCE.plusSeconds(500));

        // when / then
        assertThat(tasks()).isEmpty();
    }

    @Test
    @DisplayName("이 프로세스가 시작하기 전에 마지막으로 쓴 서브에이전트(전 실행이 비정상 종료하며 남긴 것)는 빠진다")
    void staleFromEarlierRun() throws IOException {
        // given
        agent("a1", meta("reviewer", "전 실행", false), SINCE.minusSeconds(900), SINCE.minusSeconds(30));

        // when / then
        assertThat(tasks()).isEmpty();
    }

    @Test
    @DisplayName("한 시간 넘게 기록을 쓰지 않은 서브에이전트는 멈춘 것으로 보고 뺀다")
    void idleTooLong() throws IOException {
        // given
        agent("a1", meta("reviewer", "멈춤", false), SINCE.plusSeconds(10), SINCE.plusSeconds(20));
        now.set(SINCE.plusSeconds(20).plus(SubagentFiles.IDLE_LIMIT).plusSeconds(1));

        // when / then
        assertThat(tasks()).isEmpty();
    }

    @Test
    @DisplayName("이름의 줄바꿈 · 제어 문자는 접고, 토큰 같은 비밀값은 가린다")
    void subagentLabelIsCleanedAndMasked() throws IOException {
        // given
        String token = "sk" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7r8";
        agent(
                "a1",
                meta("general-purpose", "배포\n확인 TOKEN=" + token + " <b>굵게</b>", false),
                SINCE.plusSeconds(1),
                SINCE.plusSeconds(2));

        // when
        RunningTask task = tasks().getFirst();

        // then
        assertThat(task.label()).doesNotContain("\n").doesNotContain(token).contains(SecretMask.MASK);
        assertThat(task.label()).contains("<b>굵게</b>");
    }

    @Test
    @DisplayName("설명이 없으면 종류를 이름으로 쓴다")
    void typeAsLabel() throws IOException {
        // given
        agent("a1", "{\"agentType\":\"Explore\"}", SINCE.plusSeconds(1), SINCE.plusSeconds(2));

        // when / then
        assertThat(tasks()).extracting(RunningTask::label).containsExactly("Explore");
    }

    @Test
    @DisplayName("agent-<id>.meta.json 이 아닌 파일은 열지 않는다")
    void opensOnlyMetaFiles() throws IOException {
        // given
        Files.writeString(subagents.resolve("notes.json"), "{}");
        Files.writeString(subagents.resolve("agent-x.meta.json.bak"), "{}");

        // when
        List<RunningTask> found = tasks();

        // then
        assertThat(found).isEmpty();
        assertThat(opened).doesNotContain("notes.json", "agent-x.meta.json.bak");
    }

    @Test
    @DisplayName("바뀌지 않은 메타 파일과 이미 읽은 시작 시각은 다시 열지 않는다")
    void cachesUnchangedFiles() throws IOException {
        // given
        agent("a1", meta("reviewer", "PR 리뷰", false), SINCE.plusSeconds(60), SINCE.plusSeconds(500));
        tasks();
        opened.clear();

        // when
        List<RunningTask> again = tasks();

        // then
        assertThat(again).hasSize(1);
        assertThat(opened).doesNotContain("agent-a1.meta.json", "agent-a1.jsonl");
    }

    @Test
    @DisplayName("메타가 다시 쓰여 finished 가 붙으면 다음 확인에서 빠진다")
    void finishLater() throws IOException {
        // given
        agent("a1", meta("reviewer", "PR 리뷰", false), SINCE.plusSeconds(60), SINCE.plusSeconds(500));
        assertThat(tasks()).hasSize(1);

        // when
        Path metaFile = subagents.resolve("agent-a1.meta.json");
        Files.writeString(metaFile, meta("reviewer", "PR 리뷰", true));
        Files.setLastModifiedTime(metaFile, FileTime.from(SINCE.plusSeconds(550)));

        // then
        assertThat(tasks()).isEmpty();
    }

    // ---- 백그라운드 명령 ----

    private static String bash(String useId, String command, Optional<String> description, Instant at) {
        ObjectNode line = JSON.createObjectNode().put("type", "assistant").put("timestamp", at.toString());
        ObjectNode block = line.putObject("message").putArray("content").addObject();
        block.put("type", "tool_use").put("id", useId).put("name", "Bash");
        ObjectNode input = block.putObject("input").put("command", command);
        description.ifPresent(d -> input.put("description", d));
        input.put("run_in_background", true);
        return line.toString();
    }

    private static String launched(String useId, String taskId, Instant at) {
        ObjectNode line = JSON.createObjectNode().put("type", "user").put("timestamp", at.toString());
        line.putObject("message")
                .putArray("content")
                .addObject()
                .put("tool_use_id", useId)
                .put("type", "tool_result")
                .put("content", "Command running in background with ID: " + taskId);
        line.putObject("toolUseResult")
                .put("stdout", "")
                .put("stderr", "")
                .put("interrupted", false)
                .put("backgroundTaskId", taskId);
        return line.toString();
    }

    private static String notification(String taskId, String status) {
        return "<task-notification>\n<task-id>" + taskId + "</task-id>\n<tool-use-id>toolu_x</tool-use-id>\n"
                + "<status>" + status + "</status>\n<summary>합성 요약</summary>\n</task-notification>";
    }

    private static String enqueued(String taskId, String status) {
        return JSON.createObjectNode()
                .put("type", "queue-operation")
                .put("operation", "enqueue")
                .put("timestamp", "2026-12-07T02:00:00Z")
                .put("content", notification(taskId, status))
                .toString();
    }

    private static String delivered(String taskId, String status) {
        ObjectNode line = JSON.createObjectNode().put("type", "user").put("timestamp", "2026-12-07T02:00:00Z");
        line.putObject("message").put("role", "user").put("content", notification(taskId, status));
        return line.toString();
    }

    private void append(String... lines) throws IOException {
        Files.writeString(
                transcript, String.join("\n", lines) + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
    }

    @Test
    @DisplayName("백그라운드로 돌린 Bash 는 결과에 작업 ID 가 오면 실행 중이다 — 이름은 설명, 시작은 호출 시각")
    void runningCommand() throws IOException {
        // given
        append(
                bash("toolu_1", "./gradlew check", Optional.of("전체 검사"), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));

        // when / then
        assertThat(tasks())
                .containsExactly(new RunningTask(
                        RunningTask.Kind.COMMAND,
                        "bq1",
                        "전체 검사",
                        Optional.empty(),
                        Optional.of(SINCE.plusSeconds(30))));
    }

    @Test
    @DisplayName("작업 알림(완료 · 실패 · 중지)이 오면 끝났다 — 대기열 줄이든 사용자 줄이든")
    void notificationEndsCommand() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)),
                bash("toolu_2", "make b", Optional.empty(), SINCE.plusSeconds(32)),
                launched("toolu_2", "bq2", SINCE.plusSeconds(33)),
                bash("toolu_3", "make c", Optional.empty(), SINCE.plusSeconds(34)),
                launched("toolu_3", "bq3", SINCE.plusSeconds(35)));
        assertThat(tasks()).hasSize(3);

        // when
        append(enqueued("bq1", "completed"), delivered("bq2", "killed"));

        // then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq3");
    }

    @Test
    @DisplayName("결과 안에 인용된 알림 글자(도구 결과 · 다른 줄 종류)는 끝으로 보지 않는다")
    void quotedNotificationIgnored() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));
        ObjectNode quoted = JSON.createObjectNode().put("type", "user");
        quoted.putObject("message")
                .putArray("content")
                .addObject()
                .put("type", "tool_result")
                .put("tool_use_id", "toolu_9")
                .put("content", notification("bq1", "completed"));
        append(quoted.toString());

        // when / then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq1");
    }

    @Test
    @DisplayName("설명이 없으면 명령 첫 줄을 이름으로 쓰고 비밀값은 가린다")
    void commandLabelMasked() throws IOException {
        // given
        String token = "ghp" + "Q1w2E3r4T5y6U7i8O9p0A1s2D3f4G5h6J7k8L9";
        append(
                bash(
                        "toolu_1",
                        "curl -H \"Authorization: Bearer " + token + "\" https://example.test\nsecond line",
                        Optional.empty(),
                        SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));

        // when
        RunningTask task = tasks().getFirst();

        // then
        assertThat(task.label()).startsWith("curl").doesNotContain(token).doesNotContain("second line");
    }

    @Test
    @DisplayName("이 프로세스가 시작하기 전에 띄운 명령은 빠진다 — Claude Code 가 끝날 때 함께 끝났다")
    void commandFromEarlierRun() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.minusSeconds(60)),
                launched("toolu_1", "bq1", SINCE.minusSeconds(59)));

        // when / then
        assertThat(tasks()).isEmpty();
    }

    @Test
    @DisplayName("기록이 바뀌지 않으면 다시 열지 않고, 덧붙으면 이어 읽는다")
    void readsOnlyAppendedBytes() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));
        tasks();
        opened.clear();
        long before = readBytes.get();

        // when
        tasks();

        // then
        assertThat(opened).doesNotContain("c-1.jsonl");

        // when
        String tail = enqueued("bq1", "completed");
        append(tail);
        List<RunningTask> after = tasks();

        // then
        assertThat(after).isEmpty();
        assertThat(readBytes.get() - before).isLessThanOrEqualTo(tail.length() * 3L + 1);
    }

    @Test
    @DisplayName("처음 보는 큰 기록은 끝부분만 읽는다")
    void readsOnlyWindowOfLargeTranscript() throws IOException {
        // given
        String filler = "{\"type\":\"progress\",\"data\":\"" + "x".repeat(1000) + "\"}\n";
        StringBuilder big = new StringBuilder();
        while (big.length() < BackgroundCommands.INITIAL_WINDOW * 2) {
            big.append(filler);
        }
        Files.writeString(transcript, big);
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));

        // when
        List<RunningTask> found = tasks();

        // then
        assertThat(found).extracting(RunningTask::id).containsExactly("bq1");
        assertThat(readBytes.get()).isLessThan(BackgroundCommands.INITIAL_WINDOW + 64 * 1024);
    }

    private static String stop(String tool, String useId, String key, String taskId) {
        ObjectNode line = JSON.createObjectNode().put("type", "assistant").put("timestamp", "2026-12-07T02:00:00Z");
        ObjectNode block = line.putObject("message").putArray("content").addObject();
        block.put("type", "tool_use").put("id", useId).put("name", tool);
        block.putObject("input").put(key, taskId);
        return line.toString();
    }

    private static String stopResult(String useId, boolean error) {
        ObjectNode line = JSON.createObjectNode().put("type", "user").put("timestamp", "2026-12-07T02:00:01Z");
        ObjectNode block = line.putObject("message").putArray("content").addObject();
        block.put("tool_use_id", useId).put("type", "tool_result").put("content", "합성 결과");
        if (error) {
            block.put("is_error", true);
        }
        line.putObject("toolUseResult").put("message", "합성").put("task_id", "x");
        return line.toString();
    }

    @Test
    @DisplayName("멈추기 도구(TaskStop · 옛 KillShell)가 오류 없이 끝나면 그 명령은 끝났다 — 오류면 그대로 둔다")
    void stopToolEndsCommand() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)),
                bash("toolu_2", "make b", Optional.empty(), SINCE.plusSeconds(32)),
                launched("toolu_2", "bq2", SINCE.plusSeconds(33)),
                bash("toolu_3", "make c", Optional.empty(), SINCE.plusSeconds(34)),
                launched("toolu_3", "bq3", SINCE.plusSeconds(35)));
        assertThat(tasks()).hasSize(3);

        // when
        append(
                stop("TaskStop", "toolu_s1", "task_id", "bq1"),
                stopResult("toolu_s1", false),
                stop("KillShell", "toolu_s2", "shell_id", "bq2"),
                stopResult("toolu_s2", false),
                stop("TaskStop", "toolu_s3", "task_id", "bq3"),
                stopResult("toolu_s3", true));

        // then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq3");
    }

    @Test
    @DisplayName("끝을 뜻하지 않는 상태의 알림은 끝으로 보지 않는다")
    void nonFinalStatusKeepsCommand() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));

        // when
        append(enqueued("bq1", "running"));

        // then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq1");
    }

    @Test
    @DisplayName("부모 기록의 알림 · 멈추기로 끝난 서브에이전트는 메타에 끝 표시가 없어도 빠진다")
    void parentNoticeEndsSubagent() throws IOException {
        // given
        agent("a1", meta("reviewer", "PR 리뷰", false), SINCE.plusSeconds(60), SINCE.plusSeconds(500));
        agent("a2", meta("Explore", "찾기", false), SINCE.plusSeconds(61), SINCE.plusSeconds(500));
        agent("a3", meta("Plan", "계획", false), SINCE.plusSeconds(62), SINCE.plusSeconds(500));
        assertThat(tasks()).hasSize(3);

        // when
        append(
                enqueued("a1", "completed"),
                stop("TaskStop", "toolu_s1", "task_id", "a2"),
                stopResult("toolu_s1", false));

        // then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("a3");
    }

    @Test
    @DisplayName("오래전에 쓴 메타가 많은 폴더도 열지 않고 시각으로 거른다 — 지금 도는 것만 연다")
    void manyOldMetasAreNotOpened() throws IOException {
        // given
        for (int i = 0; i < 1200; i++) {
            Path metaFile = subagents.resolve("agent-old" + i + ".meta.json");
            Files.writeString(metaFile, meta("Explore", "옛 일 " + i, true));
            Files.setLastModifiedTime(metaFile, FileTime.from(SINCE.minusSeconds(86_400 + i)));
        }
        agent("a1", meta("reviewer", "PR 리뷰", false), SINCE.plusSeconds(60), SINCE.plusSeconds(500));

        // when
        List<RunningTask> found = tasks();
        List<String> first = List.copyOf(opened);
        opened.clear();
        tasks();

        // then
        assertThat(found).extracting(RunningTask::id).containsExactly("a1");
        assertThat(first).noneMatch(name -> name.startsWith("agent-old"));
        assertThat(opened).noneMatch(name -> name.startsWith("agent-"));
    }

    @Test
    @DisplayName("줄바꿈으로 끝나지 않은 마지막 줄은 다음에 줄이 끝난 뒤 읽는다")
    void partialLastLineWaits() throws IOException {
        // given
        append(bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)));
        String line = launched("toolu_1", "bq1", SINCE.plusSeconds(31));
        Files.writeString(transcript, line.substring(0, 40), StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        assertThat(tasks()).isEmpty();

        // when
        Files.writeString(transcript, line.substring(40) + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);

        // then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq1");
    }

    @Test
    @DisplayName("읽기 단위보다 긴 줄도 이어 붙여 읽고, 상한을 넘는 줄은 건너뛰되 그 뒤 줄은 읽는다")
    void longLines() throws IOException {
        // given
        tasks();
        String longCommand = "echo " + "y".repeat(300 * 1024);
        String huge = "{\"type\":\"user\",\"backgroundTaskId\":\"" + "z".repeat(BackgroundCommands.MAX_LINE) + "\"}";

        // when
        append(
                bash("toolu_1", longCommand, Optional.of("긴 명령"), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)),
                huge,
                bash("toolu_2", "make b", Optional.empty(), SINCE.plusSeconds(32)),
                launched("toolu_2", "bq2", SINCE.plusSeconds(33)));

        // then
        assertThat(tasks()).extracting(RunningTask::label).containsExactly("긴 명령", "make b");
    }

    @Test
    @DisplayName("기록이 줄어들면(다시 쓰였으면) 처음부터 다시 읽는다")
    void shrunkTranscriptResets() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)),
                bash("toolu_2", "make b", Optional.empty(), SINCE.plusSeconds(32)),
                launched("toolu_2", "bq2", SINCE.plusSeconds(33)));
        assertThat(tasks()).hasSize(2);

        // when
        Files.writeString(
                transcript,
                bash("toolu_9", "make z", Optional.empty(), SINCE.plusSeconds(40)) + "\n"
                        + launched("toolu_9", "bq9", SINCE.plusSeconds(41)) + "\n");

        // then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq9");
    }

    private static String attached(String taskId, String status, boolean fromTask) {
        ObjectNode line = JSON.createObjectNode().put("type", "attachment").put("timestamp", "2026-12-07T02:00:00Z");
        ObjectNode attachment = line.putObject("attachment")
                .put("type", "queued_command")
                .put("prompt", notification(taskId, status))
                .put("commandMode", fromTask ? "task-notification" : "prompt");
        attachment.putObject("origin").put("kind", fromTask ? "task-notification" : "user");
        return line.toString();
    }

    @Test
    @DisplayName("대화가 도는 중에 온 끝 알림(첨부 줄)도 끝이다 — 출처가 작업 알림일 때만")
    void attachmentNoticeEndsCommand() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)),
                bash("toolu_2", "make b", Optional.empty(), SINCE.plusSeconds(32)),
                launched("toolu_2", "bq2", SINCE.plusSeconds(33)));
        assertThat(tasks()).hasSize(2);

        // when
        append(attached("bq1", "completed", true), attached("bq2", "completed", false));

        // then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq2");
    }

    @Test
    @DisplayName("대화 기록이 오래(6시간 넘게) 쓰이지 않았으면 끝 알림을 놓쳤을 명령을 뺀다")
    void quietTranscriptHidesCommands() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));
        Files.setLastModifiedTime(transcript, FileTime.from(SINCE.plusSeconds(40)));
        now.set(SINCE.plusSeconds(40).plus(RunningTaskFiles.COMMAND_IDLE_LIMIT).minusSeconds(1));
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq1");

        // when
        now.set(SINCE.plusSeconds(40).plus(RunningTaskFiles.COMMAND_IDLE_LIMIT).plusSeconds(1));

        // then
        assertThat(tasks()).isEmpty();
    }

    @Test
    @DisplayName("서브에이전트 판정은 목록이 준 속성을 쓴다 — 항목마다 속성을 따로 묻지 않는다")
    void usesListedAttributes() throws IOException {
        // given — 디스크의 시각은 전 실행, 목록이 주는 시각은 지금
        agent("a1", meta("reviewer", "PR 리뷰", false), SINCE.minusSeconds(900), SINCE.minusSeconds(30));
        listedTimes.put("agent-a1.jsonl", SINCE.plusSeconds(500));

        // when / then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("a1");
    }

    @Test
    @DisplayName("도는 서브에이전트가 없고 폴더가 그대로면 목록을 다시 읽지 않는다 — 1분이 지나거나 항목이 생기면 다시 읽는다")
    void skipsUnchangedFolderWithoutRunning() throws IOException {
        // given
        agent("old", meta("Explore", "옛 일", true), SINCE.minusSeconds(900), SINCE.minusSeconds(800));
        Files.setLastModifiedTime(subagents, FileTime.from(SINCE.minusSeconds(800)));
        assertThat(tasks()).isEmpty();
        int first = listings.get();

        // when — 바뀐 것 없이 다음 확인
        now.set(now.get().plusSeconds(5));
        tasks();
        int unchanged = listings.get() - first;

        // when — 1분이 지남
        now.set(now.get().plus(SubagentFiles.RELIST));
        tasks();
        int afterRelist = listings.get() - first;

        // when — 새 서브에이전트가 생김
        now.set(now.get().plusSeconds(5));
        agent(
                "a1",
                meta("reviewer", "PR 리뷰", false),
                now.get().minusSeconds(3),
                now.get().minusSeconds(1));
        Files.setLastModifiedTime(subagents, FileTime.from(now.get().minusSeconds(1)));
        List<RunningTask> found = tasks();

        // then
        assertThat(first).isEqualTo(1);
        assertThat(unchanged).isZero();
        assertThat(afterRelist).isEqualTo(1);
        assertThat(found).extracting(RunningTask::id).containsExactly("a1");
    }

    @Test
    @DisplayName("기록을 읽다 I/O 가 실패하면 빈 목록이 아니라 '모름'(비어 있음)으로 알린다 — 부르는 쪽이 직전 값을 두게")
    void ioFailureIsReported() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));
        ClaudeProjectsImporter failing = new ClaudeProjectsImporter(
                file -> {
                    throw new IOException("합성");
                },
                now::get);

        // when / then
        assertThat(failing.tasks(query(), PROCESS)).isEmpty();
    }

    // ---- 프로세스 시작 시각 ----

    @Test
    @DisplayName("sessions/<pid>.json 의 startedAt(밀리초)을 프로세스 시작 시각으로 읽고, 없거나 틀리면 모른다")
    void readsProcessStart() throws IOException {
        // given
        Path sessions = Files.createDirectories(hostHome.resolve(".claude").resolve("sessions"));
        Files.writeString(
                sessions.resolve("1497.json"),
                "{\"pid\":1497,\"sessionId\":\"c-1\",\"procStart\":\"777\",\"startedAt\":" + SINCE.toEpochMilli()
                        + "}");
        Files.writeString(
                sessions.resolve("20.json"),
                "{\"pid\":20,\"sessionId\":\"c-2\",\"procStart\":\"9\",\"startedAt\":\"어제\"}");

        // when / then
        assertThat(importer.processes(query()))
                .containsExactlyInAnyOrder(
                        PROCESS, new ConversationProcess(new ConversationId("c-2"), 20, "9", Optional.empty()));
    }

    // ---- 찾기 ----

    @Test
    @DisplayName("대화 기록이 다른 프로젝트 폴더에 있어도 찾는다 — 서브에이전트 폴더는 기록 옆이다")
    void findsTranscriptInAnyProject() throws IOException {
        // given
        Path other = Files.createDirectories(project.resolveSibling("-home-me-other"));
        Files.move(transcript, other.resolve("c-1.jsonl"));
        Files.move(project.resolve("c-1"), other.resolve("c-1"));
        subagents = other.resolve("c-1").resolve("subagents");
        agent("a1", meta("reviewer", "PR 리뷰", false), SINCE.plusSeconds(60), SINCE.plusSeconds(500));

        // when / then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("a1");
    }

    @Test
    @DisplayName("기록이 아직 없는 대화(첫 메시지 전) · 위치를 모르는 홈은 빈 목록이다")
    void nothingWithoutTranscript() throws IOException {
        // given
        ConversationProcess fresh = new ConversationProcess(new ConversationId("c-new"), 2, "1", Optional.of(SINCE));
        ConversationQuery unknownHome =
                new ConversationQuery(UBUNTU, HOME, Map.of(), Map.of(), path -> Optional.empty());

        // when / then
        assertThat(importer.tasks(query(), fresh)).contains(List.of());
        assertThat(importer.tasks(unknownHome, PROCESS)).contains(List.of());
    }

    @Test
    @DisplayName("서브에이전트와 명령을 함께, 먼저 시작한 것부터 돌려준다")
    void bothKindsInOrder() throws IOException {
        // given
        agent("a1", meta("reviewer", "PR 리뷰", false), SINCE.plusSeconds(60), SINCE.plusSeconds(500));
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.plusSeconds(30)),
                launched("toolu_1", "bq1", SINCE.plusSeconds(31)));

        // when / then
        assertThat(tasks()).extracting(RunningTask::id).containsExactly("bq1", "a1");
    }

    @Test
    @DisplayName("프로세스 시작 시각을 모르면 시각으로 거르지 않는다")
    void noSinceKeepsAll() throws IOException {
        // given
        append(
                bash("toolu_1", "make a", Optional.empty(), SINCE.minusSeconds(60)),
                launched("toolu_1", "bq1", SINCE.minusSeconds(59)));

        // when
        List<RunningTask> found = importer.tasks(query(), new ConversationProcess(C1, 1497, "777"))
                .orElseThrow();

        // then
        assertThat(found).extracting(RunningTask::id).containsExactly("bq1");
    }
}
