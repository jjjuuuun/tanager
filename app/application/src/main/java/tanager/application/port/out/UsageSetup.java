package tanager.application.port.out;

import java.util.Objects;
import tanager.domain.history.ShellEnvironment;

/**
 * 도구가 사용률을 파일로 남기게 하는 방법 하나(FR-TK-11, #326) — 사용자가 복사해 직접 붙인다. 자동 연결(#390)이 안 되는 경우의 안내이기도 하다.
 *
 * @param env 붙일 환경
 * @param shell 조각의 언어
 * @param settingsFile 설정 조각을 붙일 파일(그 환경의 경로)
 * @param settings 설정 조각
 * @param scriptFile 새 스크립트를 둘 파일(그 환경의 경로)
 * @param script 새 스크립트 전체
 * @param line 이미 쓰는 스크립트에 더할 한 줄
 * @param link 그 환경의 지금 연결 상태(#390)
 */
public record UsageSetup(
        ShellEnvironment env,
        Shell shell,
        String settingsFile,
        String settings,
        String scriptFile,
        String script,
        String line,
        UsageLinkState link) {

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
        Objects.requireNonNull(link, "link");
    }

    /** 연결 상태만 바꾼 것. */
    public UsageSetup withLink(UsageLinkState state) {
        return new UsageSetup(env, shell, settingsFile, settings, scriptFile, script, line, state);
    }
}
