package tanager.ui.trace;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.font.TextHitInfo;
import java.text.AttributedString;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 입력 진단(#323): 포커스 · 창 · IME 상태 변화만 남기고 입력한 글자는 절대 남기지 않는다. */
class InputTraceTest {
    private static final InputTrace.ImeState HANGUL = new InputTrace.ImeState(Optional.of(true), "ko_KR");
    private static final InputTrace.ImeState ENGLISH = new InputTrace.ImeState(Optional.of(false), "ko_KR");

    private final List<String> lines = new ArrayList<>();
    private final Component terminal = new JPanel();
    private Optional<InputTrace.ImeState> ime = Optional.of(HANGUL);
    private final InputTrace trace =
            new InputTrace(InstantSource.fixed(Instant.EPOCH), () -> ime, line -> lines.add(line.substring(13)));

    private KeyEvent key(int id, int keyCode, char c) {
        return new KeyEvent(terminal, id, 0, 0, keyCode, c);
    }

    @Test
    @DisplayName("글자 키 · IME 조합 이벤트는 상태가 그대로면 한 줄도 남기지 않는다 — 글자도 글자 수도 없다")
    void typedTextLeavesNoTrace() {
        // given
        trace.poll();
        lines.clear();

        // when
        trace.event(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_S, 's'));
        trace.event(key(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, 's'));
        trace.event(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_S, 's'));
        trace.event(new InputMethodEvent(
                terminal,
                InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                new AttributedString("비밀").getIterator(),
                1,
                TextHitInfo.leading(0),
                TextHitInfo.leading(0)));

        // then
        assertThat(lines).isEmpty();
    }

    @Test
    @DisplayName("치는 동안 한/영 상태가 바뀌면 직전 이벤트의 종류와 함께 남긴다 — 어느 글자인지는 남기지 않는다")
    void stateChangeWithoutText() {
        // given
        trace.poll();
        lines.clear();

        // when
        ime = Optional.of(ENGLISH);
        trace.event(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_S, 's'));

        // then
        assertThat(lines).containsExactly("ime open=true locale=ko_KR -> open=false locale=ko_KR after=key");
    }

    @Test
    @DisplayName("이벤트 없이 바뀐 것도 주기 확인이 잡는다")
    void pollFindsSilentChange() {
        // given
        trace.poll();
        lines.clear();

        // when
        ime = Optional.of(ENGLISH);
        trace.poll();
        trace.poll();

        // then
        assertThat(lines).containsExactly("ime open=true locale=ko_KR -> open=false locale=ko_KR after=poll");
    }

    @Test
    @DisplayName("포커스가 나갔다 돌아온 뒤 상태가 나가기 전과 다르면 그 변화를 남긴다(캡처 뒤 붙여넣기)")
    void changeAcrossFocusLoss() {
        // given
        trace.poll();
        lines.clear();

        // when
        ime = Optional.empty();
        trace.event(new FocusEvent(terminal, FocusEvent.FOCUS_LOST, true));
        ime = Optional.of(ENGLISH);
        trace.event(new FocusEvent(terminal, FocusEvent.FOCUS_GAINED, true));

        // then
        assertThat(lines)
                .containsExactly(
                        "focus-lost JPanel opposite=- temporary=true cause=UNKNOWN",
                        "focus-gained JPanel opposite=- temporary=true cause=UNKNOWN",
                        "ime open=true locale=ko_KR -> open=false locale=ko_KR after=focus-gained");
    }

    @Test
    @DisplayName("포커스 줄에는 클래스 이름만 있고 컴포넌트의 글자는 없다")
    void focusLineHasNoContent() {
        // when
        trace.event(new FocusEvent(
                new JTextField("비밀 글자"),
                FocusEvent.FOCUS_GAINED,
                false,
                new JLabel("C:\\work"),
                FocusEvent.Cause.MOUSE_EVENT));

        // then
        assertThat(lines.getFirst())
                .isEqualTo("focus-gained JTextField opposite=JLabel temporary=false cause=MOUSE_EVENT");
    }

    @Test
    @DisplayName("한/영 전환 키를 누른 것은 남긴다 — 사용자가 직접 바꾼 것과 구별한다")
    void imeKeyIsLogged() {
        // given
        trace.poll();
        lines.clear();

        // when
        trace.event(new KeyEvent(
                terminal,
                KeyEvent.KEY_PRESSED,
                0,
                InputEvent.ALT_GRAPH_DOWN_MASK,
                KeyEvent.VK_KANA,
                KeyEvent.CHAR_UNDEFINED));

        // then
        assertThat(lines).containsExactly("ime-key code=" + KeyEvent.VK_KANA);
    }
}
