package tanager.adapter.toolkit.claude;

import tools.jackson.databind.json.JsonMapper;

/**
 * Claude Code {@code statusLine} 에 붙일 조각들(#326, 순수 문자열). 표준 입력 JSON 에서 {@code rate_limits} 만 꺼내 파일로 남긴다 — 대화 id ·
 * 경로 같은 나머지는 쓰지 않는다. 입력에 {@code rate_limits} 가 없으면(대화의 첫 응답 전) 앞 값을 그대로 둔다. 형식 근거:
 * https://code.claude.com/docs/en/statusline (2026-12-02 확인).
 *
 * <p>bash 는 jq 없이 grep 으로 뽑는다(Git Bash 에는 jq 가 없다): {@code rate_limits} 는 한 겹 객체들의 객체라 중괄호 한 단계만 안다. PowerShell 은
 * 5.1 문법만 쓴다.
 */
final class UsageScripts {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private UsageScripts() {}

    /** 이미 입력을 {@code $input} 에 읽은 bash 스크립트에 더할 한 줄. {@code set -euo pipefail} 아래서도 스크립트를 끝내지 않는다. */
    static String bashLine(String file) {
        return bashLine(file, "input");
    }

    /**
     * 이미 입력을 {@code $<variable>} 에 읽은 bash 스크립트에 더할 한 줄(#390 — 자동 연결이 그 스크립트의 변수 이름을 쓴다). 쓰지 못해도(없는 폴더 ·
     * 권한) {@code set -e} 스크립트를 끝내지 않고 오류 글도 내지 않는다. {@code >|} 라 {@code set -C}(noclobber)여도 덮어쓴다.
     */
    static String bashLine(String file, String variable) {
        return "tanager_limits=$(printf '%s' \"$" + variable + "\" | tr -d '\\r\\n'"
                + " | grep -o '\"rate_limits\" *: *{[^{}]*\\({[^{}]*}[^{}]*\\)*}' || true);"
                + " if [ -n \"$tanager_limits\" ]; then { printf '{%s}\\n' \"$tanager_limits\" >| " + bashQuote(file)
                + "; } 2>/dev/null || true; fi";
    }

    /** 새 bash 상태줄 스크립트 — 사용률을 남기고 모델 이름을 보인다. */
    static String bashScript(String file) {
        return "#!/usr/bin/env bash\n"
                + "input=$(cat)\n"
                + bashLine(file) + "\n"
                + "printf '%s' \"$input\" | tr -d '\\r\\n' | sed -n 's/.*\"display_name\" *: *\"\\([^\"]*\\)\".*/\\1/p'\n";
    }

    /** 이미 입력을 {@code $input_json} 에 읽은 PowerShell 스크립트에 더할 한 줄(공식 예제의 변수 이름). */
    static String powerShellLine(String file) {
        return powerShellLine(file, "input_json");
    }

    /**
     * 이미 입력을 {@code $<variable>} 에 읽은 PowerShell 스크립트에 더할 한 줄(#390). {@code Set-StrictMode} · {@code $ErrorActionPreference =
     * 'Stop'} 인 스크립트에서 사용률이 없거나 쓰지 못해도 스크립트를 끝내지 않는다.
     */
    static String powerShellLine(String file, String variable) {
        String json = "$" + variable;
        return "try { if (" + json + ".rate_limits) { [IO.File]::WriteAllText(" + powerShellQuote(file)
                + ", (@{ rate_limits = " + json + ".rate_limits } | ConvertTo-Json -Depth 5 -Compress)) } } catch {}";
    }

    /** 새 PowerShell 상태줄 스크립트. */
    static String powerShellScript(String file) {
        return "$input_json = $input | Out-String | ConvertFrom-Json\n"
                + powerShellLine(file) + "\n"
                + "Write-Output $input_json.model.display_name\n";
    }

    static String bashCommand(String script) {
        return "bash " + bashQuote(script);
    }

    /**
     * 실행 정책이 Restricted(Windows 기본)여도 이 컴퓨터에서 만든 이 파일은 돌게 — RemoteSigned 는 인터넷에서 받은 표시가 붙은 파일만 막고, 상태줄
     * 프로세스에만 걸린다(#390 리뷰 S1). 경로는 작은따옴표로 감싼다 — Claude Code 가 명령을 Git Bash 로 돌리든 PowerShell 로 돌리든 그대로 한 낱말이다.
     * 경로의 작은따옴표는 PowerShell 식({@code ''})으로 겹친다 — Git Bash 에서는 틀리므로 자동 연결은 {@link #powerShellCommandFor} 로 거른다.
     */
    static String powerShellCommand(String script) {
        return "powershell -NoProfile -ExecutionPolicy RemoteSigned -File " + powerShellQuote(script);
    }

    /** 자동 연결이 settings.json 에 넣을 명령. 경로에 작은따옴표가 있으면 두 셸 모두에 맞게 쓸 수 없어 empty. */
    static java.util.Optional<String> powerShellCommandFor(String script) {
        return script.contains("'") ? java.util.Optional.empty() : java.util.Optional.of(powerShellCommand(script));
    }

    /** settings.json 에 넣을 조각. */
    static String settings(String command) {
        return "{\n  \"statusLine\": {\n    \"type\": \"command\",\n    \"command\": "
                + JSON.writeValueAsString(command) + "\n  }\n}\n";
    }

    static String bashQuote(String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }

    static String powerShellQuote(String text) {
        return "'" + text.replace("'", "''") + "'";
    }
}
