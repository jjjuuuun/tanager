package tanager.ui.status;

/**
 * 상태줄 한 줄 안의 자리(#290). 왼쪽 호스트 묶음(태그 뒤 CPU · 메모리 · 디스크)과 오른쪽 WSL 묶음(구분선 · 태그 · CPU · 메모리 · 디스크, #295)이다. 호스트 태그는
 * 자리가 아니다 — 호스트 항목이 하나라도 보이는 한 남는다. 좁을 때 숨기는 단위다({@link StatusFit}).
 */
enum Slot {
    CPU,
    MEMORY,
    DISK,
    /** WSL 묶음의 태그(배포판 이름 또는 읽지 못함 '—'). 앞의 구분선도 이 자리와 함께 보이고 숨는다. */
    WSL_TAG,
    /** WSL VM 안의 CPU(#295). 첫 표본에는 값이 없어 자리도 없다. */
    WSL_CPU,
    WSL_MEMORY,
    WSL_DISK
}
