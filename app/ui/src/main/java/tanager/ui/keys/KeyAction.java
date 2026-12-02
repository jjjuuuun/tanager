package tanager.ui.keys;

/** 키에 묶을 수 있는 동작 하나(SDD §8.2). 설정 파일에서는 {@link ActionIds} 의 문자열 id 로 부른다(FR-CFG-01). */
public sealed interface KeyAction
        permits LayoutAction,
                TabAction,
                KeyAction.ToggleSidebar,
                KeyAction.SearchTree,
                KeyAction.ToggleToolkit,
                KeyAction.ToggleArtifacts,
                KeyAction.ToggleToolData,
                KeyAction.OpenSettings,
                KeyAction.ChooseShell,
                KeyAction.OpenSettingsFile,
                KeyAction.OpenFolder,
                KeyAction.FontBigger,
                KeyAction.FontSmaller,
                KeyAction.FontReset,
                KeyAction.CommandPalette,
                KeyAction.ToggleStatusBar,
                KeyAction.PaneToNewTab {

    /** 사이드바 보이기 · 숨기기(FR-UI-04). */
    record ToggleSidebar() implements KeyAction {}

    /** 사이드바를 보이고 트리 검색 칸으로 간다. */
    record SearchTree() implements KeyAction {}

    /** 도구함 패널 보이기 · 숨기기(FR-UI-04, #217). */
    record ToggleToolkit() implements KeyAction {}

    /** 산출물 화면 보이기 · 숨기기(FR-TK-12, #330). 기본 키가 없다. */
    record ToggleArtifacts() implements KeyAction {}

    /** Claude 데이터 화면 보이기 · 숨기기(FR-TK-13, #330). 기본 키가 없다. */
    record ToggleToolData() implements KeyAction {}

    /** 설정 창을 연다 — 이미 열려 있으면 앞으로(#274). id 는 그대로 {@code settings.open} 이다. */
    record OpenSettings() implements KeyAction {}

    /** 셸을 골라 새 탭 · 분할로 열거나 포커스 창의 셸을 바꾸는 메뉴를 연다(#270). */
    record ChooseShell() implements KeyAction {}

    /** 설정 파일(config.json)을 OS 기본 편집기로 연다(#273). 기본 키가 없다. */
    record OpenSettingsFile() implements KeyAction {}

    /** 폴더에서 열기(#273): 가운데 찾기 상자로 가서 고른 폴더를 연다. */
    record OpenFolder() implements KeyAction {}

    /** 터미널 글자 1pt 크게(임시 배율, #273). */
    record FontBigger() implements KeyAction {}

    /** 터미널 글자 1pt 작게(임시 배율, #273). */
    record FontSmaller() implements KeyAction {}

    /** 터미널 글자 원래 크기(설정 값, #273). */
    record FontReset() implements KeyAction {}

    /** 명령 팔레트(#275): 가운데 찾기 상자를 {@code >} 로 연다. */
    record CommandPalette() implements KeyAction {}

    /** 상태줄 보이기 · 숨기기(#273). 기본 키가 없다. */
    record ToggleStatusBar() implements KeyAction {}

    /** 포커스 창을 맨 뒤의 새 탭으로(#332). 탭의 유일한 창이면 옮기지 않고 알린다. 기본 키가 없다. */
    record PaneToNewTab() implements KeyAction {}
}
