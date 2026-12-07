package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.System.Logger.Level;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import tanager.application.port.out.ConversationError;
import tanager.application.port.out.ConversationProcess;
import tanager.application.port.out.ConversationQuery;
import tanager.application.port.out.ConversationScan;
import tanager.application.port.out.ConversationSource;
import tanager.domain.history.ConversationId;
import tanager.domain.history.PastConversation;
import tanager.domain.history.RunningTask;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.domain.history.WorkspacePath;
import tanager.domain.session.ShellLine;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ContextUsage;

/**
 * Claude Code 의 대화 기록({@code ~/.claude/projects/<인코딩된 경로>/<세션ID>.jsonl})을 읽는다(FR-TK-09, ADR-0020). 기록 폴더는 도구함과
 * 같은 {@link ClaudeLocations} 로 정한다 — {@code CLAUDE_CONFIG_DIR} · 설정 {@code userDir} · {@code projectsDir} 로 옮길 수 있다(#251).
 * 폴더 이름의 인코딩은
 * 되돌릴 수 없으므로 파일 안의 {@code cwd} 를 쓴다. 파일마다 앞부분({@link TranscriptHead#MAX_LINES} 줄 · {@link
 * TranscriptHead#MAX_BYTES} 바이트)과 {@code /rename} 이름을 찾을 끝부분({@link TranscriptTail#MAX_BYTES} 바이트, #377)만 읽고, 파일을 쓰지 않는다.
 * 끝부분은 앞부분이 파일 전체를 이미 읽었으면 열지 않고, 결과를 (크기, 수정 시각)으로 기억해 바뀌지 않은 파일은 다시 열지 않는다. 읽은 내용(요약 포함)은 로그에 남기지 않는다 — 로그는 파일 수 · 건너뛴 수 · 걸린
 * 시간뿐이다.
 */
public final class ClaudeProjectsImporter implements ConversationSource {

    private static final System.Logger LOG = System.getLogger(ClaudeProjectsImporter.class.getName());
    private static final String EXTENSION = ".jsonl";

    private final FileOpener opener;
    // 끝부분에서 읽은 /rename 이름(#377). 같은 (크기, 수정 시각)이면 다시 열지 않는다 — 읽을 때 본 파일만 남긴다
    private final Map<Path, TailStamp> tails = new ConcurrentHashMap<>();
    // 실행 중인 대화가 돌리는 일(#378) — 찾은 기록 위치 · 읽은 자리를 기억한다
    private final RunningTaskFiles running;

    /** {@code ServiceLoader} 용. */
    public ClaudeProjectsImporter() {
        this(Files::newInputStream);
    }

    ClaudeProjectsImporter(FileOpener opener) {
        this(opener, InstantSource.system());
    }

    /** @param clock 멈춘 서브에이전트를 가를 지금 시각(#378) */
    ClaudeProjectsImporter(FileOpener opener, InstantSource clock) {
        this(opener, clock, FolderEntries.SYSTEM);
    }

    /** @param entries 서브에이전트 폴더 목록을 읽는 자리(#378 — 테스트가 횟수를 센다) */
    ClaudeProjectsImporter(FileOpener opener, InstantSource clock, FolderEntries entries) {
        this.opener = Objects.requireNonNull(opener, "opener");
        this.running = new RunningTaskFiles(opener, clock, entries);
    }

    @Override
    public VisitSource source() {
        return VisitSource.CLAUDE_CODE;
    }

    /** 위치 표가 모든 OS 계열의 위치를 가진다 — 환경 종류로 가리지 않는다(#251). */
    @Override
    public boolean supports(ShellEnvironment env) {
        Objects.requireNonNull(env, "env");
        return true;
    }

    /** 위치 표가 쓰는 {@code CLAUDE_CONFIG_DIR}. */
    @Override
    public Set<String> variables() {
        return ClaudePaths.environmentVariables();
    }

    @Override
    public Result<ConversationScan, ConversationError> scan(ConversationQuery query) {
        Objects.requireNonNull(query, "query");
        ClaudeLocations locations = locationsOf(query);
        if (!locations.ignored().isEmpty()) {
            LOG.log(
                    Level.INFO,
                    "쓰지 못한 위치 설정을 빼고 대화 기록을 읽는다: {0}",
                    locations.ignored().keySet());
        }
        Optional<Location> projects = locations.projectsDir();
        if (projects.isEmpty()) {
            return Result.err(new ConversationError.NoHistory());
        }
        return scanProjects(query.env(), projects.get().host());
    }

