package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ScanSink;
import tanager.application.port.out.ToolDataSource;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.ToolDataPart;
import tanager.domain.toolkit.ToolDataPart.Kind;

/**
 * Claude Code 사용자 폴더({@code ~/.claude})에 쌓인 데이터의 크기(FR-TK-13, #330): 대화 기록 · 되감기 스냅샷({@code file-history/}) · 내부 파일.
 * 파일을 여는 것은 프로젝트 폴더를 알려는 대화 기록의 앞부분(cwd)뿐이다 — {@code sessions/} 의 {@code .key} 를 비롯해 나머지는 이름과 크기만 본다.
 */
public final class ClaudeDataSource implements ToolDataSource {
    /** 내부 파일 폴더(2026-12-02 실제 폴더로 확인). 없으면 건너뛴다. */
    private static final List<String> INTERNAL = List.of("shell-snapshots", "session-env", "paste-cache", "sessions");
    // cwd 를 찾으려고 열 기록 수 — 앞부분에 cwd 가 없는 기록이 있을 수 있다
    private static final int CWD_TRIES = 3;

    private final FileOpener opener;

    /** {@code ServiceLoader} 용. */
    public ClaudeDataSource() {
        this(Files::newInputStream);
    }

    ClaudeDataSource(FileOpener opener) {
        this.opener = Objects.requireNonNull(opener, "opener");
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

    @Override
    public void scan(ProviderQuery query, ScanSink<ToolDataPart> sink) {
        ClaudeLocations locations = ClaudeFiles.locations(query);
        Map<ConversationId, Optional<WorkspacePath>> projects = new HashMap<>();
        if (locations.projectsDir().isPresent()) {
            for (Location project : ClaudeFiles.children(locations.projectsDir().get(), Files::isDirectory)) {
                if (sink.cancelled()) {
                    return;
                }
                project(query.env(), project, projects, sink);
            }
        }
        if (locations.userDir().isEmpty()) {
            return;
        }
        Location userDir = locations.userDir().get();
        rewind(userDir, projects, sink);
        for (String name : INTERNAL) {
            userDir.child(name)
                    .flatMap(dir -> size(dir, sink::cancelled))
                    .ifPresent(item -> sink.found(
                            new ToolDataPart(Kind.INTERNAL, name, Optional.empty(), Optional.empty(), item)));
        }
    }

    private void project(
            ShellEnvironment env,
            Location project,
            Map<ConversationId, Optional<WorkspacePath>> projects,
            ScanSink<ToolDataPart> sink) {
        List<ClaudeFiles.Transcript> transcripts = ClaudeFiles.transcripts(project);
        Optional<WorkspacePath> folder = folder(env, transcripts);
        for (ClaudeFiles.Transcript transcript : transcripts) {
            if (sink.cancelled()) {
                return;
            }
            projects.put(transcript.id(), folder);
            size(transcript.file(), sink::cancelled)
                    .map(file -> project.child(transcript.id().value())
                            .flatMap(dir -> size(dir, sink::cancelled))
                            .map(extra -> plus(file, extra))
                            .orElse(file))
                    .ifPresent(item -> sink.found(new ToolDataPart(
                            Kind.CONVERSATION, project.name(), folder, Optional.of(transcript.id()), item)));
        }
    }

    // 기록 파일의 시각 · 경로에 딸린 폴더(서브에이전트 기록 · 긴 도구 결과)의 크기를 더한다
    private static StoredItem plus(StoredItem file, StoredItem extra) {
        return new StoredItem(
                file.path(),
                file.bytes() + extra.bytes(),
                file.files() + extra.files(),
                file.partial() || extra.partial(),
                file.modified());
    }

    // 대화를 시작한 폴더 — 폴더 이름은 되돌릴 수 없어 기록 앞부분의 cwd 로 안다(ADR-0020). 제목은 버린다
    private Optional<WorkspacePath> folder(ShellEnvironment env, List<ClaudeFiles.Transcript> transcripts) {
        for (ClaudeFiles.Transcript transcript : transcripts.subList(0, Math.min(CWD_TRIES, transcripts.size()))) {
            try {
                Optional<WorkspacePath> cwd = TranscriptHead.read(
                                opener.open(transcript.file().host()))
                        .cwd()
                        .flatMap(raw -> WorkspacePath.of(env, raw).value());
                if (cwd.isPresent()) {
                    return cwd;
                }
            } catch (IOException e) {
                // 못 읽는 기록 — 다음 것으로
            }
        }
        return Optional.empty();
    }

    private static void rewind(
            Location userDir, Map<ConversationId, Optional<WorkspacePath>> projects, ScanSink<ToolDataPart> sink) {
        Optional<Location> history = userDir.child("file-history");
        if (history.isEmpty()) {
            return;
        }
        for (Location session : ClaudeFiles.children(history.get(), Files::isDirectory)) {
            if (sink.cancelled()) {
                return;
            }
            Optional<ConversationId> id = ConversationId.parse(session.name());
            size(session, sink::cancelled)
                    .ifPresent(item -> sink.found(new ToolDataPart(
                            Kind.REWIND,
                            session.name(),
                            id.flatMap(known -> projects.getOrDefault(known, Optional.empty())),
                            id,
                            item)));
        }
    }

    private static Optional<StoredItem> size(Location location, BooleanSupplier cancelled) {
        return FolderSize.of(location, cancelled);
    }
}
