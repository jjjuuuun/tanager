package tanager.ui.keys;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** prefix 열의 탭 키(#181, SDD §8.2): c 새 탭 · n 다음 · p 이전 · 1…9 번호 · 0 열 번째. */
class PrefixTableTest {

    static Stream<Arguments> tabs() {
        return Stream.of(
                Arguments.of('c', new TabAction.New()),
                Arguments.of('n', new TabAction.Next()),
                Arguments.of('p', new TabAction.Previous()),
                Arguments.of('1', new TabAction.Select(1)),
                Arguments.of('9', new TabAction.Select(9)),
                Arguments.of('0', new TabAction.Select(10)));
    }

    @ParameterizedTest(name = "[{index}] {0} → {1}")
    @MethodSource("tabs")
    @DisplayName("prefix 다음 글자로 탭 동작을 고른다")
    void tabKeys(char typed, TabAction expected) {
        assertThat(PrefixTable.typed(typed)).contains(expected);
    }
}