    /**
     * 설정 · {@code CLAUDE_CONFIG_DIR} 없이 기본 위치({@code <홈>/.claude/projects} — 위치 표의 {@code projectsDir} 기본값, {@code
     * ClaudePathsTest} 가 고정한다)를 앱이 읽을 홈 경로에서 바로 읽는다. #251 이전의 진입점이라 기존 시험이 그대로 쓴다.
     */
    Result<ConversationScan, ConversationError> scan(ShellEnvironment env, Path hostHome) {
        Objects.requireNonNull(env, "env");
        return scanProjects(env, hostHome.resolve(".claude").resolve("projects"));
    }

    // 그 환경의 projects 폴더(앱이 읽을 경로)에서 읽는다
    private Result<ConversationScan, ConversationError> scanProjects(ShellEnvironment env, Path projects) {
        long started = System.nanoTime();
        if (!Files.isDirectory(projects)) {
            return Result.err(new ConversationError.NoHistory());
        }
        List<Path> files;
        try {
            files = transcripts(projects);
        } catch (IOException e) {
            LOG.log(
                    Level.WARNING,
                    "Claude 대화 기록 폴더 목록을 읽지 못했다: {0}",
                    e.getClass().getSimpleName());
            return Result.err(new ConversationError.Unreadable());
        }
        // 실행 중인 대화의 기록을 찾을 때 먼저 볼 위치(#378)
        running.known(projects, files);
        Tally tally = new Tally();
        List<PastConversation> conversations = new ArrayList<>();
        for (Path file : files) {
            read(env, file, tally).ifPresent(conversations::add);
        }
        Set<Path> seen = Set.copyOf(files);
        tails.keySet().removeIf(file -> file.startsWith(projects) && !seen.contains(file));
        conversations.sort(
                Comparator.comparing(PastConversation::lastActive).reversed().thenComparing(c -> c.id().value()));
        LOG.log(
                Level.DEBUG,
                "Claude 대화 기록: 파일 {0} 개, 대화 {1} 개, 건너뜀 {2} 개, {3} ms",
                files.size(),
                conversations.size(),
                tally.skipped,
                Duration.ofNanos(System.nanoTime() - started).toMillis());
        if (tally.opened == 0 && tally.unreadable > 0) {
            return Result.err(new ConversationError.Unreadable());
        }
        if (tally.opened > 0 && tally.withCwd == 0) {
            return Result.err(new ConversationError.UnknownFormat());
        }
        return Result.ok(new ConversationScan(conversations, tally.skipped));
    }

    /** {@code <사용자 폴더>/sessions/<pid>.json} 의 기록(#322) — {@link SessionFiles}. */
    @Override
    public List<ConversationProcess> processes(ConversationQuery query) {
        Objects.requireNonNull(query, "query");
        return locationsOf(query)
                .userDir()
                .map(dir -> new SessionFiles(opener).read(dir.host().resolve("sessions")))
                .orElse(List.of());
    }

