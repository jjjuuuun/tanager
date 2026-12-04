package tanager.domain.toolkit;

/** 도구함 항목의 종류(FR-TK-02). 선언 순서 = 화면 순서. */
public enum ToolkitKind {
    SKILL,
    COMMAND,
    SUBAGENT,
    MEMORY,
    /** 도구가 스스로 쌓는 메모리(Claude Code 자동 메모리 등, #379). 사람이 쓰는 {@link #MEMORY} 와 구분해 보인다. */
    AUTO_MEMORY,
    RULE,
    MCP_SERVER,
    HOOK,
    PERMISSION
}
