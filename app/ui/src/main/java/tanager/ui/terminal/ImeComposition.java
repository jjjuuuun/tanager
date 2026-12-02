package tanager.ui.terminal;

import com.jediterm.terminal.util.CharUtils;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.InputMethodEvent;
import java.text.AttributedCharacterIterator;
import java.text.CharacterIterator;

/**
 * IME 로 조합 중인(아직 확정되지 않은) 글자. 확정하면 놓일 칸과 기준선에 그대로 그린다(#320). 칸 배치는 JediTerm 이 확정 글자를 그리는 식과
 * 같다.
 *
 * @param text 조합 중인 글자. 없으면 빈 문자열
 */
record ImeComposition(String text) {
    static final ImeComposition NONE = new ImeComposition("");

    // 확정 글자의 밑줄 자리(기준선 아래 3px)에 점선을 긋는다
    private static final int UNDERLINE_OFFSET = 3;

    /** 확정된 앞부분({@code getCommittedCharacterCount})을 뺀 나머지. 제어 문자는 버린다. */
    static ImeComposition of(InputMethodEvent event) {
        AttributedCharacterIterator text = event.getText();
        if (text == null) {
            return NONE;
        }
        StringBuilder composing = new StringBuilder();
        int index = 0;
        for (char c = text.first(); c != CharacterIterator.DONE; c = text.next()) {
            if (index++ >= event.getCommittedCharacterCount() && !Character.isISOControl(c)) {
                composing.append(c);
            }
        }
        return composing.isEmpty() ? NONE : new ImeComposition(composing.toString());
    }

    boolean isEmpty() {
        return text.isEmpty();
    }

    /** 차지하는 칸 수(한글은 글자마다 2칸). */
    int columns() {
        return text.codePoints().map(ImeComposition::columns).sum();
    }

    private static int columns(int codePoint) {
        return CharUtils.isDoubleWidthCharacter(codePoint, false) ? 2 : 1;
    }

    /**
     * 글꼴 · 글자색을 정한 {@code g} 로 글자와 점선 밑줄을 그린다.
     *
     * @param left 첫 칸의 왼쪽 변
     * @param top 그 줄 칸의 위쪽 변
     * @param cell 칸 크기
     * @param spaceBelow 줄 간격 중 글자 아래 몫
     */
    void paint(Graphics2D g, int left, int top, Dimension cell, int spaceBelow) {
        FontMetrics metrics = g.getFontMetrics();
        int baseline = top + cell.height - spaceBelow - metrics.getDescent();
        int x = left;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            String shown = Character.toString(codePoint);
            int width = columns(codePoint) * cell.width;
            // 두 칸 글자는 확정 글자처럼 두 칸의 가운데에 놓는다
            int indent = width > cell.width ? Math.max(0, width - metrics.stringWidth(shown)) / 2 : 0;
            g.drawString(shown, x + indent, baseline);
            x += width;
            i += shown.length();
        }
        int underline = Math.min(baseline + UNDERLINE_OFFSET, top + cell.height - 1);
        for (int dot = left; dot < x; dot += 2) {
            g.fillRect(dot, underline, 1, 1);
        }
    }
}
