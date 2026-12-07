package tanager.domain.history;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 이력과 이전 대화를 사이드바의 "환경 → 폴더 → 대화" 트리로 투영하는 순수 함수. 열린 셸 창(세션)은 트리에 없다(사용자 결정 2026-12-02, #322).
 *
 * <p>방문 기록이 없고 자식이 폴더 하나뿐인 폴더는 자식과 합친다(루트 포함, {@code /} + {@code mnt} → {@code /mnt}). 폴더는 문자열이
 * 아니라 {@link WorkspacePath} 로 묶으므로 Windows 에서 대소문자만 다른 경로는 같은 노드다. 항목 수 N 에 대해 O(N log N)이고 경로
 * 깊이에 비례한다(정렬 한 번 + 경로마다 조상 사슬).
 *
 * <p>검색어가 있으면 보이는 방문 중 검색어에 맞은 폴더({@code matched})와 그 조상만 남기고 압축을 다시 계산한다.
 * 검색어에 구분자({@code /} · {@code \})가 없으면 폴더 이름(루트는 경로) · 별칭에서, 있으면 전체 경로 · 별칭에서 찾는다 — 검색어
 * {@code home} 이 {@code /home} 아래 전부를 고르지 않게. Windows 경로와 비교할 때만 검색어의 {@code /} 를 {@code \} 로 읽는다
 * ({@code work/inf} 로 {@code C:\work\infra} 를 찾게). WSL 경로를 {@code \} 로 찾지는 않는다. 고정됨 섹션도 같은 규칙으로 거른다. 방문
 * 기록이 없는 부모의 표기는 거르기 전에 보이는 방문으로 정해 검색 중에도 검색하지 않을 때와 같다.
 *
 * <p>이전 대화(FR-TK-09)는 cwd 와 같은 경로의 보이는 방문 폴더 바로 아래(대화 → 더 보기 → 하위 폴더)에 붙는다. 방문 노드는 압축되지
 * 않으므로 대화는 압축을 바꾸지 않는다.
 */
public final class DirectoryTree {

    private static final String UNC_PREFIX = "\\\\";

    // 최근 먼저, 같은 시각이면 ID → 출처 순으로 가려 입력 순서와 상관없게 한다.
    private static final Comparator<PastConversation> CONVERSATION_ORDER = Comparator.comparing(
                    PastConversation::lastActive, Comparator.reverseOrder())
            .thenComparing(c -> c.id().value())
            .thenComparing(c -> c.source().id());

    // NFC 로 맞춘 뒤 대소문자 무시 — NFD 로 들어온 한글(macOS 등)이 낱자 코드값 때문에 앞으로 몰리지 않게.
    private static final Comparator<String> FOLDED_ORDER =
            Comparator.comparing(DirectoryTree::nfc, String.CASE_INSENSITIVE_ORDER);

    // 대소문자 무시로 먼저 가르고, 같으면 자연 순서(NFC → 원문)로 가려 항상 같은 순서가 되게 한다.
    private static final Comparator<String> NAME_ORDER =
            FOLDED_ORDER.thenComparing(DirectoryTree::nfc).thenComparing(Comparator.naturalOrder());

    // 라벨을 세그먼트 목록 단위로 비교한다 — 구분자가 순서에 끼지 않아 Windows 와 WSL 이 같은 순서를 낸다.
    private static final Comparator<List<String>> SEGMENTS_ORDER =
            lexicographic(FOLDED_ORDER).thenComparing(lexicographic(NAME_ORDER));

    // 이름순, 같은 이름이면 Windows 먼저.
    private static final Comparator<ShellEnvironment> ENVIRONMENT_ORDER = Comparator.comparing(
                    DirectoryTree::environmentName, NAME_ORDER)
            .thenComparing(env -> env instanceof ShellEnvironment.Wsl);

    // 경로 문자열이 같으면(배포판마다 같은 경로) 환경으로 가려 Map 순회 순서와 상관없게 한다.
    private static final Comparator<VisitedDirectory> ENTRY_ORDER = Comparator.<VisitedDirectory, String>comparing(
                    v -> v.path().path())
            .thenComparing(v -> v.path().env(), ENVIRONMENT_ORDER);

    private static final Comparator<Built> FOLDER_ORDER =
            Comparator.comparing(Built::kind).thenComparing(Built::key, SEGMENTS_ORDER);

    // 라벨이 같으면 경로 문자열 → 환경으로 가려 입력 순서와 상관없이 같은 순서가 되게 한다.
    private static final Comparator<PinnedEntry> PINNED_ORDER =
            Comparator.comparing(PinnedEntry::label, NAME_ORDER).thenComparing(PinnedEntry::entry, ENTRY_ORDER);

    private DirectoryTree() {}

    /** {@code history} 를 {@code query} 조건으로 투영한다. 대화 · 사라졌다고 확인된 경로는 없다. 입력은 바꾸지 않는다. */
    public static HistoryTree project(WorkHistory history, TreeQuery query) {
        return project(history, List.of(), query, Set.of());
    }

    /**
     * {@link #project(WorkHistory, TreeQuery)} 와 같되, {@code missing} 에 든 방문 폴더 · 고정 항목에 사라진 경로 표시를 붙인다
     * (FR-HIS-08). 방문 기록이 없는 폴더에는 붙이지 않는다.
     */
    public static HistoryTree project(WorkHistory history, TreeQuery query, Set<WorkspacePath> missing) {
        return project(history, List.of(), query, missing);
    }

    /** {@link #project(WorkHistory, TreeQuery)} 와 같되, {@code conversations} 를 cwd 와 같은 경로의 방문 폴더 아래에 붙인다(FR-TK-09). */
    public static HistoryTree project(WorkHistory history, List<PastConversation> conversations, TreeQuery query) {
        return project(history, conversations, query, Set.of());
    }

    /** 실행 중인 대화를 모르는 투영. */
    public static HistoryTree project(
            WorkHistory history, List<PastConversation> conversations, TreeQuery query, Set<WorkspacePath> missing) {
        return project(history, conversations, query, missing, Set.of());
    }

    /**
     * 이력 · 대화를 투영하고 {@code missing} 에 든 방문 폴더 · 고정 항목에 사라진 경로 표시를, {@code running} 에 든 대화에 실행 중 표시를 붙인다(#322 —
     * 순서와 보일 수는 바꾸지 않는다).
     *
     * <p>대화는 cwd 와 같은 경로({@link WorkspacePath} 비교)의 보이는 방문 폴더에만 붙고, 그런 폴더가 없으면 버린다 — 대화만으로 폴더를
     * 만들지 않는다. 폴더의 자식 맨 앞에 최근 순(같으면 ID 순)으로 {@code conversationsPerFolder} 개까지 오고, 나머지는 {@link
     * TreeNode.MoreConversations} 하나가 된다. 그 폴더가 {@code expandedConversations} 에 있으면 모두 온다. 고정됨 섹션에는 붙이지 않는다.
     * 검색 중에는 검색어에 맞은 폴더의 대화는 평소대로, 그 밖의 폴더에는 보이는 이름이 검색어에 맞은 대화만 붙고 그 폴더와 조상이 남는다(폴더 자체는
     * {@code matched} 가 아니다).
     *
     * <p>대화 표시 정보(#377, {@link WorkHistory#conversationLabels}): Tanager 이름이 있으면 그 이름으로 보이고 찾는다. 보관한 대화는 실행 중이거나
     * 그 폴더가 {@link TreeQuery#showArchived} 에 있을 때만 오고(보관 표시와 함께), 폴더의 대화 수 · 더 보기 쪽수에 들지 않는다 — 따로 센다.
     */
    public static HistoryTree project(
            WorkHistory history,
            List<PastConversation> conversations,
            TreeQuery query,
            Set<WorkspacePath> missing,
            Set<ConversationRef> running) {
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(conversations, "conversations");
        Objects.requireNonNull(query, "query");
        Set<WorkspacePath> gone = Set.copyOf(missing);
        Set<ConversationRef> runningNow = Set.copyOf(running);
        ConversationLabels labels = history.conversationLabels();
        // 보일 수가 0 이면 대화를 보이지 않는다 — 검색에서도 대화로 폴더를 남기지 않는다.
        List<PastConversation> attachableConversations =
                query.conversationsPerFolder() == 0 ? List.of() : List.copyOf(conversations);
        // 보관한 대화는 실행 중이거나 "보관한 대화 보기"인 폴더에서만 줄이 된다(#377)
        List<PastConversation> shownConversations = new ArrayList<>();
        for (PastConversation c : attachableConversations) {
            if (!labels.of(c.key()).archived()
                    || runningNow.contains(c.ref())
                    || query.showArchived().contains(c.cwd())) {
                shownConversations.add(c);
            }
        }

        Forest forest = new Forest();
        // 정렬해 넣어 방문 순서 · Map 순회 순서와 상관없이 같은 표기를 고른다.
        List<VisitedDirectory> entries = new ArrayList<>(history.entries().values());
        entries.sort(ENTRY_ORDER);
        List<VisitedDirectory> visible = new ArrayList<>();
        for (VisitedDirectory v : entries) {
            // 검색 결과와 상관없이 환경을 등록해 검색어를 칠 때 환경 노드가 깜빡이지 않게 한다.
            forest.environment(v.path().env());
            if (query.showHidden() || !v.hidden()) {
                visible.add(v);
                forest.spell(v.path());
                forest.visible.add(v.path());
            }
        }
        Optional<Filter> filter = Needle.of(query.text()).map(n -> Filter.of(visible, shownConversations, labels, n));
        for (VisitedDirectory v : visible) {
            if (filter.map(f -> f.kept().contains(v.path())).orElse(true)) {
                Node node = forest.node(v.path());
                node.visit = Optional.of(v);
                node.matched = filter.map(f -> f.matched().contains(v.path())).orElse(false);
            }
        }
        for (PastConversation c : shownConversations) {
            // 노드가 있고 방문이 붙어 있으면 보이는(검색 중이면 남은) 방문 폴더다.
            Optional<Node> node = forest.existing(c.cwd()).filter(n -> n.visit.isPresent());
            if (node.isPresent()
                    && filter.map(f -> node.get().matched || f.conversations().contains(c))
                            .orElse(true)) {
                node.get().conversations.add(c);
            }
        }

        Shape shape = new Shape(
                gone,
                query.conversationsPerFolder(),
                query.expandedConversations(),
                query.shownConversations(),
                attachable(forest, attachableConversations, labels, false, Set.of()),
                attachable(forest, attachableConversations, labels, true, runningNow),
                filter.map(Filter::conversations).orElse(Set.of()),
                runningNow,
                labels);
        List<EnvironmentNode> environments = new ArrayList<>();
        for (ShellEnvironment env : environmentOrder(query.environmentOrder(), forest.environments.keySet())) {
            EnvBuilder e = forest.environments.getOrDefault(env, new EnvBuilder());
            environments.add(new EnvironmentNode(env, folders(e.roots.values(), shape)));
        }
        return new HistoryTree(pinned(entries, filter, gone), environments);
    }

    // 보이는 방문 폴더(거르기 전)마다 cwd 가 같은 대화 수 — 검색으로 걸러도 "대화 2 / 40" 의 40 은 그대로다.
    // archived 면 보관한 대화를, 아니면 보관하지 않은 대화를 센다(#377). 실행 중이라 이미 보이는 대화(skip)는 세지 않는다.
    private static Map<WorkspacePath, Integer> attachable(
            Forest forest,
            List<PastConversation> conversations,
            ConversationLabels labels,
            boolean archived,
            Set<ConversationRef> skip) {
        Map<WorkspacePath, Integer> counts = new HashMap<>();
        for (PastConversation c : conversations) {
            if (forest.visible.contains(c.cwd())
                    && labels.of(c.key()).archived() == archived
                    && !skip.contains(c.ref())) {
                counts.merge(c.cwd(), 1, Integer::sum);
            }
        }
        return counts;
    }

    // 고정 항목은 숨길 수 없어 늘 보이는 방문이므로 showHidden 과 상관없고 filter 의 matched 로 가린다.
    private static List<PinnedEntry> pinned(
            List<VisitedDirectory> entries, Optional<Filter> filter, Set<WorkspacePath> missing) {
        List<PinnedEntry> result = new ArrayList<>();
        for (VisitedDirectory v : entries) {
            if (v.pinned() && filter.map(f -> f.matched().contains(v.path())).orElse(true)) {
                result.add(new PinnedEntry(v, pinnedLabel(v), filter.isPresent(), missing.contains(v.path())));
            }
        }
        result.sort(PINNED_ORDER);
        return result;
    }

    private static String pinnedLabel(VisitedDirectory v) {
        return v.alias().map(Alias::value).orElseGet(() -> name(v.path()));
    }

    // 마지막 세그먼트, 루트면 경로 전체.
    private static String name(WorkspacePath path) {
        List<String> segments = path.segments();
        return segments.isEmpty() ? path.path() : segments.getLast();
    }

    // 순서 목록의 환경(비어 있어도) → 목록에 없는 환경은 이름순(같은 이름이면 Windows 먼저).
    private static List<ShellEnvironment> environmentOrder(List<ShellEnvironment> order, Set<ShellEnvironment> seen) {
        Set<ShellEnvironment> result = new LinkedHashSet<>(order);
        List<ShellEnvironment> unlisted = new ArrayList<>();
        for (ShellEnvironment env : seen) {
            if (!result.contains(env)) {
                unlisted.add(env);
            }
        }
        unlisted.sort(ENVIRONMENT_ORDER);
        result.addAll(unlisted);
        return List.copyOf(result);
    }

    private static String environmentName(ShellEnvironment env) {
        return switch (env) {
            case ShellEnvironment.Wsl wsl -> wsl.distro();
            case ShellEnvironment.Windows _ -> "Windows";
        };
    }

    private static List<TreeNode> folders(Collection<Node> folders, Shape shape) {
        List<TreeNode> result = new ArrayList<>();
        List<Built> built = new ArrayList<>();
        for (Node n : folders) {
            built.add(compressed(n, shape));
        }
        built.sort(FOLDER_ORDER);
        for (Built b : built) {
            result.add(b.folder());
        }
        return result;
    }

    // 최근 순으로 보일 수(그 폴더의 보일 수가 있으면 그것)만큼, 넘으면 "더 보기" 하나. 펼친 폴더는 모두.
    // 보관한 대화(실행 중 · 보관한 대화 보기로 온 것)는 쪽수와 상관없이 모두 오고 더 보기에 들지 않는다(#377).
    private static List<TreeNode> conversations(WorkspacePath folder, List<PastConversation> attached, Shape shape) {
        List<PastConversation> ordered = new ArrayList<>();
        List<PastConversation> rows = new ArrayList<>();
        for (PastConversation c : attached) {
            if (shape.labels().of(c.key()).archived()) {
                rows.add(c);
            } else {
                ordered.add(c);
            }
        }
        ordered.sort(CONVERSATION_ORDER);
        int limit = shape.shown().getOrDefault(folder, shape.perFolder());
        int shown = shape.expanded().contains(folder) ? ordered.size() : Math.min(ordered.size(), limit);
        rows.addAll(ordered.subList(0, shown));
        rows.sort(CONVERSATION_ORDER);
        List<TreeNode> result = new ArrayList<>();
        for (PastConversation c : rows) {
            ConversationLabel label = shape.labels().of(c.key());
            result.add(new TreeNode.Conversation(
                    c,
                    shape.titleMatches().contains(c),
                    shape.running().contains(c.ref()),
                    label.name(),
                    label.archived()));
        }
        if (shown < ordered.size()) {
            result.add(new TreeNode.MoreConversations(folder, ordered.size() - shown));
        }
        return result;
    }

    // 방문 없이 폴더 하나만 품은 노드는 자식과 합쳐 한 줄로 만든다.
    // 라벨은 끝 노드의 표시 경로에서 잘라 만든다 — 중간 노드의 표기를 이어 붙이면 path() 와 대소문자가 어긋날 수 있다.
    // 대화는 방문 노드에만 붙으므로 압축은 대화와 상관없다.
    private static Built compressed(Node start, Shape shape) {
        Node end = start;
        while (end.visit.isEmpty() && end.children.size() == 1) {
            end = end.children.values().iterator().next();
        }
        WorkspacePath shown = end.displayPath();
        List<TreeNode> children = conversations(shown, end.conversations, shape);
        children.addAll(folders(end.children.values(), shape));
        boolean gone = end.visit.isPresent() && shape.missing().contains(shown);
        int total = end.visit.isPresent() ? shape.attachable().getOrDefault(shown, 0) : 0;
        int archived = end.visit.isPresent() ? shape.archived().getOrDefault(shown, 0) : 0;
        if (start.path.parent().isEmpty()) {
            return rootFolder(
                    new TreeNode.Folder(shown, shown.path(), end.visit, end.matched, children, gone, total, archived));
        }
        List<String> segments = shown.segments();
        List<String> labelSegments = segments.subList(start.path.segments().size() - 1, segments.size());
        String label = String.join(separator(shown.env()), labelSegments);
        return new Built(
                new TreeNode.Folder(shown, label, end.visit, end.matched, children, gone, total, archived),
                RootKind.NONE,
                labelSegments);
    }

    // 환경 바로 아래 루트는 종류(드라이브 → UNC → WSL '/') → 루트 이름(드라이브 글자 · UNC 호스트와 공유) → 라벨 세그먼트 순.
    private static Built rootFolder(TreeNode.Folder folder) {
        WorkspacePath path = folder.path();
        String root = path.root();
        RootKind kind;
        List<String> key = new ArrayList<>();
        switch (path.env()) {
            case ShellEnvironment.Wsl _ -> kind = RootKind.WSL;
            case ShellEnvironment.Windows _ -> {
                if (root.startsWith(UNC_PREFIX)) {
                    int sep = root.indexOf('\\', UNC_PREFIX.length());
                    kind = RootKind.UNC;
                    key.add(root.substring(UNC_PREFIX.length(), sep));
                    key.add(root.substring(sep + 1));
                } else {
                    kind = RootKind.DRIVE;
                    key.add(root.substring(0, 1));
                }
            }
        }
        key.addAll(path.segments());
        return new Built(folder, kind, key);
    }

    private static String nfc(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFC);
    }

    private static String separator(ShellEnvironment env) {
        return switch (env) {
            case ShellEnvironment.Wsl _ -> "/";
            case ShellEnvironment.Windows _ -> "\\";
        };
    }

    private static <T> Comparator<List<T>> lexicographic(Comparator<? super T> element) {
        return (a, b) -> {
            int n = Math.min(a.size(), b.size());
            for (int i = 0; i < n; i++) {
                int c = element.compare(a.get(i), b.get(i));
                if (c != 0) {
                    return c;
                }
            }
            return Integer.compare(a.size(), b.size());
        };
    }

    /** 형제 폴더 정렬 순위. 루트가 아닌 형제는 모두 {@code NONE} 이라 라벨 세그먼트로만 가린다. */
    private enum RootKind {
        NONE,
        DRIVE,
        UNC,
        WSL
    }

    /** 만든 폴더와 정렬 키. */
    private record Built(TreeNode.Folder folder, RootKind kind, List<String> key) {}

    /**
     * 폴더 노드를 만들 때 쓰는 조건 — 사라진 경로, 보일 대화 수(기본 · 폴더별), 대화를 모두 보일 폴더, 폴더마다 붙을 수 있는 대화 수(검색과
     * 상관없이, 보관한 것은 빼고)와 보관한 대화 수, 보이는 이름이 검색어에 맞은 대화, 지금 실행 중인 대화, 대화 표시 정보.
     */
    private record Shape(
            Set<WorkspacePath> missing,
            int perFolder,
            Set<WorkspacePath> expanded,
            Map<WorkspacePath, Integer> shown,
            Map<WorkspacePath, Integer> attachable,
            Map<WorkspacePath, Integer> archived,
            Set<PastConversation> titleMatches,
            Set<ConversationRef> running,
            ConversationLabels labels) {}

    /**
     * 정규화한 검색어(NFC · {@code Locale.ROOT} 소문자). {@code spansSegments} 는 구분자가 들어 있어 전체 경로에서 찾는지다. Windows 경로와
     * 비교할 때만 {@code /} 를 {@code \} 로 읽는다 — 사용자가 습관대로 {@code /} 를 쳐도 찾게. 반대로 WSL 경로를 {@code \} 로 찾지는 않고,
     * 별칭은 검색어 그대로 비교한다.
     */
    private record Needle(String text, boolean spansSegments) {

        static Optional<Needle> of(String raw) {
            String text = normalized(raw.strip());
            if (text.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new Needle(text, text.indexOf('/') >= 0 || text.indexOf('\\') >= 0));
        }

        boolean matches(VisitedDirectory v) {
            String target = spansSegments ? v.path().path() : name(v.path());
            return normalized(target).contains(pathText(v.path().env()))
                    || v.alias().map(a -> normalized(a.value()).contains(text)).orElse(false);
        }

        // 이름 · 요약은 경로가 아니라 글이라 구분자를 바꾸지 않고 검색어 그대로 찾는다. 보이는 이름(Tanager 이름 > /rename > 요약)에서 찾는다.
        boolean matches(PastConversation c, ConversationLabel label) {
            return label.name()
                    .map(Alias::value)
                    .or(c::shownTitle)
                    .map(t -> normalized(t).contains(text))
                    .orElse(false);
        }

        private String pathText(ShellEnvironment env) {
            return switch (env) {
                case ShellEnvironment.Windows _ -> text.replace('/', '\\');
                case ShellEnvironment.Wsl _ -> text;
            };
        }

        private static String normalized(String s) {
            return Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        }
    }

    /**
     * 검색 결과. {@code matched} 는 검색어에 맞은 보이는 방문, {@code conversations} 는 보이는 이름이 맞고 cwd 가 보이는 방문인 대화, {@code kept}
     * 는 그 둘의 경로와 조상 전부다. 일치 판정은 방문 · 대화마다 한 번만 한다.
     */
    private record Filter(Set<WorkspacePath> kept, Set<WorkspacePath> matched, Set<PastConversation> conversations) {

        Filter {
            kept = Set.copyOf(kept);
            matched = Set.copyOf(matched);
            conversations = Set.copyOf(conversations);
        }

        static Filter of(
                List<VisitedDirectory> visible,
                List<PastConversation> candidates,
                ConversationLabels labels,
                Needle needle) {
            Set<WorkspacePath> kept = new HashSet<>();
            Set<WorkspacePath> matched = new HashSet<>();
            Set<WorkspacePath> visiblePaths = new HashSet<>();
            for (VisitedDirectory v : visible) {
                visiblePaths.add(v.path());
                if (needle.matches(v)) {
                    matched.add(v.path());
                    keep(v.path(), kept);
                }
            }
            Set<PastConversation> conversations = new HashSet<>();
            for (PastConversation c : candidates) {
                if (visiblePaths.contains(c.cwd()) && needle.matches(c, labels.of(c.key()))) {
                    conversations.add(c);
                    keep(c.cwd(), kept);
                }
            }
            return new Filter(kept, matched, conversations);
        }

        // 이미 넣은 조상에서 멈춰 공통 조상을 다시 걷지 않는다.
        private static void keep(WorkspacePath path, Set<WorkspacePath> kept) {
            Optional<WorkspacePath> p = Optional.of(path);
            while (p.isPresent() && kept.add(p.get())) {
                p = p.get().parent();
            }
        }
    }

    /** 투영 중에만 쓰는 가변 작업대. 함수 밖으로 나가지 않는다. */
    private static final class Forest {
        private final Map<ShellEnvironment, EnvBuilder> environments = new LinkedHashMap<>();
        private final Map<WorkspacePath, Node> nodes = new HashMap<>();
        // 경로별 표기. 거르기 전에 보이는 방문을 정렬 순서로 넣어 검색 여부와 상관없이 같은 표기를 고른다.
        private final Map<WorkspacePath, WorkspacePath> spellings = new HashMap<>();
        // 보이는 방문의 경로(거르기 전). 폴더마다 붙을 수 있는 대화 수를 셀 때 쓴다.
        private final Set<WorkspacePath> visible = new HashSet<>();

        // 경로와 조상의 표기를 처음 본 것으로 정한다. 이미 정한 조상에서 멈춘다 — 그 위도 이미 정해져 있다.
        void spell(WorkspacePath path) {
            Optional<WorkspacePath> p = Optional.of(path);
            while (p.isPresent() && spellings.putIfAbsent(p.get(), p.get()) == null) {
                p = p.get().parent();
            }
        }

        EnvBuilder environment(ShellEnvironment env) {
            return environments.computeIfAbsent(env, e -> new EnvBuilder());
        }

        // 경로의 노드를 찾거나, 없으면 이미 있는 조상까지 거슬러 올라가며 만든다.
        Node node(WorkspacePath path) {
            Node existing = nodes.get(path);
            if (existing != null) {
                return existing;
            }
            Node created = new Node(spellings.getOrDefault(path, path));
            nodes.put(path, created);
            Optional<WorkspacePath> parent = path.parent();
            if (parent.isPresent()) {
                node(parent.get()).children.put(path, created);
            } else {
                environment(path.env()).roots.put(path, created);
            }
            return created;
        }

        Optional<Node> existing(WorkspacePath path) {
            return Optional.ofNullable(nodes.get(path));
        }
    }

    private static final class EnvBuilder {
        private final Map<WorkspacePath, Node> roots = new HashMap<>();
    }

    private static final class Node {
        // 그 아래 보이는 방문(거르기 전) 중 정렬 순서로 가장 앞선 것의 표기.
        private final WorkspacePath path;
        private Optional<VisitedDirectory> visit = Optional.empty();
        private boolean matched;
        // 방문 노드에만 붙는다. 순서는 만들 때 정한다.
        private final List<PastConversation> conversations = new ArrayList<>();
        private final Map<WorkspacePath, Node> children = new HashMap<>();

        Node(WorkspacePath path) {
            this.path = path;
        }

        // 방문 노드는 방문 기록의 표기를 쓴다.
        WorkspacePath displayPath() {
            return visit.map(VisitedDirectory::path).orElse(path);
        }
    }
}
