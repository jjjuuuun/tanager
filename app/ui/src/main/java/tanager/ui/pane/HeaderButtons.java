package tanager.ui.pane;

import java.util.List;

/**
 * 창 머리줄에 보일 버튼(#273, ADR-0006 개정 공통 규칙 "창 머리줄 버튼"). 포커스 창과 마우스를 올린 창만 분할 · 줌을 보이고, 나머지 창은 ⋯ · × 만
 * 보여 좁은 창에서도 경로가 보이게 한다.
 */
final class HeaderButtons {
    /** 머리줄 오른쪽 버튼(왼쪽부터). */
    enum Button {
        SPLIT_RIGHT,
        SPLIT_DOWN,
        ZOOM,
        MORE,
        CLOSE
    }

    private static final List<Button> ALL = List.of(Button.values());
    private static final List<Button> QUIET = List.of(Button.MORE, Button.CLOSE);

    private HeaderButtons() {}

    /** 보일 버튼(왼쪽부터). */
    static List<Button> visible(boolean focused, boolean hovered) {
        return focused || hovered ? ALL : QUIET;
    }
}
