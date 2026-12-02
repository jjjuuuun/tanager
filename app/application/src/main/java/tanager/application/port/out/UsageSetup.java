package tanager.application.port.out;

import java.util.Objects;
import tanager.domain.history.ShellEnvironment;

/**
 * 도구가 사용률을 파일로 남기게 하는 방법 하나(FR-TK-11, #326) — 사용자가 복사해 직접 붙인다. Tanager 는 이 파일들을 만들거나 고치지 않는다.
 *
 * @param env 붙일 환경
 * @param shell 조각의 언어
 * @param settingsFile 설정 조각을 붙일 파일(그 환경의 경로)
 * @param settings 설정 조각
 * @param scriptFile 새 스크립트를 둘 파일(그 환경의 경로)
 * @param script 새 스크립트 전체
 * @param line 이미 쓰는 스크립트에 더할 한 줄
 */
public record UsageSetup(
        ShellEnvironment env,
        Shell shell,
        String settingsFile,
        String settings,
        String scriptFile,
        String script,
        String line) {

    /** 조각의 언어. */
    public enum Shell {
        BASH,
        POWERSHELL
    }

    public UsageSetup {
        Objects.requireNonNull(env, "env");
        Objects.requireNonNull(shell, "shell");
        Objects.requireNonNull(settingsFile, "settingsFile");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(scriptFile, "scriptFile");
        Objects.requireNonNull(script, "script");
        Objects.requireNonNull(line, "line");
    }
}
