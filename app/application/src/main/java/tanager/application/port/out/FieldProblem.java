package tanager.application.port.out;

/** 설정 창이 쓰기 전에 본 값의 문제(#274). 쓰지 않고 그 칸에 알린다. */
public enum FieldProblem {
    /** 항목 종류에 맞지 않는 JSON 값이다(예 정수 칸에 글자). */
    WRONG_TYPE,
    /** 숫자가 범위 밖이다. */
    OUT_OF_RANGE,
    /** 비어 있다. */
    BLANK,
    /** 고를 수 있는 값이 아니다. */
    NOT_AN_OPTION,
    /** 이력 제외 규칙이 읽을 수 있는 절대 경로 glob 이 아니다. */
    INVALID_GLOB,
    /** id 형식(공급자 id · 구성표 id)이 아니다. */
    INVALID_ID
}
