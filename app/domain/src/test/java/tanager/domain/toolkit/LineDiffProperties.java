package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.Chars;
import net.jqwik.api.constraints.Size;
import net.jqwik.api.constraints.StringLength;
import tanager.domain.toolkit.LineDiff.Line;

/** 줄 비교의 불변식(#374): 결과로 양쪽을 다시 만들 수 있고, 바꾼 줄 수가 최소다(최장 공통 부분열). */
class LineDiffProperties {

    @Property
    @Label("비교 결과의 같은 줄 · 뺀 줄로 이전을, 같은 줄 · 더한 줄로 이후를 그대로 다시 만든다")
    void rebuildsBothSides(
            @ForAll @Size(max = 30) List<@StringLength(max = 1) @Chars({'a', 'b', 'c'}) String> before,
            @ForAll @Size(max = 30) List<@StringLength(max = 1) @Chars({'a', 'b', 'c'}) String> after) {
        // when
        LineDiff diff = LineDiff.of(before, after);

        // then
        assertThat(rebuildBefore(diff)).isEqualTo(before);
        assertThat(rebuildAfter(diff)).isEqualTo(after);
    }

    @Property
    @Label("더하고 뺀 줄 수의 합은 최소다 — 양쪽 길이 합에서 최장 공통 부분열의 두 배를 뺀 값")
    void minimal(
            @ForAll @Size(max = 25) List<@StringLength(max = 1) @Chars({'a', 'b', 'c'}) String> before,
            @ForAll @Size(max = 25) List<@StringLength(max = 1) @Chars({'a', 'b', 'c'}) String> after) {
        // when
        LineDiff diff = LineDiff.of(before, after);

        // then
        assertThat(diff.added() + diff.removed()).isEqualTo(before.size() + after.size() - 2 * lcs(before, after));
        assertThat(diff.added() - diff.removed()).isEqualTo(after.size() - before.size());
    }

    @Property
    @Label("나란히 보기의 줄은 양쪽 줄을 모두 한 번씩, 번호 순서대로 담는다")
    void rowsCoverBothSides(
            @ForAll @Size(max = 20) List<@StringLength(max = 1) @Chars({'a', 'b'}) String> before,
            @ForAll @Size(max = 20) List<@StringLength(max = 1) @Chars({'a', 'b'}) String> after) {
        // when
        List<LineDiff.Row> rows = LineDiff.of(before, after).rows();

        // then
        List<String> left = new ArrayList<>();
        List<String> right = new ArrayList<>();
        int lastLeft = 0;
        int lastRight = 0;
        for (LineDiff.Row row : rows) {
            if (row.before().isPresent()) {
                assertThat(row.before().get().number()).isEqualTo(lastLeft + 1);
                lastLeft++;
                left.add(row.before().get().text());
            }
            if (row.after().isPresent()) {
                assertThat(row.after().get().number()).isEqualTo(lastRight + 1);
                lastRight++;
                right.add(row.after().get().text());
            }
        }
        assertThat(left).isEqualTo(before);
        assertThat(right).isEqualTo(after);
    }

    static List<String> rebuildBefore(LineDiff diff) {
        List<String> lines = new ArrayList<>();
        for (Line line : diff.lines()) {
            switch (line) {
                case Line.Same same -> lines.add(same.text());
                case Line.Removed removed -> lines.add(removed.text());
                case Line.Added added -> {}
            }
        }
        return lines;
    }

    static List<String> rebuildAfter(LineDiff diff) {
        List<String> lines = new ArrayList<>();
        for (Line line : diff.lines()) {
            switch (line) {
                case Line.Same same -> lines.add(same.text());
                case Line.Removed removed -> {}
                case Line.Added added -> lines.add(added.text());
            }
        }
        return lines;
    }

    private static int lcs(List<String> a, List<String> b) {
        int[][] table = new int[a.size() + 1][b.size() + 1];
        for (int i = 1; i <= a.size(); i++) {
            for (int j = 1; j <= b.size(); j++) {
                table[i][j] = a.get(i - 1).equals(b.get(j - 1))
                        ? table[i - 1][j - 1] + 1
                        : Math.max(table[i - 1][j], table[i][j - 1]);
            }
        }
        return table[a.size()][b.size()];
    }
}