    /**
     * 상태줄 스크립트가 그 대화를 위해 남긴 {@code <사용률 파일 옆>/tanager-context/<id>.json} 하나만 읽는다(#376) — {@link ContextFiles}. 위치를
     * 모르거나 값이 없으면 empty.
     */
    @Override
    public Optional<ContextUsage> context(ConversationQuery query, ConversationId id) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(id, "id");
        return locationsOf(query).contextDir().flatMap(dir -> new ContextFiles(opener).read(dir.host(), id));
    }

    /**
     * 그 대화의 서브에이전트({@code <세션ID>/subagents/agent-*.meta.json})와 백그라운드 명령(대화 기록의 Bash 결과 · 작업 알림)(#378) — {@link
     * RunningTaskFiles}. 위치를 모르거나 기록이 없으면 비어 있다.
     */
    @Override
    public Optional<List<RunningTask>> tasks(ConversationQuery query, ConversationProcess process) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(process, "process");
        Optional<Location> projects = locationsOf(query).projectsDir();
        if (projects.isEmpty()) {
            return Optional.of(List.of());
        }
        try {
            return Optional.of(running.read(projects.get().host(), process));
        } catch (UncheckedIOException e) {
            // 일시적으로 읽지 못함 — "모름". 경로 · 내용이 담길 수 있어 메시지는 남기지 않는다
            LOG.log(
                    Level.DEBUG,
                    "대화가 돌리는 일을 읽지 못했다: {0}",
                    e.getCause().getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private static ClaudeLocations locationsOf(ConversationQuery query) {
        return ClaudeLocations.resolve(
                query.env(), Optional.of(query.home()), query.variables(), query.paths(), query.host(), Files::exists);
    }

    /**
     * {@code projects/<아무 폴더>/<id>.jsonl} 이 하나라도 있으면 있다(#386). {@code claude --resume <id>} 는 지금 폴더 · 워크트리를 먼저 보고 없으면
     * 다른 모든 프로젝트에서 찾으므로(Claude Code CLI 문서, v2.1.223+) 폴더를 가리지 않는다. 위치를 모르거나 읽다 실패하면 true — 이어서 해 보고 claude
     * 가 알리게 한다. projects 폴더 자체가 없으면 false.
     */
    @Override
    public boolean hasRecord(ConversationQuery query, ConversationId id) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(id, "id");
        Optional<Location> projects = locationsOf(query).projectsDir();
        if (projects.isEmpty()) {
            return true;
        }
        return hasTranscript(projects.get().host(), id.value() + EXTENSION);
    }

    // ID 는 [A-Za-z0-9_-] 라 파일 이름으로 써도 폴더를 벗어나지 않는다
    private static boolean hasTranscript(Path projects, String name) {
        try {
            if (Files.notExists(projects)) {
                return false;
            }
            // 폴더인지 따로 묻지 않는다 — \\wsl.localhost 위에서는 항목마다 왕복이다. 파일이면 그 아래 이름이 없을 뿐이다
            try (DirectoryStream<Path> folders = Files.newDirectoryStream(projects)) {
                for (Path folder : folders) {
                    if (Files.isRegularFile(folder.resolve(name))) {
                        return true;
                    }
                }
            }
            return false;
        } catch (IOException | RuntimeException e) {
            LOG.log(
                    Level.WARNING,
                    "이어 열 대화 기록을 찾지 못했다(이어서 해 본다): {0}",
                    e.getClass().getSimpleName());
            return true;
        }
    }

    @Override
    public ShellLine resume(ConversationId id) {
        return new ShellLine("claude --resume " + id.value());
    }

    @Override
    public ShellLine continueLatest() {
        return new ShellLine("claude --continue");
    }

    // projects/*/*.jsonl 만. 하위 폴더(<세션ID>/subagents/ 등)와 projects/ 바로 아래 파일은 보지 않는다.
    private static List<Path> transcripts(Path projects) throws IOException {
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> folders = Files.newDirectoryStream(projects, Files::isDirectory)) {
            for (Path folder : folders) {
                try (DirectoryStream<Path> inFolder = Files.newDirectoryStream(
                        folder, p -> p.getFileName().toString().endsWith(EXTENSION) && Files.isRegularFile(p))) {
                    for (Path file : inFolder) {
                        files.add(file);
                    }
                }
            }
        }
        files.sort(Comparator.naturalOrder());
        return files;
    }

    private Optional<PastConversation> read(ShellEnvironment env, Path file, Tally tally) {
        String name = file.getFileName().toString();
        Optional<ConversationId> id = ConversationId.parse(name.substring(0, name.length() - EXTENSION.length()));
        if (id.isEmpty()) {
            tally.skipped++;
            return Optional.empty();
        }
        TranscriptHead head;
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(file, BasicFileAttributes.class);
            head = TranscriptHead.read(opener.open(file), attributes.size());
        } catch (IOException e) {
            tally.unreadable++;
            tally.skipped++;
            return Optional.empty();
        }
        tally.opened++;
        if (head.cwd().isEmpty()) {
            tally.skipped++;
            return Optional.empty();
        }
        tally.withCwd++;
        Optional<WorkspacePath> cwd = WorkspacePath.of(env, head.cwd().get()).value();
        if (cwd.isEmpty()) {
            tally.skipped++;
            return Optional.empty();
        }
        Instant modified = attributes.lastModifiedTime().toInstant();
        Optional<String> renamed = (head.complete() ? head.customTitle() : customTitle(file, attributes))
                .flatMap(PastConversation::summarize);
        return Optional.of(
                new PastConversation(VisitSource.CLAUDE_CODE, id.get(), cwd.get(), head.title(), modified, renamed));
    }

    // /rename 이름(#377). 끝부분을 못 읽으면 이름 없이 보인다 — 대화 목록은 앞부분만으로 충분하다
    private Optional<String> customTitle(Path file, BasicFileAttributes attributes) {
        long size = attributes.size();
        FileTime modified = attributes.lastModifiedTime();
        TailStamp known = tails.get(file);
        if (known != null && known.size() == size && known.modified().equals(modified)) {
            return known.customTitle();
        }
        try {
            Optional<String> title = TranscriptTail.customTitle(opener.open(file), size);
            tails.put(file, new TailStamp(size, modified, title));
            return title;
        } catch (IOException e) {
            tails.remove(file);
            return Optional.empty();
        }
    }

    // 끝부분을 읽은 때의 파일 크기 · 수정 시각과 그때 찾은 원문 이름. 내용은 이름 하나뿐이고 로그에 싣지 않는다
    private record TailStamp(long size, FileTime modified, Optional<String> customTitle) {}

    /** 한 번의 scan 안에서만 쓰는 셈. */
    private static final class Tally {
        int opened;
        int unreadable;
        int withCwd;
        int skipped;
    }
}
