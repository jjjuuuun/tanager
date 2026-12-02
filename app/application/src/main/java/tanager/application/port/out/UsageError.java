package tanager.application.port.out;

/** {@link UsageSource#read} 가 사용률을 얻지 못한 이유. */
public enum UsageError {
    /** 사용률 파일이 없다 — 아직 연결하지 않았다. */
    NOT_CONNECTED,
    /** 파일은 있지만 사용률이 아직 없다(대화의 첫 응답 전 · 요금제에 없음). */
    NO_LIMITS,
    /** 읽지 못했거나 형식을 모른다(쓰는 중인 파일 포함). */
    UNREADABLE
}
