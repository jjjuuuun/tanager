package tanager.ui.files;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import tanager.application.port.in.ArtifactReport;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.TouchedFile;
import tanager.ui.i18n.Msg;
import tanager.ui.toolkit.ToolkitDates;

/**
 * 산출물 보고 → 줄(순수, FR-TK-12, #330): 만든 · 고친 파일(대화별) / 임시 파일(대화별) / 작업 폴더. 빈 묶음은 보이지 않는다. 대화 이름은
 * 사이드바가 이미 가진 제목이고, 없으면 ID 앞부분이다 — 기록의 본문은 보이지 않는다.
 */
final class ArtifactNodes {
    private static final int SHORT_ID = 8;

    private ArtifactNodes() {}

    static List<FileNode> of(ArtifactReport report, ConversationTitles titles, Instant now, ZoneId zone) {
        List<FileNode> conversations = new ArrayList<>();
        List<FileNode> temporary = new ArrayList<>();
        List<FileNode> worktrees = new ArrayList<>();
        int files = 0;
        int older = 0;
        for (ArtifactPart part : report.parts()) {
            switch (part) {
                case ArtifactPart.Files(ConversationFiles found) -> {
                    conversations.add(conversation(report.scope().folder(), found, titles, now, zone));
                    files += found.files().size() + found.omitted();
                }
                case ArtifactPart.Temporary(ConversationId id, ArtifactPart.TemporaryKind kind, StoredItem item) ->
                    temporary.add(temporary(id, kind, item, titles, now, zone));
                case ArtifactPart.Worktree(StoredItem item) ->
                    worktrees.add(folder(name(item.path()), name(item.path()), item, now, zone));
                case ArtifactPart.OlderConversations(int count) -> older += count;
                case ArtifactPart.Changes changes -> {}
            }
        }
        if (older > 0) {
            conversations.add(FileNode.group("older", Msg.ARTIFACTS_OLDER.text(older), "", "", List.of()));
        }
        List<FileNode> groups = new ArrayList<>();
        add(groups, "files", Msg.ARTIFACTS_FILES, Msg.ARTIFACTS_FILES_TIP, Integer.toString(files), conversations);
        add(groups, "temporary", Msg.ARTIFACTS_TEMPORARY, Msg.ARTIFACTS_TEMPORARY_TIP, total(report), temporary);
        add(
                groups,
                "worktrees",
                Msg.ARTIFACTS_WORKTREES,
                Msg.ARTIFACTS_WORKTREES_TIP,
                Integer.toString(worktrees.size()),
                worktrees);
        return List.copyOf(groups);
    }

    private static void add(
            List<FileNode> groups, String id, Msg label, Msg tip, String detail, List<FileNode> children) {
        if (!children.isEmpty()) {
            groups.add(FileNode.group(id, label.text(), detail, tip.text(), children));
        }
    }

    private static String total(ArtifactReport report) {
        long bytes = 0;
        for (ArtifactPart part : report.parts()) {
            if (part instanceof ArtifactPart.Temporary temporary) {
                bytes += temporary.item().bytes();
            }
        }
        return FileSizes.text(bytes);
    }

    private static FileNode conversation(
            WorkspacePath folder, ConversationFiles conversation, ConversationTitles titles, Instant now, ZoneId zone) {
        List<FileNode> created = new ArrayList<>();
        List<FileNode> edited = new ArrayList<>();
        for (TouchedFile file : conversation.files()) {
            switch (file.change()) {
                case CREATED -> created.add(file(folder, file));
                case EDITED -> edited.add(file(folder, file));
            }
        }
        List<FileNode> children = new ArrayList<>();
        if (!created.isEmpty()) {
            children.add(FileNode.group(
                    "created", Msg.ARTIFACTS_CREATED.text(), Integer.toString(created.size()), "", created));
        }
        if (!edited.isEmpty()) {
            children.add(
                    FileNode.group("edited", Msg.ARTIFACTS_EDITED.text(), Integer.toString(edited.size()), "", edited));
        }
        if (conversation.omitted() > 0) {
            children.add(
                    FileNode.group("omitted", Msg.ARTIFACTS_OMITTED.text(conversation.omitted()), "", "", List.of()));
        }
        String about = Msg.ARTIFACTS_CONVERSATION_TIP.text(conversation.id().value());
        return FileNode.group(
                conversation.id().value(),
                label(folder.env(), conversation.id(), titles),
                ToolkitDates.format(conversation.lastActive(), now, zone),
                titles.of(folder.env(), conversation.id())
                        .map(title -> title + " · " + about)
                        .orElse(about),
                children);
    }

    /** 대화 이름: 사이드바의 제목, 모르면 "대화 0a1b2c3d". */
    static String label(ShellEnvironment env, ConversationId id, ConversationTitles titles) {
        return titles.of(env, id)
                .orElseGet(() -> Msg.ARTIFACTS_CONVERSATION.text(
                        id.value().substring(0, Math.min(SHORT_ID, id.value().length()))));
    }

    private static FileNode file(WorkspacePath folder, TouchedFile file) {
        String path = file.file().path();
        return new FileNode(
                path,
                fileLabel(folder, file.file()),
                file.exists() ? "" : Msg.ARTIFACTS_GONE.text(),
                path,
                !file.exists(),
                Optional.of(new FileNode.Target(file.file(), FileNode.Opens.FILE, file.exists())),
                List.of());
    }

    /** "이름 · 담긴 폴더" — 좁은 사이드바에서 뒤가 잘려도 이름은 남는다. 고른 폴더 안이면 그 아래 경로, 바로 아래면 이름만. */
    static String fileLabel(WorkspacePath folder, WorkspacePath file) {
        List<String> segments = file.segments();
        int depth = folder.segments().size();
        Optional<WorkspacePath> up = Optional.of(file);
        for (int i = segments.size() - depth; i > 0 && up.isPresent(); i--) {
            up = up.get().parent();
        }
        String parent = segments.size() > depth && up.equals(Optional.of(folder))
                ? String.join("/", segments.subList(depth, segments.size() - 1))
                : file.parent().map(WorkspacePath::path).orElse("");
        return parent.isEmpty() ? name(file) : name(file) + " · " + parent;
    }

    private static FileNode temporary(
            ConversationId id,
            ArtifactPart.TemporaryKind kind,
            StoredItem item,
            ConversationTitles titles,
            Instant now,
            ZoneId zone) {
        Msg name = switch (kind) {
            case SCRATCHPAD -> Msg.ARTIFACTS_SCRATCHPAD;
            case TASKS -> Msg.ARTIFACTS_TASKS;
            case IMAGES -> Msg.ARTIFACTS_IMAGES;
        };
        String label = label(item.path().env(), id, titles);
        return folder(id.value() + "/" + kind, name.text() + " · " + label, item, now, zone);
    }

    /** 크기 · 시각이 붙은 폴더 줄. */
    static FileNode folder(String id, String label, StoredItem item, Instant now, ZoneId zone) {
        String size = FileSizes.text(item);
        String detail = item.modified()
                .map(at -> size + " · " + ToolkitDates.format(at, now, zone))
                .orElse(size);
        return new FileNode(
                id,
                label,
                detail,
                item.path().path(),
                false,
                Optional.of(new FileNode.Target(item.path(), FileNode.Opens.FOLDER, true)),
                List.of());
    }

    static String name(WorkspacePath path) {
        return path.segments().isEmpty() ? path.path() : path.segments().getLast();
    }
}
