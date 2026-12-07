package tanager.ui.files;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tanager.application.port.in.ArtifactReport;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ArtifactPart;
import tanager.domain.toolkit.ChangeSummary;
import tanager.domain.toolkit.ChangedFile;
import tanager.domain.toolkit.ConversationFiles;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.TouchedFile;
import tanager.ui.i18n.Msg;
import tanager.ui.toolkit.ToolkitDates;

/**
 * 산출물 보고 → 줄(순수, FR-TK-12, #330): 만든 · 고친 파일(대화별) / 임시 파일(대화별) / 작업 폴더. 빈 묶음은 보이지 않는다. 대화 이름은
 * 사이드바와 같은 보이는 이름(Tanager 이름 &gt; {@code /rename} 이름 &gt; 요약, #408)이고, 없으면 ID 앞부분이다 — 기록의 본문은 보이지
 * 않는다. 보관한 대화의 줄(대화 묶음 · 임시 폴더)은 숨기지 않고 흐리게 그린다 — 파일은 그대로 남아 있다.
 *
 * <p>바뀐 줄을 세었으면(#374) 파일 옆에 {@code +N −M}(또는 이진 · 큰 파일 · 이전 내용 없음), 대화 옆에 센 파일의 합계를 붙인다. 아직 세지 않은 파일은
 * 숫자 없이 보이고 바뀐 내용을 열 수 있다 — 열면 그때 읽는다.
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
        Map<ConversationId, Map<WorkspacePath, ChangeSummary>> changes = new HashMap<>();
        for (ArtifactPart part : report.parts()) {
            if (part instanceof ArtifactPart.Changes(ConversationId id, Map<WorkspacePath, ChangeSummary> counted)) {
                changes.put(id, counted);
            }
        }
        for (ArtifactPart part : report.parts()) {
            switch (part) {
                case ArtifactPart.Files(ConversationFiles found) -> {
                    conversations.add(conversation(
                            report.scope().folder(),
                            found,
                            Optional.ofNullable(changes.get(found.id())),
                            titles,
                            now,
                            zone));
                    files += found.files().size() + found.omitted();
                }
                case ArtifactPart.Temporary(ConversationId id, ArtifactPart.TemporaryKind kind, StoredItem item) ->
                    temporary.add(temporary(id, kind, item, titles, now, zone));
                case ArtifactPart.Worktree(StoredItem item) ->
                    worktrees.add(folder(name(item.path()), name(item.path()), item, now, zone));
                case ArtifactPart.OlderConversations(int count) -> older += count;
                case ArtifactPart.Changes counted -> {}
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
            WorkspacePath folder,
            ConversationFiles conversation,
            Optional<Map<WorkspacePath, ChangeSummary>> reported,
            ConversationTitles titles,
            Instant now,
            ZoneId zone) {
        List<FileNode> created = new ArrayList<>();
        List<FileNode> edited = new ArrayList<>();
        int added = 0;
        int removed = 0;
        int uncounted = 0;
        boolean counted = false;
        boolean approximate = false;
        Map<WorkspacePath, ChangeSummary> changes = reported.orElse(Map.of());
        for (TouchedFile file : conversation.files()) {
            Optional<ChangeSummary> summary = Optional.ofNullable(changes.get(file.file()));
            FileNode node = file(folder, conversation, file, summary);
            switch (file.change()) {
                case CREATED -> created.add(node);
                case EDITED -> edited.add(node);
            }
            if (summary.isPresent() && summary.get().kind() == ChangeSummary.Kind.COUNTED) {
                counted = true;
                approximate |= summary.get().approximate();
                added += summary.get().added();
                removed += summary.get().removed();
            } else {
                uncounted++;
            }
        }
        String when = ToolkitDates.format(conversation.lastActive(), now, zone);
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
        String tip = archivedTip(
                folder.env(),
                conversation.id(),
                titles,
                titles.of(folder.env(), conversation.id())
                        .map(title -> title + " · " + about)
                        .orElse(about));
        List<String> detail = new ArrayList<>();
        if (counted) {
            detail.add(lines(added, removed, approximate));
            tip = tip + " · " + Msg.ARTIFACTS_LINES_BASIS.text();
        }
        // 세기를 마친 대화에서 합계에 들지 않은 파일(이진 · 큰 파일 · 이전 내용 없음 · 세는 시간을 넘음) 수 — 아직 세는 중이면 없다
        if (reported.isPresent() && uncounted > 0) {
            detail.add(Msg.ARTIFACTS_NOT_COUNTED.text(uncounted));
        }
        detail.add(when);
        return new FileNode(
                conversation.id().value(),
                label(folder.env(), conversation.id(), titles),
                String.join(" · ", detail),
                tip,
                titles.archived(folder.env(), conversation.id()),
                Optional.empty(),
                children);
    }

    /** 보관한 대화(#377)면 툴팁 끝에 보관 표시를 붙인다 — 줄은 사이드바처럼 흐리다(#408). */
    static String archivedTip(ShellEnvironment env, ConversationId id, ConversationTitles titles, String tip) {
        return titles.archived(env, id) ? tip + " · " + Msg.SIDEBAR_CONVERSATION_ARCHIVED.text() : tip;
    }

    /** 대화 이름: 사이드바의 제목, 모르면 "대화 0a1b2c3d". */
    static String label(ShellEnvironment env, ConversationId id, ConversationTitles titles) {
        return titles.of(env, id)
                .orElseGet(() -> Msg.ARTIFACTS_CONVERSATION.text(
                        id.value().substring(0, Math.min(SHORT_ID, id.value().length()))));
    }

    private static FileNode file(
            WorkspacePath folder, ConversationFiles conversation, TouchedFile file, Optional<ChangeSummary> summary) {
        String path = file.file().path();
        List<String> detail = new ArrayList<>();
        summary.map(ArtifactNodes::summary).ifPresent(detail::add);
        if (!file.exists()) {
            detail.add(Msg.ARTIFACTS_GONE.text());
        }
        // 비교할 이전 내용이 없다고 안 파일은 바뀐 내용을 열지 않는다
        Optional<ChangedFile> change =
                summary.filter(s -> s.kind() == ChangeSummary.Kind.NO_SNAPSHOT).isPresent()
                        ? Optional.empty()
                        : Optional.of(new ChangedFile(conversation.provider(), conversation.id(), file));
        // 수가 무엇과 무엇의 비교인지 — 대화 뒤 다른 고침도 들어간다
        boolean counted =
                summary.filter(s -> s.kind() == ChangeSummary.Kind.COUNTED).isPresent();
        return new FileNode(
                path,
                fileLabel(folder, file.file()),
                String.join(" · ", detail),
                counted ? path + " · " + Msg.ARTIFACTS_LINES_BASIS.text() : path,
                !file.exists(),
                Optional.of(new FileNode.Target(file.file(), FileNode.Opens.FILE, file.exists(), change)),
                List.of());
    }

    /** 파일 옆의 바뀐 줄 요약: {@code +N −M} 또는 숫자 대신 이유. */
    static String summary(ChangeSummary summary) {
        return switch (summary.kind()) {
            case COUNTED -> lines(summary.added(), summary.removed(), summary.approximate());
            case NO_SNAPSHOT -> Msg.ARTIFACTS_NO_SNAPSHOT.text();
            case BINARY -> Msg.ARTIFACTS_BINARY.text();
            case TOO_LARGE -> Msg.ARTIFACTS_TOO_LARGE.text();
        };
    }

    // 근사(계산 예산을 넘음)면 ≈ 를 붙인다
    private static String lines(int added, int removed, boolean approximate) {
        return (approximate ? Msg.ARTIFACTS_LINES_APPROX : Msg.ARTIFACTS_LINES).text(added, removed);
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
        FileNode row = folder(id.value() + "/" + kind, name.text() + " · " + label, item, now, zone);
        return new FileNode(
                row.id(),
                row.label(),
                row.detail(),
                archivedTip(item.path().env(), id, titles, row.tooltip()),
                titles.archived(item.path().env(), id),
                row.target(),
                row.children());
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
