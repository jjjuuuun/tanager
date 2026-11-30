package tanager.ui.toolkit;

/**
 * 상세의 동작 버튼 모양(ADR-0006 개정 #203). 늘 한 줄이고 폭만 보고 고른다.
 *
 * <ul>
 *   <li>{@link #COMPACT} — 240 미만: {@code [입력]} + 아이콘 버튼 2개
 *   <li>{@link #ICONS} — 기본: {@code [/이름 입력]} + 아이콘 버튼 2개(파일 열기 · 경로 복사)
 *   <li>{@link #TEXT} — 360 이상: 글자 버튼 셋({@code 터미널에 /이름 입력} · {@code 파일 열기} · {@code 경로 복사})
 * </ul>
 */
public enum ActionLayout {
    COMPACT,
    ICONS,
    TEXT;

    /** 이 폭부터 글자 버튼 · 설명을 보인다. */
    static final int WIDE = 360;

    /** 이 폭 미만이면 입력 버튼을 줄인다. */
    static final int NARROW = 240;

    public static ActionLayout of(int panelWidth) {
        if (panelWidth >= WIDE) {
            return TEXT;
        }
        return panelWidth < NARROW ? COMPACT : ICONS;
    }

    /** 항목 설명을 이름 옆에 보일 만큼 넓은가. */
    public static boolean showsDescription(int panelWidth) {
        return panelWidth >= WIDE;
    }
}
