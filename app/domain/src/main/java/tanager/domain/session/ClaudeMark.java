package tanager.domain.session;

import java.util.Objects;

/**
 * Claude Code 가 터미널 탭 제목 앞에 붙이는 상태 표시(#375). Claude Code 는 OSC 7501(프로그램 상태)을 모르는 터미널에서 제목 맨 앞에 표시 하나와
 * 공백을 붙인다 — 일하는 동안 ◐ · ◑ 가 번갈아 돌고, 쉬거나 사용자를 기다리면(일을 마침 · 권한 확인) ✳ 로 멈춘다. ASCII 만 쓰는 터미널에서는 {@code >} ·
 * {@code *} 다(2.1.336 에서 확인, 문서 terminal-config "See session status in your terminal"). 이전 판은 일하는 동안 점자 스피너를 썼다.
 */
public enum ClaudeMark {
    /** Claude 가 일하는 중이다. */
    WORKING,
    /** Claude 가 쉬거나 입력을 기다린다. */
    RESTING,
    /** Claude 표시가 없는 제목이다. */
    NONE;

    private static final int RESTING_STAR = 0x2733;
    private static final int HALF_CIRCLE_LEFT = 0x25D0;
    private static final int HALF_CIRCLE_RIGHT = 0x25D1;
    private static final int BRAILLE_FIRST = 0x2800;
    private static final int BRAILLE_LAST = 0x28FF;
    private static final int VARIATION_SELECTOR_16 = 0xFE0F;

    /** {@code title} 맨 앞의 표시. 표시 뒤에는 공백이 오거나 제목이 끝나야 한다 — {@code *scratch*} 같은 제목을 Claude 로 보지 않게. */
    public static ClaudeMark of(String title) {
        Objects.requireNonNull(title, "title");
        if (title.isEmpty()) {
            return NONE;
        }
        int mark = title.codePointAt(0);
        int after = Character.charCount(mark);
        if (after < title.length() && title.codePointAt(after) == VARIATION_SELECTOR_16) {
            after += Character.charCount(VARIATION_SELECTOR_16);
        }
        if (after < title.length() && title.charAt(after) != ' ') {
            return NONE;
        }
        if (mark == RESTING_STAR || mark == '*') {
            return RESTING;
        }
        if (mark == HALF_CIRCLE_LEFT
                || mark == HALF_CIRCLE_RIGHT
                || mark == '>'
                || (mark >= BRAILLE_FIRST && mark <= BRAILLE_LAST)) {
            return WORKING;
        }
        return NONE;
    }
}
