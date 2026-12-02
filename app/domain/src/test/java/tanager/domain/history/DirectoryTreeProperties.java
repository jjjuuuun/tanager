package tanager.domain.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.regex.Pattern;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

class DirectoryTreeProperties {

    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ShellEnvironment WSL = new ShellEnvironment.Wsl("U");
    private static final Instant T = Instant.parse("2026-01-01T00:00:00Z");

    /** 투영 입력 — 대소문자 중복 없는 이력 항목. */
    record Input(List<VisitedDirectory> entries) {}

    private static WorkspacePath path(ShellEnvironment env, String raw) {
        return WorkspacePath.of(env, raw).value().orElseThrow();
    }

    private static Arbitrary<WorkspacePath> wslPaths() {
        return segments().map(l -> path(WSL, "/" + String.join("/", l)));
    }

    private static Arbitrary<WorkspacePath> winPaths() {
        return segments()
                .flatMap(l -> Arbitraries.of("C:\\", "d:\\", "\\\\srv\\Share\\", "\\\\SRV\\share\\", "\\\\a-b\\s\\")
                        .map(root -> path(WIN, root + String.join("\\", l))));
    }

    private static Arbitrary<List<String>> segments() {
        // NFD 한글은 정렬 키를 NFC 로 맞추는지 보려고 넣는다.
        return Arbitraries.of(
                        "a",
                        "B",
                        "b",
                        "src",
                        "Src",
                        "x y",
                        "proj",
                        "_archive",
                        "a0",
                        "가",
                        Normalizer.normalize("하", Normalizer.Form.NFD))
                .list()
                .ofMaxSize(4);
    }

    private static Arbitrary<VisitedDirectory> entries() {
        return Combinators.combine(Arbitraries.oneOf(wslPaths(), winPaths()), Arbitraries.of(false, true))
                .as((p, hidden) -> new VisitedDirectory(p, T, T, 1, false, Optional.empty(), hidden));
    }

    @Provide
    Arbitrary<Input> inputs() {
        return entries().list().ofMaxSize(12).map(entries -> new Input(uniqueByKey(entries)));
    }

    // 대소문자만 다른 Windows 경로는 같은 키다. 먼저 나온 것만 남겨 restore 가 무엇도 합치지 않게 한다.
    private static List<VisitedDirectory> uniqueByKey(List<VisitedDirectory> entries) {
        Map<WorkspacePath, VisitedDirectory> unique = new LinkedHashMap<>();
        for (VisitedDirectory v : entries) {
            unique.putIfAbsent(v.path(), v);
        }
        return List.copyOf(unique.values());
    }

    // 검색어가 있어도 #74 불변식이 그대로인지 보려고 빈 검색어 · 구분자 있는 · 없는 검색어를 섞는다.
    @Provide
    Arbitrary<String> queries() {
        return Arbitraries.of(
                "", "a", "B", "src", "x y", "proj", "_", "a0", "/", "\\", "a/b", "src\\a", "c:/", "srv", "zz");
    }

    private static HistoryTree project(Input input, boolean showHidden) {
        return project(input, showHidden, "");
    }

    private static HistoryTree project(Input input, boolean showHidden, String text) {
        WorkHistory h = WorkHistory.restore(input.entries(), HistoryPolicy.DEFAULT);
        return DirectoryTree.project(h, new TreeQuery(text, showHidden, List.of(WSL, WIN)));
    }

    private static void collect(List<TreeNode> nodes, List<TreeNode.Folder> out) {
        for (TreeNode n : nodes) {
            if (n instanceof TreeNode.Folder f) {
                out.add(f);
                collect(f.children(), out);
            }
        }
    }

    private static List<TreeNode.Folder> folders(HistoryTree tree) {
        List<TreeNode.Folder> out = new ArrayList<>();
        for (EnvironmentNode e : tree.environments()) {
            collect(e.children(), out);
        }
        return out;
    }

