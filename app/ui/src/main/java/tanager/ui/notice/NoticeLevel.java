package tanager.ui.notice;

/** 알림의 단계(#391). 카드 줄과 레일 아이콘의 모양을 가른다 — 주의는 ⚠, 정보는 ⓘ. */
public enum NoticeLevel {
    /** 알아 두면 좋은 일(파일 대신 폴더를 열었다 등). */
    INFO,
    /** 사용자가 살펴야 할 일(저장 실패 · 파일 복구 · 설정 오류 등). */
    WARNING
}
