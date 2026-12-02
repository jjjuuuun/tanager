package tanager.ui.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 앱이 출력으로 켜고 끄는 키 전달 방식(#329): kitty 키보드 프로토콜 · ConPTY 의 win32-input-mode. */
class KeyProtocolTrackerTest {
    private final List<String> replies = new ArrayList<>();
    private final KeyProtocolTracker tracker = new KeyProtocolTracker(replies::add);

    private void output(String text) {
        text.chars().forEach(c -> tracker.accept((char) c));
    }

    private int flags() {
        return tracker.protocol().kittyFlags();
    }

    @Test
    @DisplayName("아무것도 켜지 않았으면 꺼져 있고, CSI ? u 에 지금 플래그 0 을 답한다")
    void offByDefault() {
        // when
        output("\u001b[?u");

        // then
        assertThat(flags()).isZero();
        assertThat(replies).containsExactly("\u001b[?0u");
    }

    @Test
    @DisplayName("CSI > 5 u 는 구현한 플래그(1 disambiguate)만 켜고, 물으면 켜진 것만 답한다")
    void onlyImplementedFlags() {
        // when
        output("\u001b[>5u\u001b[?u");

        // then
        assertThat(flags()).isEqualTo(1);
        assertThat(replies).containsExactly("\u001b[?1u");
    }

    @Test
    @DisplayName("push 는 쌓이고 CSI < u 는 하나, CSI < n u 는 n 개를 걷는다. 비면 0 이다")
    void stack() {
        output("\u001b[>1u\u001b[>0u\u001b[>1u");
        assertThat(flags()).isEqualTo(1);

        output("\u001b[<u");
        assertThat(flags()).isZero();

        output("\u001b[<1u");
        assertThat(flags()).isEqualTo(1);

        output("\u001b[<9u");
        assertThat(flags()).isZero();
    }

    @Test
    @DisplayName("CSI = flags ; mode u: 1 바꾸기 · 2 더하기 · 3 빼기")
    void setModes() {
        output("\u001b[=1u");
        assertThat(flags()).isEqualTo(1);
        output("\u001b[=1;3u");
        assertThat(flags()).isZero();
        output("\u001b[=5;2u");
        assertThat(flags()).isEqualTo(1);
        output("\u001b[=0;1u");
        assertThat(flags()).isZero();
    }

    @Test
    @DisplayName("주 화면과 대체 화면은 따로 쌓는다 — 대체 화면을 떠나면 주 화면의 플래그로 돌아온다")
    void alternateScreenHasItsOwnStack() {
        output("\u001b[?1049h\u001b[>1u");
        assertThat(flags()).isEqualTo(1);

        output("\u001b[?1049l");
        assertThat(flags()).isZero();

        output("\u001b[?1049h");
        assertThat(flags()).as("죽은 앱이 남긴 플래그를 다음 앱이 물려받지 않는다").isZero();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\u001b]7;file://host/home/user\u001b\\",
                "\u001b]7;file://host/home/user\u0007",
                "\u001b]9;9;\"C:\\work\"\u001b\\",
                "\u001bc",
                "\u001b[!p"
            })
    @DisplayName("앱이 끄지 않고 죽어도 셸 프롬프트(OSC 7 · 9;9) · RIS · DECSTR 에서 꺼진다")
    void promptAndResetTurnOff(String reset) {
        // given
        output("\u001b[>1u\u001b[>1u");

        // when
        output(reset);

        // then
        assertThat(flags()).isZero();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\u001b]0;제목\u0007",
                "\u001b]9;알림\u0007",
                "\u001b]7501;?\u0007",
                "\u001b]8;;http://x\u001b\\",
                "\u001b[0m",
                "\u001b[?25h"
            })
    @DisplayName("그 밖의 출력은 모드를 건드리지 않는다")
    void otherOutputKeeps(String other) {
        output("\u001b[>1u");
        output(other);
        assertThat(flags()).isEqualTo(1);
    }

    @Test
    @DisplayName("CSI u(커서 되돌리기) · 글자열(DCS) 안의 글자는 kitty 요청이 아니다")
    void notRequests() {
        output("\u001b[u\u001bPx[>1u\u001b\\");
        assertThat(flags()).isZero();
        assertThat(replies).isEmpty();
    }

    @Test
    @DisplayName("win32-input-mode 는 ConPTY 가 CSI ? 9001 h / l 로 켜고 끈다. 프롬프트 · 리셋으로는 꺼지지 않는다")
    void win32InputMode() {
        assertThat(tracker.protocol().win32Input()).isFalse();

        output("\u001b[?1004h\u001b[?9001h");
        output("\u001b]7;file://h/\u0007\u001bc");
        assertThat(tracker.protocol().win32Input()).isTrue();

        output("\u001b[?9001l");
        assertThat(tracker.protocol().win32Input()).isFalse();
    }

    @Test
    @DisplayName("끝없이 쌓거나 긴 시퀀스를 보내도 버틴다 — 마지막 플래그만 맞으면 된다")
    void bounded() {
        output("\u001b[>1u".repeat(1000));
        output("\u001b[" + "1;".repeat(5000) + "m");
        assertThat(flags()).isEqualTo(1);
        output("\u001b[>0u\u001b[>99999999999u\u001b[<99999999999u");
        assertThat(flags()).isZero();
    }
}
