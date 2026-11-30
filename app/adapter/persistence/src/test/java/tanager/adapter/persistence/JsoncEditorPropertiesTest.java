package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.JsonValue;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 임의의 주석 · 공백 · 끝 쉼표 배치에서 고친 결과를 다시 읽으면 바꾼 값만 다르고, 고치지 않은 글자는 그대로다(#272). 문서는 씨앗 하나로
 * 만든다 — 구조와 함께 값 · 주석이 놓인 자리를 알아야 해서다.
 */
class JsoncEditorPropertiesTest {
    private static final JsonMapper LENIENT = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS, JsonReadFeature.ALLOW_TRAILING_COMMA)
            .build();
    private static final Pattern COMMENT = Pattern.compile("/\\*c\\d+\\*/|//c\\d+\\n");
    // 공백뿐인 빈 객체 — 키를 넣을 때 그 공백은 새 줄 · 들여쓰기로 바뀐다
    private static final Pattern BLANK_OBJECT = Pattern.compile("\\{[ \\t\\r\\n]+\\}");

    /** 만든 문서와, 바꿀 수 있는 값(스칼라)의 자리 · 키를 넣을 수 있는 객체 · 지울 수 있는 멤버의 자리. */
    private record Doc(String text, List<Leaf> leaves, List<List<String>> objects, List<Leaf> members) {}

    /** {@code [start, end)} — 값이면 값의 글자, 멤버면 키부터 값 뒤 쉼표까지(쉼표가 없으면 값 끝까지). */
    private record Leaf(List<String> path, int start, int end) {}

    /** 씨앗 하나로 주석 · 공백 · 끝 쉼표를 흩뿌린 문서를 만든다. */
    private static final class Writer {
        private final Random random;
        private final StringBuilder out = new StringBuilder();
        private final List<Leaf> leaves = new ArrayList<>();
        private final List<List<String>> objects = new ArrayList<>();
        private final List<Leaf> members = new ArrayList<>();
        private int comments;

        Writer(long seed) {
            this.random = new Random(seed);
        }

        Doc document() {
            trivia();
            object(List.of(), 0);
            trivia();
            return new Doc(out.toString(), leaves, objects, members);
        }

        private void trivia() {
            int pieces = random.nextInt(3);
            for (int i = 0; i < pieces; i++) {
                switch (random.nextInt(7)) {
                    case 0 -> out.append(' ');
                    case 1 -> out.append('\n');
                    case 2 -> out.append("\n  ");
                    case 3 -> out.append('\t');
                    case 4 -> out.append("\r\n");
                    case 5 -> out.append("/*c").append(comments++).append("*/");
                    default -> out.append("//c").append(comments++).append('\n');
                }
            }
        }

        private void object(List<String> path, int depth) {
            objects.add(path);
            out.append('{');
            int count = random.nextInt(depth == 0 ? 5 : 4);
            for (int i = 0; i < count; i++) {
                trivia();
                String key = "k" + i;
                List<String> child = append(path, key);
                int keyStart = out.length();
                out.append('"').append(key).append('"');
                trivia();
                out.append(':');
                trivia();
                value(child, depth);
                int end = out.length();
                trivia();
                if (i < count - 1 || random.nextBoolean()) {
                    out.append(',');
                    end = out.length();
                }
                members.add(new Leaf(child, keyStart, end));
            }
            trivia();
            out.append('}');
        }

        private void value(List<String> path, int depth) {
            int kind = random.nextInt(depth < 2 ? 6 : 5);
            int start = out.length();
            switch (kind) {
                case 0 -> out.append(random.nextInt(2000) - 1000);
                case 1 ->
                    out.append("\"s{/*x*/}\\\"\\u0041한")
                            .append(random.nextInt(10))
                            .append('"');
                case 2 -> out.append(random.nextBoolean());
                case 3 -> out.append("null");
                case 4 -> out.append("[1, \"]\", {\"a\": [] }]");
                default -> {
                    object(path, depth + 1);
                    return;
                }
            }
            leaves.add(new Leaf(path, start, out.length()));
        }
    }

    private static List<String> append(List<String> path, String key) {
        List<String> longer = new ArrayList<>(path);
        longer.add(key);
        return List.copyOf(longer);
    }

    private static ConfigPath configPath(List<String> keys) {
        return new ConfigPath(keys);
    }

    private static ObjectNode tree(String text) {
        try {
            return (ObjectNode) LENIENT.readTree(text);
        } catch (Exception e) {
            throw new AssertionError("다시 읽지 못했다:\n" + text, e);
        }
    }

    private static ObjectNode parentOf(ObjectNode root, List<String> path) {
        ObjectNode node = root;
        for (String key : path.subList(0, path.size() - 1)) {
            JsonNode next = node.get(key);
            if (!(next instanceof ObjectNode object)) {
                ObjectNode created = LENIENT.createObjectNode();
                node.set(key, created);
                node = created;
            } else {
                node = object;
            }
        }
        return node;
    }

    private static <T> T pick(Random random, List<T> items) {
        return items.get(random.nextInt(items.size()));
    }

    private static boolean isSubsequence(String small, String large) {
        int j = 0;
        for (int i = 0; i < large.length() && j < small.length(); i++) {
            if (large.charAt(i) == small.charAt(j)) {
                j++;
            }
        }
        return j == small.length();
    }

    private static List<String> comments(String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = COMMENT.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group());
        }
        return found;
    }

    @Property(tries = 300)
    @Label("있는 값을 바꾸면 그 값의 글자만 바뀌고 다시 읽으면 그 값만 다르다")
    void replacingKeepsEveryOtherByte(@ForAll long seed) {
        // given
        Doc doc = new Writer(seed).document();
        Random random = new Random(seed ^ 0x5DEECE66DL);
        if (doc.leaves().isEmpty()) {
            return;
        }
        Leaf leaf = pick(random, doc.leaves());
        int number = random.nextInt(100_000);

        // when
        String edited = JsoncEditor.edit(doc.text(), configPath(leaf.path()), Optional.of(new JsonValue.Int(number)))
                .value()
                .orElseThrow();

        // then
        String expected =
                doc.text().substring(0, leaf.start()) + number + doc.text().substring(leaf.end());
        assertThat(edited).isEqualTo(expected);
        ObjectNode want = tree(doc.text());
        parentOf(want, leaf.path()).put(leaf.path().getLast(), number);
        assertThat(tree(edited)).isEqualTo(want);
    }

    @Property(tries = 300)
    @Label("없는 키를 넣으면 글자를 더하기만 하고(빈 객체 안의 공백만 줄로 바뀐다) 주석은 그대로이며 다시 읽으면 그 키만 늘었다")
    void insertingOnlyAddsText(@ForAll long seed) {
        // given
        Doc doc = new Writer(seed).document();
        Random random = new Random(seed ^ 0x5DEECE66DL);
        List<String> path = append(pick(random, doc.objects()), "new");
        if (random.nextBoolean()) {
            path = append(path, "deep");
        }

        // when
        String edited = JsoncEditor.edit(doc.text(), configPath(path), Optional.of(new JsonValue.Text("값")))
                .value()
                .orElseThrow();

        // then
        assertThat(isSubsequence(BLANK_OBJECT.matcher(doc.text()).replaceAll("{}"), edited))
                .as("원문이 결과의 부분열\n%s\n---\n%s", doc.text(), edited)
                .isTrue();
        assertThat(comments(edited)).isEqualTo(comments(doc.text()));
        ObjectNode want = tree(doc.text());
        parentOf(want, path).put(path.getLast(), "값");
        assertThat(tree(edited)).isEqualTo(want);
    }

    @Property(tries = 300)
    @Label("키를 지우면 글자를 빼기만 하고, 그 멤버 밖의 주석은 그대로이며, 다시 읽으면 그 키만 없다")
    void removingOnlyDeletesText(@ForAll long seed) {
        // given
        Doc doc = new Writer(seed).document();
        Random random = new Random(seed ^ 0x5DEECE66DL);
        if (doc.members().isEmpty()) {
            return;
        }
        Leaf member = pick(random, doc.members());
        List<String> path = member.path();

        // when
        String edited = JsoncEditor.edit(doc.text(), configPath(path), Optional.empty())
                .value()
                .orElseThrow();

        // then
        assertThat(isSubsequence(edited, doc.text()))
                .as("결과가 원문의 부분열\n%s\n---\n%s", doc.text(), edited)
                .isTrue();
        String outside = doc.text().substring(0, member.start()) + doc.text().substring(member.end());
        assertThat(comments(edited)).isEqualTo(comments(outside));
        ObjectNode want = tree(doc.text());
        parentOf(want, path).remove(path.getLast());
        assertThat(tree(edited)).isEqualTo(want);
    }
}
