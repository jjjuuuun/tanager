package tanager.ui.files;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tanager.application.port.in.ToolDataReport;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.ToolDataPart;
import tanager.ui.i18n.Msg;

/**
 * Claude 데이터 보고 → 줄(순수, FR-TK-13, #330): 환경 / 대화 기록(프로젝트 → 대화) · 되감기 스냅샷(대화별) · 내부 파일(폴더별). 큰 것부터다. 줄을 열면 담긴
 * 폴더가 열린다 — 내용은 앱에서 열지 않는다.
 */
final class DataNodes {
    private static final Comparator<ToolDataPart> LARGEST =
            Comparator.comparingLong((ToolDataPart part) -> part.item().bytes()).reversed();

    private DataNodes() {}

    static List<FileNode> of(ToolDataReport report, ConversationTitles titles, Instant now, ZoneId zone) {
        Map<ShellEnvironment, List<ToolDataPart>> byEnv = new LinkedHashMap<>();
        for (ToolDataReport.Entry entry : report.entries()) {
            byEnv.computeIfAbsent(entry.env(), env -> new ArrayList<>()).add(entry.part());
        }
        List<FileNode> nodes = new ArrayList<>();
        byEnv.forEach((env, parts) -> nodes.add(
                FileNode.group(env.toString(), environment(env), total(parts), "", kinds(parts, titles, now, zone))));
        return List.copyOf(nodes);
    }

    private static List<FileNode> kinds(List<ToolDataPart> parts, ConversationTitles titles, Instant now, ZoneId zone) {
        List<FileNode> groups = new ArrayList<>();
        List<ToolDataPart> conversations = of(parts, ToolDataPart.Kind.CONVERSATION);
        add(
                groups,
                "conversations",
                Msg.DATA_CONVERSATIONS,
                Msg.DATA_CONVERSATIONS_TIP,
                conversations,
                projects(conversations, titles, now, zone));
        List<ToolDataPart> rewind = of(parts, ToolDataPart.Kind.REWIND);
        List<FileNode> snapshots = new ArrayList<>();
        for (ToolDataPart part : rewind) {
            String project =
                    part.project().map(path -> ArtifactNodes.name(path) + " · ").orElse("");
            snapshots.add(
                    ArtifactNodes.folder(part.folder(), project + conversation(part, titles), part.item(), now, zone));
        }
        add(groups, "rewind", Msg.DATA_REWIND, Msg.DATA_REWIND_TIP, rewind, snapshots);
        List<ToolDataPart> internal = of(parts, ToolDataPart.Kind.INTERNAL);
        List<FileNode> folders = new ArrayList<>();
        for (ToolDataPart part : internal) {
            folders.add(ArtifactNodes.folder(part.folder(), part.folder(), part.item(), now, zone));
        }
        add(groups, "internal", Msg.DATA_INTERNAL, Msg.DATA_INTERNAL_TIP, internal, folders);
        return groups;
    }

    private static void add(
            List<FileNode> groups, String id, Msg label, Msg tip, List<ToolDataPart> parts, List<FileNode> children) {
        if (!children.isEmpty()) {
            groups.add(FileNode.group(id, label.text(), total(parts), tip.text(), children));
        }
    }

    private static List<FileNode> projects(
            List<ToolDataPart> conversations, ConversationTitles titles, Instant now, ZoneId zone) {
        Map<String, List<ToolDataPart>> byFolder = new LinkedHashMap<>();
        for (ToolDataPart part : conversations) {
            byFolder.computeIfAbsent(part.folder(), folder -> new ArrayList<>()).add(part);
        }
        List<Map.Entry<String, List<ToolDataPart>>> ordered = new ArrayList<>(byFolder.entrySet());
        ordered.sort(Comparator.comparingLong((Map.Entry<String, List<ToolDataPart>> e) -> bytes(e.getValue()))
                .reversed());
        List<FileNode> nodes = new ArrayList<>();
        for (Map.Entry<String, List<ToolDataPart>> each : ordered) {
            List<FileNode> rows = new ArrayList<>();
            for (ToolDataPart part : each.getValue()) {
                FileNode row = ArtifactNodes.folder(
                        part.conversation().map(id -> id.value()).orElse(part.folder()),
                        conversation(part, titles),
                        part.item(),
                        now,
                        zone);
                rows.add(new FileNode(
                        row.id(),
                        row.label(),
                        row.detail(),
                        row.label() + " · " + row.tooltip(),
                        false,
                        Optional.of(new FileNode.Target(part.item().path(), FileNode.Opens.CONTAINING_FOLDER, true)),
                        List.of()));
            }
            ToolDataPart first = each.getValue().getFirst();
            nodes.add(new FileNode(
                    each.getKey(),
                    first.project().map(ArtifactNodes::name).orElse(each.getKey()),
                    total(each.getValue()),
                    first.project().map(WorkspacePath::path).orElse(each.getKey()),
                    false,
                    first.item()
                            .path()
                            .parent()
                            .map(folder -> new FileNode.Target(folder, FileNode.Opens.FOLDER, true)),
                    rows));
        }
        return nodes;
    }

    private static List<ToolDataPart> of(List<ToolDataPart> parts, ToolDataPart.Kind kind) {
        return parts.stream()
                .filter(part -> part.kind() == kind)
                .sorted(LARGEST)
                .toList();
    }

    // 대화 ID 가 아닌 폴더 이름이면 그대로
    private static String conversation(ToolDataPart part, ConversationTitles titles) {
        return part.conversation()
                .map(id -> ArtifactNodes.label(part.item().path().env(), id, titles))
                .orElse(part.folder());
    }

    private static long bytes(List<ToolDataPart> parts) {
        long bytes = 0;
        for (ToolDataPart part : parts) {
            bytes += part.item().bytes();
        }
        return bytes;
    }

    private static String total(List<ToolDataPart> parts) {
        boolean partial = parts.stream().map(ToolDataPart::item).anyMatch(StoredItem::partial);
        String size = FileSizes.text(bytes(parts));
        return partial ? Msg.FILES_SIZE_PARTIAL.text(size) : size;
    }

    private static String environment(ShellEnvironment env) {
        return switch (env) {
            case ShellEnvironment.Wsl(String distro) -> "WSL · " + distro;
            case ShellEnvironment.Windows _ -> "Windows";
        };
    }
}
