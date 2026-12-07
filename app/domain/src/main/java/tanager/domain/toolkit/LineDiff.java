package tanager.domain.toolkit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 두 판의 줄 단위 비교(#374) — Myers 의 O(ND) 차이 알고리즘을 선형 공간(가운데 뱀으로 나눠 풀기)으로 쓴다. 메모리는 줄 수에 비례하고, 걸리는 시간은
 * 계산 예산({@link #BUDGET})으로 묶는다. 예산을 다 쓰면 그 뒤 남은 하위 문제는 전부 통째로 바꾼 것으로 보고 {@link #approximate} 로 밝힌다(결과로
 * 양쪽을 다시 만들 수 있지만 최소가 아닐 수 있다). 같은 줄이 하나도 없으면 예산을 쓰지 않고 곧바로 정확한 통째 교체다. 순수 함수다.
 *
 * @param lines 이전 · 이후 순서대로 섞인 줄(번호는 1부터)
 * @param approximate 예산을 넘어 일부를 통째로 바꾼 것으로 봤다 — 줄 수가 최소보다 클 수 있다
 */
public record LineDiff(List<Line> lines, boolean approximate) {

    /**
     * 한 비교에서 대각선을 따라 나아가는 걸음 수의 상한. 리뷰 실측으로 5천만 걸음이 약 0.2초라 2억이면 파일 하나에 1초 안쪽이다 — 바뀐 줄 세기는 한
     * 조회에 30초까지라(ArtifactQueryService) 큰 파일 몇 개가 다른 파일을 다 밀어내지 않는다. 5천만일 때는 8천 줄 넘게 통째로 바꾸거나 1만 줄의
     * 절반을 바꾸면 근사가 됐다.
     */
    public static final long BUDGET = 200_000_000L;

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

    /** 최소로 찾은 비교. */
    public LineDiff(List<Line> lines) {
        this(lines, false);
    }

    /** {@code before} → {@code after} 의 비교. */
    public static LineDiff of(List<String> before, List<String> after) {
        return of(before, after, BUDGET);
    }

    /** 예산 {@code budget} 걸음 안의 비교(테스트가 작은 예산을 준다). */
    static LineDiff of(List<String> before, List<String> after, long budget) {
        int[] a = new int[before.size()];
        int[] b = new int[after.size()];
        int distinctBefore = intern(before, after, a, b);
        Solver solver = new Solver(before, after, a, b, budget);
        if (!shares(b, distinctBefore)) {
            // 대각선이 없다 — 최소 편집은 통째 교체뿐이다
            solver.replace(0, a.length, 0, b.length);
            return new LineDiff(solver.lines, false);
        }
        solver.solve(0, a.length, 0, b.length);
        return new LineDiff(solver.lines, solver.approximate);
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
    // 줄마다 번호를 붙인다. 이전의 번호는 0 부터 차례로라 돌려준 수보다 작으면 이전에도 있는 줄이다
    private static int intern(List<String> before, List<String> after, int[] a, int[] b) {
        Map<String, Integer> ids = new HashMap<>();
        for (int i = 0; i < a.length; i++) {
            a[i] = ids.computeIfAbsent(before.get(i), key -> ids.size());
        }
        int distinctBefore = ids.size();
        for (int i = 0; i < b.length; i++) {
            b[i] = ids.computeIfAbsent(after.get(i), key -> ids.size());
        }
        return distinctBefore;
    }

    private static boolean shares(int[] b, int distinctBefore) {
        for (int id : b) {
            if (id < distinctBefore) {
                return true;
            }
        }
        return false;
    }

    /** 가운데 뱀으로 나눠 푸는 한 번의 비교. 이 비교 안에서만 쓰는 가변 상태다. */
    private static final class Solver {
        private final List<String> before;
        private final List<String> after;
        private final int[] a;
        private final int[] b;
        private final List<Line> lines = new ArrayList<>();
        private long budget;
        private boolean approximate;

        Solver(List<String> before, List<String> after, int[] a, int[] b, long budget) {
            this.before = before;
            this.after = after;
            this.a = a;
            this.b = b;
            this.budget = budget;
        }

        /** [aLo, aHi) × [bLo, bHi) 를 풀어 줄을 차례로 더한다. 편집 수가 매번 반 넘게 줄어 깊이는 log D 다. */
        void solve(int aLo, int aHi, int bLo, int bHi) {
            int prefix = 0;
            while (aLo + prefix < aHi && bLo + prefix < bHi && a[aLo + prefix] == b[bLo + prefix]) {
                prefix++;
            }
            for (int i = 0; i < prefix; i++) {
                same(aLo + i, bLo + i);
            }
            aLo += prefix;
            bLo += prefix;
            int suffix = 0;
            while (aLo < aHi - suffix && bLo < bHi - suffix && a[aHi - 1 - suffix] == b[bHi - 1 - suffix]) {
                suffix++;
            }
            middle(aLo, aHi - suffix, bLo, bHi - suffix);
            for (int i = suffix; i > 0; i--) {
                same(aHi - i, bHi - i);
            }
        }

        // 앞뒤가 다른 구간. 한쪽이 비면 나머지가 모두 더하거나 뺀 줄이다
        private void middle(int aLo, int aHi, int bLo, int bHi) {
            if (aLo == aHi || bLo == bHi) {
                replace(aLo, aHi, bLo, bHi);
                return;
            }
            Optional<int[]> snake = snake(aLo, aHi, bLo, bHi);
            if (snake.isEmpty()) {
                approximate = true;
                replace(aLo, aHi, bLo, bHi);
                return;
            }
            int[] at = snake.get();
            solve(aLo, at[0], bLo, at[1]);
            for (int x = at[0], y = at[1]; x < at[2]; x++, y++) {
                same(x, y);
            }
            solve(at[2], aHi, at[3], bHi);
        }

        /**
         * 가운데 뱀 {x, y, u, v}: 최소 편집 경로의 가운데에서 (x, y) → (u, v) 로 같은 줄을 따라가는 구간. 앞에서 · 뒤에서 동시에 넓혀 가다 만나는
         * 곳이다. 예산을 다 쓰면 empty.
         */
        private Optional<int[]> snake(int aLo, int aHi, int bLo, int bHi) {
            int n = aHi - aLo;
            int m = bHi - bLo;
            int delta = n - m;
            boolean odd = (delta & 1) != 0;
            int max = (n + m + 1) / 2;
            int offset = max + 1;
            int[] forward = new int[2 * max + 3];
            int[] backward = new int[2 * max + 3];
            for (int d = 0; d <= max; d++) {
                for (int k = -d; k <= d; k += 2) {
                    int x = k == -d || (k != d && forward[offset + k - 1] < forward[offset + k + 1])
                            ? forward[offset + k + 1]
                            : forward[offset + k - 1] + 1;
                    int y = x - k;
                    int startX = x;
                    int startY = y;
                    while (x < n && y < m && a[aLo + x] == b[bLo + y]) {
                        x++;
                        y++;
                    }
                    budget -= x - startX + 1;
                    forward[offset + k] = x;
                    int c = delta - k;
                    if (odd && c >= -(d - 1) && c <= d - 1 && x + backward[offset + c] >= n) {
                        return Optional.of(new int[] {aLo + startX, bLo + startY, aLo + x, bLo + y});
                    }
                }
                for (int c = -d; c <= d; c += 2) {
                    int x = c == -d || (c != d && backward[offset + c - 1] < backward[offset + c + 1])
                            ? backward[offset + c + 1]
                            : backward[offset + c - 1] + 1;
                    int y = x - c;
                    int startX = x;
                    int startY = y;
                    while (x < n && y < m && a[aHi - 1 - x] == b[bHi - 1 - y]) {
                        x++;
                        y++;
                    }
                    budget -= x - startX + 1;
                    backward[offset + c] = x;
                    int k = delta - c;
                    if (!odd && k >= -d && k <= d && x + forward[offset + k] >= n) {
                        return Optional.of(new int[] {aHi - x, bHi - y, aHi - startX, bHi - startY});
                    }
                }
                if (budget <= 0) {
                    return Optional.empty();
                }
            }
            throw new IllegalStateException("가운데 뱀을 찾지 못했다 — 알고리즘 오류");
        }

        private void replace(int aLo, int aHi, int bLo, int bHi) {
            for (int i = aLo; i < aHi; i++) {
                lines.add(new Line.Removed(i + 1, before.get(i)));
            }
            for (int j = bLo; j < bHi; j++) {
                lines.add(new Line.Added(j + 1, after.get(j)));
            }
        }

        private void same(int x, int y) {
            lines.add(new Line.Same(x + 1, y + 1, before.get(x)));
        }
    }
}
