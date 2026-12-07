package tanager.domain.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Claude Code 가 탭 제목 앞에 붙이는 상태 표시(#375). Claude Code 2.1.336 에서 확인: 일하는 동안 ◐ · ◑ 가 번갈아, 쉬거나 입력을 기다리면 ✳
 * (ASCII 터미널은 {@code >} · {@code *}). 이전 판은 일하는 동안 점자 스피너를 썼다.
 */
class ClaudeMarkTest {

    static Stream<Arguments> titles() {
        return Stream.of(
                Arguments.of("◐ 작업 정리", ClaudeMark.WORKING),
                Arguments.of("◑ 작업 정리", ClaudeMark.WORKING),
                Arguments.of("⠂ 작업 정리", ClaudeMark.WORKING),
                Arguments.of("⠐ Claude Code", ClaudeMark.WORKING),
                Arguments.of("> 작업 정리", ClaudeMark.WORKING),
                Arguments.of("✳ 작업 정리", ClaudeMark.RESTING),
                Arguments.of("✳️ 작업 정리", ClaudeMark.RESTING),
                Arguments.of("✳", ClaudeMark.RESTING),
                Arguments.of("* 작업 정리", ClaudeMark.RESTING),
                Arguments.of("Claude Code", ClaudeMark.NONE),
                Arguments.of("", ClaudeMark.NONE),
                Arguments.of("user@host: ~/work", ClaudeMark.NONE),
                Arguments.of("*scratch*", ClaudeMark.NONE),
                Arguments.of(">_ prompt", ClaudeMark.NONE),
                Arguments.of("◐작업", ClaudeMark.NONE),
                Arguments.of(" ✳ 작업", ClaudeMark.NONE));
    }

    @ParameterizedTest(name = "\"{0}\" → {1}")
    @MethodSource("titles")
    void classifies(String title, ClaudeMark expected) {
        assertThat(ClaudeMark.of(title)).isEqualTo(expected);
    }
}
