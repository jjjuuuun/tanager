package tanager.adapter.toolkit.claude;

import java.lang.System.Logger.Level;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import tanager.application.port.out.ArtifactSource;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ScanSink;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ArtifactPart.TemporaryKind;
import tanager.domain.toolkit.ChangeSummary;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.TouchedFile;
import tanager.domain.toolkit.TouchedFile.Change;

/**
 * Claude Code 가 한 폴더에서 만든 것(FR-TK-12, #330): ① 그 폴더에서 시작한 대화가 만들고 고친 파일 ② 대화마다의 임시 폴더 ③ 남은 서브에이전트
 * 작업 폴더. 대화 하나를 고르면 그 대화의 ① ② 만이다 — ③ 은 대화와 이을 수 없다(#353). 경로 · 크기 · 시각만 꺼낸다. 로그는 대화 수와 걸린 시간뿐이다.
 *
 * <p>서브에이전트 기록({@code <세션>/subagents/})의 도구 호출도 그 대화의 것으로 센다 — 일을 서브에이전트에 맡긴 대화는 파일을 거의 그쪽에서 만들어,
 * 빼면 "이 대화가 만든 것"이 비어 보인다.
 */
public final class ClaudeArtifactSource implements ArtifactSource {
    /** 폴더를 고르면 읽을 대화 수(최근 것부터). 나머지는 수만 알린다 — 대화 하나를 고르면 오래됐어도 읽는다. */
    static final int MAX_CONVERSATIONS = 50;
    /** 대화 하나에서 보일 파일 수(나중에 손댄 것부터). 파일마다 있는지 확인하므로 상한을 둔다. */
    static final int MAX_FILES = 300;
    /** 대화 하나에서 읽을 서브에이전트 기록 수. */
    static final int MAX_SUBAGENTS = 500;

    private static final System.Logger LOG = System.getLogger(ClaudeArtifactSource.class.getName());
    private static final Pattern TEMP_ROOT = Pattern.compile("claude(-\\d+)?");
    private static final Map<String, TemporaryKind> TEMPORARY = Map.of(
            "scratchpad", TemporaryKind.SCRATCHPAD, "tasks", TemporaryKind.TASKS, "images", TemporaryKind.IMAGES);

    private final TranscriptCache cache;
    private final ClaudeFileChanges changes;

    /** {@code ServiceLoader} 용. */
    public ClaudeArtifactSource() {
        this(Files::newInputStream);
    }

    ClaudeArtifactSource(FileOpener opener) {
        this.cache = new TranscriptCache(opener);
        this.changes = new ClaudeFileChanges(opener);
    }

    @Override
    public ProviderId id() {
        return ClaudeToolkitProvider.ID;
    }

    @Override
    public boolean supports(ShellEnvironment env) {
        Objects.requireNonNull(env, "env");
        return true;
    }

    @Override
    public Set<String> variables() {
        return ClaudePaths.environmentVariables();
    }

    /** 되감기 스냅샷의 첫 판과 지금 파일(#374, {@link ClaudeFileChanges}). */
    @Override
    public FileChange change(ProviderQuery query, ChangedFile file) {
        return changes.change(query, file);
    }

    @Override
    public ChangeSummary summary(ProviderQuery query, ChangedFile file) {
        return changes.summary(query, file);
    }

    @Override
    public void scan(ProviderQuery query, ConversationScope scope, ScanSink<ArtifactPart> sink) {
        long started = System.nanoTime();
        ClaudeLocations locations = ClaudeFiles.locations(query);
        // 만든 · 고친 파일이 먼저다. 크기 재기는 빌드 산출물이 든 폴더에서 더 오래 걸린다(파일마다 시각 · 크기를 묻는다)
        int conversations = conversations(query, scope, locations, sink);
        if (scope.conversation().isEmpty()) {
            worktrees(query, scope.folder(), locations, sink);
        }
        temporary(scope, locations, sink);
        LOG.log(
                Level.DEBUG,
                "Claude 산출물: 대화 {0} 개, {1} ms",
                conversations,
                Duration.ofNanos(System.nanoTime() - started).toMillis());
    }

    private static void worktrees(
            ProviderQuery query, WorkspacePath folder, ClaudeLocations locations, ScanSink<ArtifactPart> sink) {
        Optional<Location> dir = query.host()
                .apply(folder)
                .map(host -> new Location(folder, host))
                .flatMap(base -> base.child(locations.projectDirName()))
                .flatMap(claude -> claude.child("worktrees"));
        if (dir.isEmpty()) {
            return;
        }
        for (Location worktree : ClaudeFiles.children(
                dir.get(), path -> path.getFileName().toString().startsWith("agent-") && Files.isDirectory(path))) {
            if (sink.cancelled()) {
                return;
            }
            FolderSize.of(worktree, sink::cancelled).ifPresent(item -> sink.found(new ArtifactPart.Worktree(item)));
        }
    }

    // <임시 폴더>/claude[-<uid>]/<인코딩된 경로>/<세션 ID>/{scratchpad,tasks,images}
    private static void temporary(ConversationScope scope, ClaudeLocations locations, ScanSink<ArtifactPart> sink) {
        if (locations.tempDir().isEmpty()) {
            return;
        }
        for (Location root : ClaudeFiles.children(
                locations.tempDir().get(),
                path -> TEMP_ROOT.matcher(path.getFileName().toString()).matches())) {
            for (Location project : ClaudeFiles.children(
                    root,
                    path -> ClaudeFiles.names(
                            path.getFileName().toString(), scope.folder().path()))) {
                for (Location session : ClaudeFiles.children(project, Files::isDirectory)) {
                    Optional<ConversationId> id =
                            ConversationId.parse(session.name()).filter(scope::covers);
                    if (sink.cancelled()) {
                        return;
                    }
                    if (id.isPresent()) {
                        temporaryOf(id.get(), session, sink);
                    }
                }
            }
        }
    }

