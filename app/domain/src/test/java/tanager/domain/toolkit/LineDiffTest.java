package tanager.domain.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.LineDiff.Kind;
import tanager.domain.toolkit.LineDiff.Line;
import tanager.domain.toolkit.LineDiff.Numbered;
import tanager.domain.toolkit.LineDiff.Row;

/** 줄 단위 비교(#374). */
class LineDiffTest {

    @Test
    @DisplayName("같은 내용이면 더하고 뺀 줄이 없고 모든 줄이 양쪽 번호와 함께 같은 줄이다")
    void identical() {
        // given / when
        LineDiff diff = LineDiff.of(List.of("a", "b"), List.of("a", "b"));

        // then
        assertThat(diff.added()).isZero();
        assertThat(diff.removed()).isZero();
        assertThat(diff.lines()).containsExactly(new Line.Same(1, 1, "a"), new Line.Same(2, 2, "b"));
    }

    @Test
    @DisplayName("이전이 비었으면 모두 더한 줄이다")
    void created() {
        // given / when
        LineDiff diff = LineDiff.of(List.of(), List.of("x", "y", "z"));

        // then
        assertThat(diff.added()).isEqualTo(3);
        assertThat(diff.removed()).isZero();
        assertThat(diff.lines())
                .containsExactly(new Line.Added(1, "x"), new Line.Added(2, "y"), new Line.Added(3, "z"));
    }

    @Test
    @DisplayName("가운데 한 줄을 고치면 +1 −1 이고, 나란히 보기에서 한 줄로 짝지어진다")
    void changedLine() {
        // given / when
        LineDiff diff = LineDiff.of(List.of("a", "b", "c"), List.of("a", "B", "c"));

        // then
        assertThat(diff.added()).isEqualTo(1);
        assertThat(diff.removed()).isEqualTo(1);
        assertThat(diff.rows())
                .containsExactly(
                        new Row(Optional.of(new Numbered(1, "a")), Optional.of(new Numbered(1, "a")), Kind.SAME),
                        new Row(Optional.of(new Numbered(2, "b")), Optional.of(new Numbered(2, "B")), Kind.CHANGED),
                        new Row(Optional.of(new Numbered(3, "c")), Optional.of(new Numbered(3, "c")), Kind.SAME));
    }

    @Test
    @DisplayName("줄을 끼워 넣으면 그 줄만 더해지고 나란히 보기의 왼쪽은 빈칸이다")
    void insertedLine() {
        // given / when
        LineDiff diff = LineDiff.of(List.of("a", "c"), List.of("a", "b", "c"));

        // then
        assertThat(diff.added()).isEqualTo(1);
        assertThat(diff.removed()).isZero();
        assertThat(diff.rows().get(1))
                .isEqualTo(new Row(Optional.empty(), Optional.of(new Numbered(2, "b")), Kind.ADDED));
        assertThat(diff.rows().get(2))
                .isEqualTo(new Row(Optional.of(new Numbered(2, "c")), Optional.of(new Numbered(3, "c")), Kind.SAME));
    }

    @Test
    @DisplayName("뺀 줄이 더한 줄보다 많으면 남는 뺀 줄은 오른쪽이 빈칸이다")
    void moreRemovedThanAdded() {
        // given / when
        LineDiff diff = LineDiff.of(List.of("a", "b", "c", "d"), List.of("a", "X", "d"));

        // then
        assertThat(diff.added()).isEqualTo(1);
        assertThat(diff.removed()).isEqualTo(2);
        assertThat(diff.rows()).extracting(Row::kind).containsExactly(Kind.SAME, Kind.CHANGED, Kind.REMOVED, Kind.SAME);
    }

    @Test
    @DisplayName("바뀐 곳이 상한보다 많아도 결과는 맞다 — 가운데를 통째로 바꾼 것으로 보인다")
    void manyEditsFallBack() {
        // given
        List<String> before = new ArrayList<>();
        List<String> after = new ArrayList<>();
        before.add("head");
        after.add("head");
        for (int i = 0; i < LineDiff.MAX_EDITS + 10; i++) {
            before.add("old " + i);
            after.add("new " + i);
        }
        before.add("tail");
        after.add("tail");

        // when
        LineDiff diff = LineDiff.of(before, after);

        // then
        assertThat(diff.added()).isEqualTo(LineDiff.MAX_EDITS + 10);
        assertThat(diff.removed()).isEqualTo(LineDiff.MAX_EDITS + 10);
        assertThat(LineDiffProperties.rebuildBefore(diff)).isEqualTo(before);
        assertThat(LineDiffProperties.rebuildAfter(diff)).isEqualTo(after);
        assertThat(diff.lines().getFirst()).isEqualTo(new Line.Same(1, 1, "head"));
        assertThat(diff.lines().getLast()).isEqualTo(new Line.Same(before.size(), after.size(), "tail"));
    }

    @Test
    @DisplayName("줄 목록은 복사해 담는다")
    void copiesLines() {
        // given
        List<Line> lines = new ArrayList<>(List.of(new Line.Added(1, "x")));

        // when
        LineDiff diff = new LineDiff(lines);
        lines.clear();

        // then
        assertThat(diff.lines()).hasSize(1);
    }
}
