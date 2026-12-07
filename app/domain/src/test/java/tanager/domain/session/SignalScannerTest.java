package tanager.domain.session;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.domain.session.OscFixtures.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 터미널 출력에서 제목(OSC 0 · 2)과 벨을 뽑는 스트리밍 스캐너(#375). */
class SignalScannerTest {
    private static final TerminalSignal BELL = new TerminalSignal.Bell();

    private static TerminalSignal title(String text) {
        return new TerminalSignal.Title(text);
    }

    static List<TerminalSignal> scanOnce(byte[] bytes) {
        return SignalScanner.initial().feed(bytes).signals();
    }

    static List<TerminalSignal> scanAll(List<byte[]> chunks) {
        SignalScanner scanner = SignalScanner.initial();
        List<TerminalSignal> signals = new ArrayList<>();
        for (byte[] chunk : chunks) {
            SignalScanner.Scan scan = scanner.feed(chunk);
            signals.addAll(scan.signals());
            scanner = scan.next();
        }
        return signals;
    }

    static Stream<Arguments> table() {
        return Stream.of(
                Arguments.of("글자만 있는 출력", utf8("hello 한글\r\n"), List.of()),
                Arguments.of("홀로 온 BEL 은 벨", utf8("done\u0007"), List.of(BELL)),
                Arguments.of("OSC 0 제목(BEL 종료)", oscBel("0;✳ 작업 정리"), List.of(title("✳ 작업 정리"))),
                Arguments.of("OSC 2 제목(ST 종료)", oscSt("2;◐ 작업 정리"), List.of(title("◐ 작업 정리"))),
                Arguments.of("빈 제목", oscBel("0;"), List.of(title(""))),
                Arguments.of("OSC 1(아이콘 이름)은 제목이 아니다", oscBel("1;icon"), List.of()),
                Arguments.of("OSC 7 cwd 의 BEL 종료자는 벨이 아니다", oscBel("7;file://h/home"), List.of()),
                Arguments.of("OSC 9;9 cwd 의 BEL 종료자는 벨이 아니다", oscBel("9;9;\"C:\\work\""), List.of()),
                Arguments.of(
                        "OSC 8 링크 · OSC 7501 질의는 무시한다",
                        concat(oscBel("8;id=a;https://x"), oscBel("7501;?")),
                        List.of()),
                Arguments.of(
                        "OSC 10 같은 두 자리 번호는 제목이 아니다",
                        concat(oscBel("10;?"), oscBel("21;x"), oscBel("02;x")),
                        List.of()),
                Arguments.of(
                        "APC(ESC _) 안의 BEL 은 벨이 아니다 — ST 까지 건너뛴다",
                        concat(utf8("\u001b_Ga=q\u0007x"), utf8("\u001b\\"), utf8("\u0007")),
                        List.of(BELL)),
                Arguments.of(
                        "DCS(ESC P) 안의 BEL 은 벨이 아니다", concat(utf8("\u001bPtmux;\u0007"), utf8("\u001b\\")), List.of()),
                Arguments.of(
                        "CAN 은 진행 중인 제목을 취소한다",
                        concat(utf8("\u001b]0;반쯤"), new byte[] {0x18}, utf8("\u0007")),
                        List.of(BELL)),
                Arguments.of(
                        "OSC 안의 ESC 뒤 다른 글자는 OSC 를 취소하고 새 시퀀스를 시작한다",
                        concat(utf8("\u001b]0;잘림\u001b]2;새 제목"), utf8("\u0007")),
                        List.of(title("새 제목"))),
                Arguments.of("CSI 시퀀스 뒤의 BEL 은 벨", utf8("\u001b[31mred\u001b[0m\u0007"), List.of(BELL)),
                Arguments.of("ESC 바로 뒤의 BEL 은 이스케이프를 끝낼 뿐 벨이 아니다", utf8("\u001b\u0007x\u0007"), List.of(BELL)),
                Arguments.of("ESC ESC ] 는 두 번째 ESC 부터 OSC 다", utf8("\u001b\u001b]0;✳ a\u0007"), List.of(title("✳ a"))),
                Arguments.of(
                        "제목 · 벨 · 제목이 순서대로",
                        concat(oscBel("0;◐ a"), utf8("x\u0007y"), oscSt("0;✳ a")),
                        List.of(title("◐ a"), BELL, title("✳ a"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("table")
    @DisplayName("한 번에 먹여도 · 바이트 하나씩 먹여도 같은 신호를 낸다")
    void signals(String name, byte[] bytes, List<TerminalSignal> expected) {
        assertThat(scanOnce(bytes)).as("한 번에").isEqualTo(expected);
        assertThat(scanAll(byteByByte(bytes))).as("바이트 하나씩").isEqualTo(expected);
    }

    @Test
    @DisplayName("한글 제목이 UTF-8 글자 가운데에서 나뉘어 와도 이어 붙인다")
    void titleSplitInsideMultibyteCharacter() {
        // given
        byte[] bytes = oscBel("0;✳ 한글");
        int middle = bytes.length - 3;

        // when
        List<TerminalSignal> signals =
                scanAll(List.of(Arrays.copyOf(bytes, middle), Arrays.copyOfRange(bytes, middle, bytes.length)));

        // then
        assertThat(signals).containsExactly(title("✳ 한글"));
    }

    @Test
    @DisplayName("너무 긴 제목은 버리고, 그 종료자 BEL 도 벨이 아니다")
    void oversizedTitleIsDropped() {
        // given
        byte[] bytes = concat(oscBel("0;" + "a".repeat(SignalScanner.MAX_TITLE + 1)), oscBel("0;짧음"));

        // when · then
        assertThat(scanOnce(bytes)).containsExactly(title("짧음"));
    }

    @Test
    @DisplayName("ESC 와 BEL 이 없는 조각은 신호가 없고 진행 중인 시퀀스도 없다")
    void plainChunkKeepsInitialScanner() {
        // when
        SignalScanner.Scan scan = SignalScanner.initial().feed(utf8("plain text"));

        // then
        assertThat(scan.signals()).isEmpty();
        assertThat(scan.next()).isSameAs(SignalScanner.initial());
    }

    @Test
    @DisplayName("받은 배열을 바꾸지 않는다")
    void feedDoesNotModifyChunk() {
        // given
        byte[] bytes = concat(oscBel("0;✳ a"), utf8("\u0007"));
        byte[] copy = bytes.clone();

        // when
        scanOnce(bytes);

        // then
        assertThat(bytes).isEqualTo(copy);
    }
}
