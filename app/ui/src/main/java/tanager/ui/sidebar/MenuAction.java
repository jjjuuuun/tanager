package tanager.ui.sidebar;

/** 사이드바 메뉴의 동작(#86 · #91 · #219). */
enum MenuAction {
    COPY_PATH,
    PIN,
    UNPIN,
    ALIAS,
    HIDE,
    UNHIDE,
    FORGET,
    TOGGLE_HIDDEN,
    EXPAND_ALL,
    COLLAPSE_ALL,
    /** 포커스 창 오른쪽에 그 폴더를 연다. 대화면 오른쪽에서 이어서 한다. */
    OPEN_RIGHT,
    /** 포커스 창 아래에 그 폴더를 연다. 대화면 아래에서 이어서 한다. */
    OPEN_DOWN,
    /** 고른 셸로 그 폴더를 연다(설정 자리). */
    OPEN_WITH,
    /** 환경의 기본 셸로 새 창(설정 자리 · 기본 경로). */
    NEW_PANE,
    /** 대화를 새 탭에서 이어서 한다(#219). 오른쪽 · 아래는 {@link #OPEN_RIGHT} · {@link #OPEN_DOWN} 과 같다. */
    OPEN_NEW_TAB,
    /** 대화의 요약을 클립보드에 넣는다(#219). */
    COPY_SUMMARY,
    /** 그 폴더에서 새 창을 열고 {@code claude --continue}(#219). */
    CONTINUE_HERE
}
