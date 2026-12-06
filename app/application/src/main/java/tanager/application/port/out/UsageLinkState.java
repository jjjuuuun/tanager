package tanager.application.port.out;

/**
 * 한 환경의 사용률 연결 상태(FR-TK-11 개정, #390, ADR-0025). 화면은 이 값으로 "연결됨 / 연결 안 됨(이유)"를 보인다 — 하위 계층은 문장을 만들지
 * 않는다(#137).
 */
public enum UsageLinkState {
    /** 도구가 사용률을 남긴다 — 상태줄 스크립트에 한 줄이 있다. */
    CONNECTED,
    /** 아직 연결되지 않았고 자동으로 연결할 수 있다. */
    NOT_CONNECTED,
    /** 아직 연결되지 않았고 자동 연결이 꺼져 있다(설정 {@code toolkit.autoConnectUsage}). */
    OFF,
    /** 그 환경에 도구의 사용자 폴더가 없다 — 그 환경에서는 도구를 쓰지 않는다. 아무것도 만들지 않는다. */
    NO_USER_DIR,
    /** 설정 파일이 올바른 JSON 이 아니다 — 쓰지 않는다. */
    BROKEN_SETTINGS,
    /** 상태줄 명령이 스크립트 파일이 아니라 명령 한 줄이다 — 기존 값을 바꾸지 않고 안내만 한다. */
    INLINE_COMMAND,
    /** 상태줄 스크립트의 언어를 모르거나 입력을 읽는 줄을 찾지 못했다 — 안내만 한다. */
    UNKNOWN_SCRIPT,
    /** 상태줄 명령이 부르는 스크립트 파일이 없다 — 만들지 않고 안내만 한다. */
    SCRIPT_MISSING,
    /** 고칠 파일이 링크 등 보통 파일이 아니다(dotfile 관리 도구) — 쓰지 않고 안내만 한다. */
    LINKED_FILE,
    /**
     * 상태줄이 실행 권한으로 바로 부르는 스크립트인데, 권한을 지키며 바꿀 방법이 없다(#390 리뷰 B1) — 고치지 않고 안내만 한다. 권한을 잃으면 상태줄이 멈춘다.
     */
    EXECUTABLE_SCRIPT,
    /** 상태줄 스크립트가 홈 · 도구의 사용자 폴더 밖에 있다({@code /usr/local/bin} 등 — 다른 사용자도 쓸 수 있다) — 고치지 않고 안내만 한다. */
    SCRIPT_OUTSIDE,
    /**
     * PowerShell 스크립트가 BOM 없는 UTF-8 인데 ASCII 밖 글자가 있다 — ASCII 밖 경로가 든 줄을 넣으면 Windows PowerShell 5.1 이 잘못 읽는다. 고치지 않고
     * 안내만 한다.
     */
    SCRIPT_ENCODING,
    /** 사용자 폴더 경로에 명령에 안전하게 넣을 수 없는 글자(작은따옴표)가 있다 — 새 상태줄을 만들지 않고 안내만 한다. */
    UNQUOTABLE_PATH,
    /**
     * 그 환경 안에서 권한을 지키며 바꿀 도구가 없다(배포판에 {@code cmp} · {@code stat} 이 없거나 권한을 복사하지 못함, #399 재리뷰 S-e) — 고치지
     * 않고 안내만 한다.
     */
    REPLACE_UNSUPPORTED,
    /** 고치는 사이 다른 프로그램이 파일을 바꿨다 — 쓰지 않았고 다음에 다시 한다. */
    BUSY,
    /** 파일을 쓰지 못했다(권한 · 디스크 등). */
    FAILED,
    /** 이 공급자는 자동 연결을 하지 않는다 — 연결 방법 창의 조각만. */
    MANUAL
}
