package tanager.application.port.out;

/** 지정한 셸 실행 파일을 쓸 수 없는 이유(#328). 화면 문장은 UI 가 만든다. */
public enum ExecutableProblem {
    /** 절대 경로가 아니거나 그 자리에 파일이 없다. */
    NOT_FOUND,
    /** 그 셸의 실행 파일 이름({@link ShellTool#fileName()})이 아니다. */
    WRONG_FILE
}
