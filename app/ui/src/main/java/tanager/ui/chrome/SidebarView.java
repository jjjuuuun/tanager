package tanager.ui.chrome;

/** 왼쪽 사이드바에 보이는 화면(#287 · #330). 선언 순서가 레일 순서다. */
public enum SidebarView {
    /** 작업 폴더 트리(Ctrl+Shift+E). */
    FOLDERS,
    /** 도구함(Ctrl+Shift+K). */
    TOOLKIT,
    /** 고른 폴더에서 AI 도구가 만든 것(FR-TK-12). */
    ARTIFACTS,
    /** AI 도구가 홈에 쌓아 둔 데이터의 크기(FR-TK-13). */
    DATA
}
