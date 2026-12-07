package tanager.ui.files;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import tanager.application.port.in.ToolDataReport;
import tanager.domain.history.ConversationId;
import tanager.domain.toolkit.StoredItem;
import tanager.domain.toolkit.ToolDataPart;
import tanager.domain.toolkit.ToolDataPart.Internal;
import tanager.domain.toolkit.ToolDataPart.Kind;
import tanager.domain.toolkit.ToolDataPart.OfConversation;
import tanager.domain.toolkit.ToolDataPart.Orphan;
import tanager.ui.i18n.Msg;
import tanager.ui.toolkit.ToolkitGroup;

/**
 * Claude 데이터 보고 → 줄(순수, FR-TK-13, #330 · #353): 도구함처럼 Local(고른 대상의 대화 기록 · 되감기 스냅샷 · 세션 환경)과 Global(어느 폴더와도 이을 수 없는 것). 묶음 안은 큰 것부터고
 * 빈 묶음은 보이지 않는다. 줄을 열면 폴더가 열린다 — 내용은 앱에서 열지 않는다.
 */
final class DataNodes {
    private static final Comparator<ToolDataPart> LARGEST =
            Comparator.comparingLong((ToolDataPart part) -> part.item().bytes()).reversed();

    private DataNodes() {}

    static List<FileNode> of(ToolDataReport report, ConversationTitles titles, Instant now, ZoneId zone) {
        List<ToolDataPart> outside = new ArrayList<>(of(report, Orphan.class));
        outside.addAll(of(report, Internal.class));
        List<FileNode> groups = new ArrayList<>();
        add(
                groups,
                FileNode.Look.STRONG,
                ToolkitGroup.LOCAL.name(),
                ToolkitGroup.LOCAL.label(),
                Msg.DATA_LOCAL_TIP.text(),
                of(report, OfConversation.class),
                local(report, titles, now, zone));
        add(
                groups,
                FileNode.Look.STRONG,
                ToolkitGroup.GLOBAL.name(),
                ToolkitGroup.GLOBAL.label(),
                Msg.DATA_GLOBAL_TIP.text(),
                outside,
                global(report, titles, now, zone));
        return List.copyOf(groups);
    }

    private static List<FileNode> local(ToolDataReport report, ConversationTitles titles, Instant now, ZoneId zone) {
        List<FileNode> groups = new ArrayList<>();
        List<OfConversation> own = of(report, OfConversation.class);
        for (Kind kind : Kind.values()) {
            List<OfConversation> parts =
                    own.stream().filter(part -> part.kind() == kind).toList();
            List<FileNode> rows = new ArrayList<>();
            for (OfConversation part : parts) {
                rows.add(row(kind, part.id().value(), part.item(), titles, now, zone));
            }
            String label = label(kind).text();
            add(groups, FileNode.Look.OPEN, kind.name(), label, tip(kind).text(), parts, rows);
        }
        return groups;
    }

    // 기록 없는 대화의 것은 수십 개일 수 있다 — 종류마다 접힌 한 줄로 모은다
    private static List<FileNode> global(ToolDataReport report, ConversationTitles titles, Instant now, ZoneId zone) {
        List<FileNode> rows = new ArrayList<>();
        List<Orphan> orphans = of(report, Orphan.class);
        for (Kind kind : Kind.values()) {
            List<Orphan> parts =
                    orphans.stream().filter(part -> part.kind() == kind).toList();
            List<FileNode> children = new ArrayList<>();
            for (Orphan part : parts) {
                children.add(row(kind, part.folder(), part.item(), titles, now, zone));
            }
            String label = Msg.DATA_NO_HISTORY.text(label(kind).text());
            add(rows, FileNode.Look.PLAIN, kind.name(), label, Msg.DATA_NO_HISTORY_TIP.text(), parts, children);
        }
        for (Internal part : of(report, Internal.class)) {
            rows.add(ArtifactNodes.folder(part.folder(), part.folder(), part.item(), now, zone));
        }
        return rows;
    }

    private static <T extends ToolDataPart> List<T> of(ToolDataReport report, Class<T> type) {
        return report.parts().stream()
                .filter(type::isInstance)
                .map(type::cast)
                .sorted(LARGEST)
                .toList();
    }

    private static void add(
            List<FileNode> groups,
            FileNode.Look look,
            String id,
            String label,
            String tip,
            List<? extends ToolDataPart> parts,
            List<FileNode> children) {
        if (!children.isEmpty()) {
            groups.add(FileNode.group(id, label, total(parts), tip, children).look(look));
        }
    }

    private static Msg label(Kind kind) {
        return switch (kind) {
            case CONVERSATION -> Msg.DATA_CONVERSATIONS;
            case REWIND -> Msg.DATA_REWIND;
            case SESSION_ENV -> Msg.DATA_SESSION_ENV;
        };
    }

    private static Msg tip(Kind kind) {
        return switch (kind) {
            case CONVERSATION -> Msg.DATA_CONVERSATIONS_TIP;
            case REWIND -> Msg.DATA_REWIND_TIP;
            case SESSION_ENV -> Msg.DATA_SESSION_ENV_TIP;
        };
    }

    // 폴더 이름이 대화 ID 가 아니면 그대로 보인다
    private static FileNode row(
            Kind kind, String folder, StoredItem item, ConversationTitles titles, Instant now, ZoneId zone) {
        Optional<ConversationId> conversation = ConversationId.parse(folder);
        String label = conversation
                .map(id -> ArtifactNodes.label(item.path().env(), id, titles))
                .orElse(folder);
        // 보관한 대화(#377)의 것은 흐리게, 툴팁에 보관 표시 — 산출물 화면 · 사이드바와 같다(#408)
        boolean archived = conversation
                .filter(id -> titles.archived(item.path().env(), id))
                .isPresent();
        FileNode row = ArtifactNodes.folder(folder, label, item, now, zone);
        String tip = label + " · " + row.tooltip();
        FileNode.Opens opens = switch (kind) {
            case CONVERSATION -> FileNode.Opens.CONTAINING_FOLDER;
            case REWIND, SESSION_ENV -> FileNode.Opens.FOLDER;
        };
        return new FileNode(
                folder,
                label,
                row.detail(),
                conversation
                        .map(id -> ArtifactNodes.archivedTip(item.path().env(), id, titles, tip))
                        .orElse(tip),
                archived,
                Optional.of(new FileNode.Target(item.path(), opens, true)),
                List.of());
    }

    private static String total(List<? extends ToolDataPart> parts) {
        long bytes = 0;
        boolean partial = false;
        for (ToolDataPart part : parts) {
            bytes += part.item().bytes();
            partial |= part.item().partial();
        }
        String size = FileSizes.text(bytes);
        return partial ? Msg.FILES_SIZE_PARTIAL.text(size) : size;
    }
}
