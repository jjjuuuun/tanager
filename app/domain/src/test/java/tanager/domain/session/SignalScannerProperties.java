package tanager.domain.session;

import static org.assertj.core.api.Assertions.assertThat;
import static tanager.domain.session.OscFixtures.*;

import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Label;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

class SignalScannerProperties {

    @Property
    @Label("제어 문자가 섞인 임의 바이트열은 어떻게 나눠도 같은 신호를 내고 예외가 없다")
    void arbitraryBytesSplitInvariant(@ForAll("noisyStreams") byte[] bytes, @ForAll("cuts") List<Integer> cuts) {
        List<TerminalSignal> whole = SignalScannerTest.scanOnce(bytes);
        assertThat(SignalScannerTest.scanAll(splitAt(bytes, cuts))).isEqualTo(whole);
        assertThat(SignalScannerTest.scanAll(byteByByte(bytes))).isEqualTo(whole);
    }

    @Property
    @Label("만들어 낸 제목은 종료자 · 나누는 위치와 상관없이 그대로 복원된다")
    void generatedTitleRoundTrip(
            @ForAll("titles") String text,
            @ForAll boolean bel,
            @ForAll boolean two,
            @ForAll("cuts") List<Integer> cuts) {
        String body = (two ? "2;" : "0;") + text;
        byte[] bytes = concat(utf8("noise"), bel ? oscBel(body) : oscSt(body), utf8("tail"));

        assertThat(SignalScannerTest.scanAll(splitAt(bytes, cuts))).containsExactly(new TerminalSignal.Title(text));
    }

    @Provide
    Arbitrary<List<Integer>> cuts() {
        return Arbitraries.integers().between(0, 300).list().ofMaxSize(12);
    }

    @Provide
    Arbitrary<String> titles() {
        return Arbitraries.strings()
                .withCharRange('a', 'z')
                .withChars('가', '힣', ' ', '✳', '◐', '◑', '*', '>', ';')
                .ofMaxLength(40);
    }

    @Provide
    Arbitrary<byte[]> noisyStreams() {
        Arbitrary<byte[]> piece = Arbitraries.oneOf(
                Arbitraries.of(
                        utf8("\u001b]0;"),
                        utf8("\u001b]2;"),
                        utf8("\u001b]7;file://h/"),
                        utf8("\u001b]9;9;"),
                        utf8("\u001b_G"),
                        utf8("\u001bP"),
                        utf8("\u001b\\"),
                        utf8("\u001b["),
                        utf8("✳ 한글"),
                        new byte[] {BEL},
                        new byte[] {ESC},
                        new byte[] {0x18},
                        new byte[] {0x1A}),
                Arbitraries.bytes().array(byte[].class).ofMaxSize(6));
        return piece.list().ofMaxSize(30).map(parts -> concat(parts.toArray(new byte[0][])));
    }
}
