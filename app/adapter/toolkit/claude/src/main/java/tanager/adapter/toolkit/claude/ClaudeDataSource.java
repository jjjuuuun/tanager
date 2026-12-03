package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ScanSink;
import tanager.application.port.out.ToolDataSource;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ConversationScope;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.ToolDataPart;
import tanager.domain.toolkit.ToolDataPart.Kind;

/**
 * 한 폴더에서 시작한 대화(또는 그중 하나)가 Claude Code 사용자 폴더({@code ~/.claude})에 남긴 데이터의 크기(FR-TK-13, #330 · #353): 대화 기록 · 되감기
 * 스냅샷({@code file-history/<대화 ID>}) · 세션 환경({@code session-env/<대화 ID>}). 어느 폴더와도 이을 수 없는 것({@link ToolDataPart.Internal} · {@link ToolDataPart.Orphan})은 대상과 상관없이 준다. 파일을 여는 것은 대화를 시작한
 * 폴더를 확인하려는 그 폴더 기록의 앞부분뿐이고 나머지는 이름과 크기만 본다 — {@code sessions/} 의 {@code .key} 도 열지 않는다.
 */
public final class ClaudeDataSource implements ToolDataSource {
    /** 대화와 이을 수 없는 내부 폴더(2026-12-02 실제 폴더로 확인). 없으면 건너뛴다. */
    private static final List<String> INTERNAL = List.of("shell-snapshots", "paste-cache", "sessions");
    /** 대화 ID 폴더가 모이는 곳(2026-12-03 실제 폴더의 이름으로 확인). */
    private static final Map<Kind, String> BY_CONVERSATION = Collections.unmodifiableMap(
            new EnumMap<>(Map.of(Kind.REWIND, "file-history", Kind.SESSION_ENV, "session-env")));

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
    public void scan(ProviderQuery query, ConversationScope scope, ScanSink<ToolDataPart> sink) {
        ClaudeLocations locations = ClaudeFiles.locations(query);
        List<ConversationId> conversations = new ArrayList<>();
        for (Location project : ClaudeFiles.projects(locations, scope.folder())) {
            for (ClaudeFiles.Transcript transcript : ClaudeFiles.transcripts(project)) {
                if (sink.cancelled()) {
                    return;
                }
                if (scope.covers(transcript.id()) && startedIn(scope.folder(), transcript)) {
                    conversations.add(transcript.id());
                    conversation(project, transcript, sink);
                }
            }
        }
        if (locations.userDir().isEmpty()) {
            return;
        }
        Location userDir = locations.userDir().get();
        BY_CONVERSATION.forEach((kind, name) -> {
            for (ConversationId id : conversations) {
                size(userDir.child(name).flatMap(dir -> dir.child(id.value())), sink)
                        .ifPresent(item -> sink.found(new ToolDataPart.OfConversation(kind, id, item)));
            }
        });
        shared(locations, userDir, sink);
    }

    private static void shared(ClaudeLocations locations, Location userDir, ScanSink<ToolDataPart> sink) {
        ClaudeFiles.conversations(locations)
                .ifPresent(known -> BY_CONVERSATION.forEach((kind, name) -> {
                    List<Location> folders = userDir.child(name)
                            .map(dir -> ClaudeFiles.children(dir, Files::isDirectory))
                            .orElse(List.of());
                    for (Location folder : folders) {
                        if (!known.contains(folder.name())) {
                            size(Optional.of(folder), sink)
                                    .ifPresent(item -> sink.found(new ToolDataPart.Orphan(kind, folder.name(), item)));
                        }
                    }
                }));
        for (String name : INTERNAL) {
            size(userDir.child(name), sink).ifPresent(item -> sink.found(new ToolDataPart.Internal(name, item)));
        }
    }

    private static void conversation(Location project, ClaudeFiles.Transcript transcript, ScanSink<ToolDataPart> sink) {
        FolderSize.of(transcript.file(), sink::cancelled)
                .map(file -> project.child(transcript.id().value())
                        .flatMap(dir -> FolderSize.of(dir, sink::cancelled))
                        .map(extra -> plus(file, extra))
                        .orElse(file))
                .ifPresent(
                        item -> sink.found(new ToolDataPart.OfConversation(Kind.CONVERSATION, transcript.id(), item)));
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

    // 폴더 이름은 되돌릴 수 없어 기록 앞부분의 cwd 로 확인한다(ADR-0020). 제목은 버린다
    private boolean startedIn(WorkspacePath folder, ClaudeFiles.Transcript transcript) {
        try {
            return ClaudeFiles.startedIn(
                    folder,
                    TranscriptHead.read(opener.open(transcript.file().host())).cwd());
        } catch (IOException e) {
            return false;
        }
    }

    private static Optional<StoredItem> size(Optional<Location> location, ScanSink<ToolDataPart> sink) {
        return sink.cancelled() ? Optional.empty() : location.flatMap(found -> FolderSize.of(found, sink::cancelled));
    }
}