    private static void temporaryOf(ConversationId id, Location session, ScanSink<ArtifactPart> sink) {
        for (Map.Entry<String, TemporaryKind> each : TEMPORARY.entrySet()) {
            session.child(each.getKey())
                    .flatMap(dir -> FolderSize.of(dir, sink::cancelled))
                    // 대화마다 늘 만드는 빈 폴더는 산출물이 아니다
                    .filter(item -> item.files() > 0)
                    .ifPresent(item -> sink.found(new ArtifactPart.Temporary(id, each.getValue(), item)));
        }
    }

    private int conversations(
            ProviderQuery query, ConversationScope scope, ClaudeLocations locations, ScanSink<ArtifactPart> sink) {
        WorkspacePath folder = scope.folder();
        List<ClaudeFiles.Transcript> transcripts = new ArrayList<>();
        for (Location project : ClaudeFiles.projects(locations, folder)) {
            transcripts.addAll(ClaudeFiles.transcripts(project));
        }
        transcripts.removeIf(transcript -> !scope.covers(transcript.id()));
        transcripts.sort(Comparator.comparing(ClaudeFiles.Transcript::modified).reversed());
        int limit = Math.min(MAX_CONVERSATIONS, transcripts.size());
        for (ClaudeFiles.Transcript transcript : transcripts.subList(0, limit)) {
            if (sink.cancelled()) {
                return limit;
            }
            conversation(query, folder, transcript, sink).ifPresent(files -> sink.found(new ArtifactPart.Files(files)));
        }
        if (transcripts.size() > limit && !sink.cancelled()) {
            sink.found(new ArtifactPart.OlderConversations(transcripts.size() - limit));
        }
        return limit;
    }

    // 파일을 하나도 건드리지 않은 대화는 보이지 않는다
    private Optional<ConversationFiles> conversation(
            ProviderQuery query, WorkspacePath folder, ClaudeFiles.Transcript transcript, ScanSink<ArtifactPart> sink) {
        Optional<TranscriptFiles> main = cache.read(transcript.file().host(), sink::cancelled);
        if (main.isEmpty() || !ClaudeFiles.startedIn(folder, main.get().cwd())) {
            return Optional.empty();
        }
        Map<WorkspacePath, Change> touched = new LinkedHashMap<>();
        for (Path subagent : subagents(transcript)) {
            if (sink.cancelled()) {
                return Optional.empty();
            }
            cache.read(subagent, sink::cancelled).ifPresent(files -> merge(folder.env(), files, touched));
        }
        // 대화 본문이 나중 — 위에 보인다
        merge(folder.env(), main.get(), touched);
        if (touched.isEmpty() || sink.cancelled()) {
            return Optional.empty();
        }
        changes.firstBackups(transcript.id(), firstBackups(folder.env(), main.get()));
        return Optional.of(files(query, transcript, touched));
    }

    private ConversationFiles files(
            ProviderQuery query, ClaudeFiles.Transcript transcript, Map<WorkspacePath, Change> touched) {
        List<TouchedFile> files = new ArrayList<>();
        for (Map.Entry<WorkspacePath, Change> each :
                List.copyOf(touched.entrySet()).reversed()) {
            if (files.size() == MAX_FILES) {
                break;
            }
            boolean exists =
                    query.host().apply(each.getKey()).map(Files::exists).orElse(false);
            files.add(new TouchedFile(each.getKey(), each.getValue(), exists));
        }
        return new ConversationFiles(
                id(), transcript.id(), transcript.modified(), files, touched.size() - files.size());
    }

    private static void merge(ShellEnvironment env, TranscriptFiles files, Map<WorkspacePath, Change> into) {
        files.files()
                .forEach((raw, change) -> WorkspacePath.of(env, raw).value().ifPresent(path -> {
                    Change before = into.remove(path);
                    into.put(path, before == Change.CREATED ? Change.CREATED : change);
                }));
    }

    // 스냅샷 줄의 경로는 절대 경로이거나 대화 cwd 기준이다
    private static Map<WorkspacePath, Optional<String>> firstBackups(ShellEnvironment env, TranscriptFiles files) {
        Map<WorkspacePath, Optional<String>> backups = new HashMap<>();
        files.firstBackups()
                .forEach((raw, name) -> WorkspacePath.of(env, raw)
                        .value()
                        .or(() -> files.cwd().flatMap(cwd -> under(env, cwd, raw)))
                        .ifPresent(path -> backups.putIfAbsent(path, name)));
        return backups;
    }

    // 구분자는 cwd 글자에서 안다 — 환경 종류로 가르지 않는다(ADR-0019)
    private static Optional<WorkspacePath> under(ShellEnvironment env, String folder, String relative) {
        String separator = folder.indexOf('\\') >= 0 ? "\\" : "/";
        return WorkspacePath.of(env, folder + separator + relative).value();
    }

    // <세션 ID>/subagents/agent-*.jsonl
    private static List<Path> subagents(ClaudeFiles.Transcript transcript) {
        Path dir =
                transcript.file().host().resolveSibling(transcript.id().value()).resolve("subagents");
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<ClaudeFiles.Transcript> found =
                ClaudeFiles.transcripts(new Location(transcript.file().env(), dir));
        List<Path> files = new ArrayList<>();
        for (ClaudeFiles.Transcript each : found.subList(0, Math.min(MAX_SUBAGENTS, found.size()))) {
            files.add(each.file().host());
        }
        // 오래된 것부터 합쳐야 나중에 손댄 것이 뒤에 온다
        return files.reversed();
    }
}
