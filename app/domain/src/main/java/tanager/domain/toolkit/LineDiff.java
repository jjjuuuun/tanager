package tanager.domain.toolkit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 두 판의 줄 단위 비교(#374) — Myers 의 O(ND) 차이 알고리즘. 앞뒤의 같은 줄을 먼저 덜어 내고, 바꾼 줄이 {@link #MAX_EDITS} 를 넘으면 가운데를
 * 통째로 바꾼 것으로 본다(결과는 맞지만 최소가 아닐 수 있다). 순수 함수다.
 *
 * @param lines 이전 · 이후 순서대로 섞인 줄(번호는 1부터)
 */
public record LineDiff(List<Line> lines) {

    /** 최소 비교를 찾을 바꾼 줄 수의 상한. 넘으면 기억할 자취가 이 수의 제곱으로 커진다. */
    public static final int MAX_EDITS = 1000;

    /** 비교 결과의 줄 하나. */
    public sealed interface Line {
        /** 줄 글자(줄바꿈 없음). */
        String text();

        /** 양쪽에 다 있는 줄. */
        record Same(int before, int after, String text) implements Line {
            public Same {
                Objects.requireNonNull(text, "text");
            }
        }

        /** 이전에만 있는 줄. */
        record Removed(int before, String text) implements Line {
            public Removed {
                Objects.requireNonNull(text, "text");
            }
        }

        /** 이후에만 있는 줄. */
        record Added(int after, String text) implements Line {
            public Added {
                Objects.requireNonNull(text, "text");
            }
        }
    }

    /** 나란히 보기의 줄 종류. */
    public enum Kind {
        SAME,
        /** 뺀 줄과 더한 줄의 짝. */
        CHANGED,
        REMOVED,
        ADDED
    }

    /** 번호 붙은 한쪽 줄. */
    public record Numbered(int number, String text) {
        public Numbered {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * 나란히 보기의 줄 하나.
     *
     * @param before 왼쪽(이전). 더한 줄만이면 empty
     * @param after 오른쪽(이후). 뺀 줄만이면 empty
     */
    public record Row(Optional<Numbered> before, Optional<Numbered> after, Kind kind) {
        public Row {
            Objects.requireNonNull(before, "before");
            Objects.requireNonNull(after, "after");
            Objects.requireNonNull(kind, "kind");
        }
    }

    public LineDiff {
        lines = List.copyOf(lines);
    }

    /** {@code before} → {@code after} 의 비교. */
    public static LineDiff of(List<String> before, List<String> after) {
        int[] a = new int[before.size()];
        int[] b = new int[after.size()];
        intern(before, after, a, b);
        int prefix = 0;
        while (prefix < a.length && prefix < b.length && a[prefix] == b[prefix]) {
            prefix++;
        }
        int suffix = 0;
        while (suffix < a.length - prefix
                && suffix < b.length - prefix
                && a[a.length - 1 - suffix] == b[b.length - 1 - suffix]) {
            suffix++;
        }
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < prefix; i++) {
            lines.add(new Line.Same(i + 1, i + 1, before.get(i)));
        }
        new Middle(before, after, a, b, prefix, a.length - suffix, b.length - suffix).into(lines);
        for (int i = suffix; i > 0; i--) {
            lines.add(new Line.Same(a.length - i + 1, b.length - i + 1, before.get(a.length - i)));
        }
        return new LineDiff(lines);
    }

    /** 더한 줄 수. */
    public int added() {
        int count = 0;
        for (Line line : lines) {
            if (line instanceof Line.Added) {
                count++;
            }
        }
        return count;
    }

    /** 뺀 줄 수. */
    public int removed() {
        int count = 0;
        for (Line line : lines) {
            if (line instanceof Line.Removed) {
                count++;
            }
        }
        return count;
    }

    /** 나란히 보기: 같은 줄 사이의 뺀 줄과 더한 줄을 차례로 짝짓고, 남는 쪽은 반대편을 비운다. */
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        List<Numbered> removed = new ArrayList<>();
        List<Numbered> added = new ArrayList<>();
        for (Line line : lines) {
            switch (line) {
                case Line.Same same -> {
                    pair(removed, added, rows);
                    rows.add(new Row(
                            Optional.of(new Numbered(same.before(), same.text())),
                            Optional.of(new Numbered(same.after(), same.text())),
                            Kind.SAME));
                }
                case Line.Removed gone -> removed.add(new Numbered(gone.before(), gone.text()));
                case Line.Added put -> added.add(new Numbered(put.after(), put.text()));
            }
        }
        pair(removed, added, rows);
        return List.copyOf(rows);
    }

    private static void pair(List<Numbered> removed, List<Numbered> added, List<Row> into) {
        for (int i = 0; i < Math.max(removed.size(), added.size()); i++) {
            Optional<Numbered> left = i < removed.size() ? Optional.of(removed.get(i)) : Optional.empty();
            Optional<Numbered> right = i < added.size() ? Optional.of(added.get(i)) : Optional.empty();
            Kind kind =
                    left.isPresent() && right.isPresent() ? Kind.CHANGED : left.isPresent() ? Kind.REMOVED : Kind.ADDED;
            into.add(new Row(left, right, kind));
        }
        removed.clear();
        added.clear();
    }

    // 줄 비교를 정수 비교로 바꾼다
    private static void intern(List<String> before, List<String> after, int[] a, int[] b) {
        Map<String, Integer> ids = new HashMap<>();
        for (int i = 0; i < a.length; i++) {
            a[i] = ids.computeIfAbsent(before.get(i), key -> ids.size());
        }
        for (int i = 0; i < b.length; i++) {
            b[i] = ids.computeIfAbsent(after.get(i), key -> ids.size());
        }
    }

    /** 앞뒤를 덜어 낸 가운데 [from, toA) × [from, toB) 의 Myers 비교. */
    private record Middle(List<String> before, List<String> after, int[] a, int[] b, int from, int toA, int toB) {

        void into(List<Line> lines) {
            int n = toA - from;
            int m = toB - from;
            List<int[]> trace = new ArrayList<>();
            int limit = Math.min(n + m, MAX_EDITS);
            for (int d = 0; d <= limit; d++) {
                int[] now = new int[2 * d + 1];
                for (int k = -d; k <= d; k += 2) {
                    int x;
                    if (d == 0) {
                        x = 0;
                    } else if (k == -d || (k != d && at(trace, d - 1, k - 1) < at(trace, d - 1, k + 1))) {
                        x = at(trace, d - 1, k + 1);
                    } else {
                        x = at(trace, d - 1, k - 1) + 1;
                    }
                    int y = x - k;
                    while (x < n && y < m && a[from + x] == b[from + y]) {
                        x++;
                        y++;
                    }
                    now[k + d] = x;
                    if (x >= n && y >= m) {
                        trace.add(now);
                        lines.addAll(backtrack(trace, d, n, m));
                        return;
                    }
                }
                trace.add(now);
            }
            // 너무 많이 바뀌었다 — 가운데를 통째로 바꾼 것으로 본다
            for (int i = from; i < toA; i++) {
                lines.add(new Line.Removed(i + 1, before.get(i)));
            }
            for (int j = from; j < toB; j++) {
                lines.add(new Line.Added(j + 1, after.get(j)));
            }
        }

        private static int at(List<int[]> trace, int d, int k) {
            return trace.get(d)[k + d];
        }

        private List<Line> backtrack(List<int[]> trace, int edits, int n, int m) {
            List<Line> reversed = new ArrayList<>();
            int x = n;
            int y = m;
            for (int d = edits; d > 0; d--) {
                int k = x - y;
                boolean down = k == -d || (k != d && at(trace, d - 1, k - 1) < at(trace, d - 1, k + 1));
                int previousK = down ? k + 1 : k - 1;
                int previousX = at(trace, d - 1, previousK);
                int previousY = previousX - previousK;
                int startX = down ? previousX : previousX + 1;
                while (x > startX) {
                    x--;
                    y--;
                    reversed.add(same(x, y));
                }
                if (down) {
                    reversed.add(new Line.Added(from + previousY + 1, after.get(from + previousY)));
                } else {
                    reversed.add(new Line.Removed(from + previousX + 1, before.get(from + previousX)));
                }
                x = previousX;
                y = previousY;
            }
            while (x > 0) {
                x--;
                y--;
                reversed.add(same(x, y));
            }
            return reversed.reversed();
        }

        private Line same(int x, int y) {
            return new Line.Same(from + x + 1, from + y + 1, before.get(from + x));
        }
    }
}