    @Property
    @Label("보이는 방문 경로는 모두 트리에 방문 노드로 정확히 한 번 나타난다")
    void everyVisitAppearsExactlyOnce(@ForAll("inputs") Input input, @ForAll boolean showHidden) {
        // when
        List<WorkspacePath> shown = folders(project(input, showHidden)).stream()
                .filter(f -> f.visit().isPresent())
                .map(f -> f.visit().orElseThrow().path())
                .toList();

        // then
        List<WorkspacePath> expected = input.entries().stream()
                .filter(v -> showHidden || !v.hidden())
                .map(VisitedDirectory::path)
                .toList();
        assertThat(shown).hasSize(expected.size()).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Property
    @Label("압축 뒤 방문 없는 중간 폴더는 자식이 둘 이상이거나 루트다")
    void unvisitedInnerNodesBranchOrAreRoots(@ForAll("inputs") Input input) {
        // when
        List<TreeNode.Folder> all = folders(project(input, false));

        // then
        for (TreeNode.Folder f : all) {
            boolean isRoot = f.path().parent().isEmpty();
            if (f.visit().isEmpty() && !isRoot) {
                assertThat(f.children()).as("압축되지 않은 중간 노드 %s", f.label()).hasSizeGreaterThan(1);
            }
            if (f.visit().isEmpty() && isRoot) {
                assertThat(f.children()).isNotEmpty();
            }
        }
    }

    @Property
    @Label("모든 폴더의 자식 경로는 그 폴더 경로 아래에 있고 라벨은 비지 않는다")
    void childrenLieUnderParent(@ForAll("inputs") Input input) {
        // when
        List<TreeNode.Folder> all = folders(project(input, true));

        // then
        for (TreeNode.Folder f : all) {
            assertThat(f.label()).isNotBlank();
            for (TreeNode c : f.children()) {
                if (c instanceof TreeNode.Folder child) {
                    assertThat(isUnder(child.path(), f.path())).isTrue();
                }
            }
        }
    }

    @Property
    @Label("라벨은 path().path() 의 끝부분과 글자까지 같다")
    void labelIsExactSuffixOfPath(
            @ForAll("inputs") Input input, @ForAll boolean showHidden, @ForAll("queries") String text) {
        // when
        List<TreeNode.Folder> all = folders(project(input, showHidden, text));

        // then
        for (TreeNode.Folder f : all) {
            assertThat(f.path().path()).as("라벨 %s", f.label()).endsWith(f.label());
        }
    }

    @Property
    @Label("대소문자 중복 없는 같은 입력의 투영은 항목 순서와 상관없이 표기까지 같은 트리다")
    void projectionIgnoresInputOrder(
            @ForAll("inputs") Input input,
            @ForAll boolean showHidden,
            @ForAll("queries") String text,
            @ForAll long seed) {
        // given
        Random random = new Random(seed);
        List<VisitedDirectory> entries = new ArrayList<>(input.entries());
        Collections.shuffle(entries, random);

        // when
        String original = shape(project(input, showHidden, text));
        String shuffled = shape(project(new Input(entries), showHidden, text));

        // then
        assertThat(shuffled).isEqualTo(original);
    }

    @Property
    @Label("형제 폴더는 루트 종류 → 라벨 세그먼트(NFC · 대소문자 무시 → 원문) 순이다")
    void siblingsFollowSortRules(
            @ForAll("inputs") Input input, @ForAll boolean showHidden, @ForAll("queries") String text) {
        // when
        HistoryTree tree = project(input, showHidden, text);

        // then
        for (EnvironmentNode e : tree.environments()) {
            assertSorted(e.children(), true);
        }
    }

    private static final Comparator<String> FOLDED = Comparator.comparing(
            (String s) -> Normalizer.normalize(s, Normalizer.Form.NFC), String.CASE_INSENSITIVE_ORDER);

    private static void assertSorted(List<TreeNode> nodes, boolean roots) {
        List<TreeNode.Folder> siblings = new ArrayList<>();
        for (TreeNode n : nodes) {
            switch (n) {
                case TreeNode.Folder f -> {
                    siblings.add(f);
                    assertSorted(f.children(), false);
                }
                case TreeNode.Conversation _, TreeNode.MoreConversations _ -> {}
            }
        }
        for (int i = 1; i < siblings.size(); i++) {
            TreeNode.Folder a = siblings.get(i - 1);
            TreeNode.Folder b = siblings.get(i);
            assertThat(compareFolders(a, b, roots))
                    .as("%s 가 %s 보다 앞선다", a.label(), b.label())
                    .isNegative();
        }
    }

    // 루트는 드라이브 → UNC → WSL, 그다음 드라이브 글자 · UNC 호스트 · 공유와 경로 세그먼트. 루트가 아니면 라벨 세그먼트.
    private static int compareFolders(TreeNode.Folder a, TreeNode.Folder b, boolean roots) {
        if (!roots) {
            return compareSegments(labelSegments(a), labelSegments(b));
        }
        int byKind = Integer.compare(rootRank(a.path()), rootRank(b.path()));
        return byKind != 0 ? byKind : compareSegments(rootKey(a.path()), rootKey(b.path()));
    }

    private static List<String> labelSegments(TreeNode.Folder f) {
        String separator = f.path().env() instanceof ShellEnvironment.Windows ? "\\" : "/";
        return List.of(f.label().split(Pattern.quote(separator)));
    }

    private static int rootRank(WorkspacePath p) {
        if (p.env() instanceof ShellEnvironment.Wsl) {
            return 2;
        }
        return p.root().startsWith("\\\\") ? 1 : 0;
    }

    private static List<String> rootKey(WorkspacePath p) {
        List<String> key = new ArrayList<>();
        String root = p.root();
        if (rootRank(p) == 0) {
            key.add(root.substring(0, 1));
        } else if (rootRank(p) == 1) {
            key.addAll(List.of(root.substring(2).split(Pattern.quote("\\"))));
        }
        key.addAll(p.segments());
        return key;
    }

    // 세그먼트마다 NFC · 대소문자 무시로 먼저 가르고, 모두 같으면 원문으로 가른다.
    private static int compareSegments(List<String> a, List<String> b) {
        int folded = lexicographic(a, b, FOLDED);
        return folded != 0 ? folded : lexicographic(a, b, Comparator.naturalOrder());
    }

    private static int lexicographic(List<String> a, List<String> b, Comparator<String> element) {
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            int c = element.compare(a.get(i), b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(a.size(), b.size());
    }

    // 환경 → 자식 순서 · 라벨 · 경로 표기 · 방문 여부를 그대로(대소문자 보존) 펼친다.
    private static String shape(HistoryTree tree) {
        StringBuilder sb = new StringBuilder();
        for (EnvironmentNode e : tree.environments()) {
            sb.append(e.env()).append('\n');
            shape(e.children(), 1, sb);
        }
        return sb.toString();
    }

    private static void shape(List<TreeNode> nodes, int depth, StringBuilder sb) {
        for (TreeNode n : nodes) {
            sb.append("  ".repeat(depth));
            switch (n) {
                case TreeNode.Folder f -> {
                    sb.append(f.label())
                            .append('|')
                            .append(f.path().path())
                            .append('|')
                            .append(f.visit().isPresent())
                            .append('\n');
                    shape(f.children(), depth + 1, sb);
                }
                case TreeNode.Conversation c ->
                    sb.append('~').append(c.conversation().id().value()).append('\n');
                case TreeNode.MoreConversations m ->
                    sb.append('+').append(m.hidden()).append('\n');
            }
        }
    }

    private static boolean isUnder(WorkspacePath child, WorkspacePath ancestor) {
        Optional<WorkspacePath> p = child.parent();
        while (p.isPresent()) {
            if (p.get().equals(ancestor)) {
                return true;
            }
            p = p.get().parent();
        }
        return false;
    }
}
