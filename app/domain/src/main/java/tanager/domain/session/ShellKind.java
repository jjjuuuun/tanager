package tanager.domain.session;

/** 자동 탐지 대상 셸 종류. 사용자 정의 셸은 두지 않는다(SDD §5.4). PowerShell 7 은 범위 밖. 저장 파일에는 쓰지 않는다. */
public enum ShellKind {
    /** WSL 배포판의 bash. */
    BASH,
    ZSH,
    WINDOWS_POWERSHELL,
    CMD,
    /** Git for Windows 의 MSYS bash. Windows 환경의 셸이다 — Windows 경로에서 돌고 Windows 경로를 알린다(#327). */
    GIT_BASH
}
