package tanager.adapter.toolkit.claude;

import tools.jackson.databind.json.JsonMapper;

/**
 * Claude Code {@code statusLine} 에 붙일 조각들(#326, 순수 문자열). 두 줄이다.
 *
 * <ul>
 *   <li>사용률 줄: 표준 입력 JSON 에서 {@code rate_limits} 만 꺼내 사용률 파일로 남긴다. 입력에 {@code rate_limits} 가 없으면(대화의 첫 응답 전)
 *       앞 값을 그대로 둔다.
 *   <li>컨텍스트 줄(#376): {@code session_id} 와 {@code context_window} 만 꺼내 대화마다 {@code <폴더>/<세션 ID>.json} 으로 남긴다 — 여러 대화가
 *       한 파일에 섞이지 않는다. 같은 폴더의 프로세스별 임시 파일({@code <세션 ID>.json.<pid>.tmp})에 쓰고 옮겨(rename) 읽는 쪽이 반쯤 쓴 파일을 보지
 *       않는다. 옮기지 못하면 임시 파일을 바로 지운다. 그 대화의 파일을 처음 만들 때만 7일 넘게 바뀌지 않은 {@code *.json} · {@code *.json.*.tmp}
 *       (이 줄이 만드는 두 모양)를 지워 파일 수가 계속 늘지 않는다. 세션 ID 가 대화 ID 형식({@code [A-Za-z0-9_][A-Za-z0-9_-]*})이
 *       아니면 쓰지 않는다 — 파일 이름이 폴더를 벗어나지 않게.
 * </ul>
 *
 * <p>대화 경로 · 이름 같은 나머지는 쓰지 않는다. 형식 근거: https://code.claude.com/docs/en/statusline (2026-12-02 · 2026-12-07 확인 —
 * {@code context_window.used_percentage} 는 자동 압축 창 대비 %, 이른 때는 null).
 *
 * <p>bash 는 jq 없이 grep 으로 뽑는다(Git Bash 에는 jq 가 없다): {@code rate_limits} · {@code context_window} 는 객체를 한 겹까지만 품어 중괄호 한
 * 단계만 안다. bash 줄은 POSIX sh(dash) 문법만 쓴다 — {@code #!/bin/sh} 스크립트에도 넣는다. PowerShell 은 5.1 문법만 쓴다.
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

    /** 이미 입력을 {@code $input} 에 읽은 bash 스크립트에 더할 컨텍스트 줄(#376). */
    static String bashContextLine(String dir) {
        return bashContextLine(dir, "input");
    }

    /**
     * 이미 입력을 {@code $<variable>} 에 읽은 bash 스크립트에 더할 컨텍스트 줄(#376). {@code set -euo pipefail} · {@code set -C} 에서도 스크립트를
     * 끝내지 않고 오류 글도 내지 않는다. 폴더는 한 단계만 만든다({@code mkdir}) — 사용자 폴더가 없으면 쓰지 않는다. 정리({@code find}, 처음 만들
     * 때만)는 링크인 폴더를 따라가지 않는다.
     */
    static String bashContextLine(String dir, String variable) {
        String quoted = bashQuote(dir);
        String file = quoted + "/\"$tanager_sid.json\"";
        // 임시 파일은 프로세스마다 — 같은 대화의 상태줄이 겹쳐 돌아도 비운 파일을 옮기지 않는다
        String temp = quoted + "/\"$tanager_sid.json.$$.tmp\"";
        return "tanager_in=$(printf '%s' \"$" + variable + "\" | tr -d '\\r\\n') || true; tanager_sid=;"
                + " case $tanager_in in *'\"session_id\"'*) tanager_sid=${tanager_in#*'\"session_id\"'} ;; esac;"
                // 키 뒤가 바로 문자열이 아니면(null 등) 버린다 — 다음 키 이름을 ID 로 쓰지 않게
                + " case ${tanager_sid%%'\"'*} in *[!' :']*) tanager_sid= ;; esac;"
                + " tanager_sid=${tanager_sid#*'\"'}; tanager_sid=${tanager_sid%%'\"'*};"
                + " case $tanager_sid in ''|-*|*[!0-9A-Za-z_-]*) tanager_sid= ;; esac;"
                + " tanager_window=$(printf '%s' \"$tanager_in\""
                + " | grep -o '\"context_window\" *: *{[^{}]*\\({[^{}]*}[^{}]*\\)*}' | head -n 1 || true);"
                + " if [ -n \"$tanager_sid\" ] && [ -n \"$tanager_window\" ]; then {"
                + " [ -d " + quoted + " ] || mkdir " + quoted + ";"
                + " [ -e " + file + " ] || find " + quoted
                // 이 줄이 만드는 두 모양만. 출력은 버린다 — Git Bash 에서 Windows find.exe 가 잡혀도 상태줄에 섞이지 않게
                + " -maxdepth 1 -type f \\( -name '*.json' -o -name '*.json.*.tmp' \\) -mtime +6 -delete >/dev/null;"
                + " printf '{\"session_id\":\"%s\",%s}\\n' \"$tanager_sid\" \"$tanager_window\" >| " + temp
                + " && mv -f " + temp + " " + file + " || rm -f " + temp + "; } 2>/dev/null || true; fi";
    }

    /** 새 bash 상태줄 스크립트 — 사용률 · 대화별 컨텍스트를 남기고 모델 이름을 보인다. */
    static String bashScript(String usage, String contextDir) {
        return "#!/usr/bin/env bash\n"
                + "input=$(cat)\n"
                + bashLine(usage) + "\n"
                + bashContextLine(contextDir) + "\n"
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

    /** 이미 입력을 {@code $input_json} 에 읽은 PowerShell 스크립트에 더할 컨텍스트 줄(#376). */
    static String powerShellContextLine(String dir) {
        return powerShellContextLine(dir, "input_json");
    }

    /**
     * 이미 입력을 {@code $<variable>} 에 읽은 PowerShell 스크립트에 더할 컨텍스트 줄(#376). StrictMode · {@code $ErrorActionPreference = 'Stop'}
     * 에서도 스크립트를 끝내지 않는다. 폴더는 부모가 있을 때 한 단계만 만들고, 정리는 링크(junction)인 폴더에서 하지 않는다. 있던 파일은 {@code [IO.File]::Replace} 로 바꾼다(백업 없음 — {@code $null} 을 넘기면 PowerShell 이 빈
     * 글자로 바꿔 실패하므로 {@code [NullString]::Value}).
     */
    static String powerShellContextLine(String dir, String variable) {
        String json = "$" + variable;
        return "try { $tanager_sid = [string]" + json + ".session_id; $tanager_window = " + json + ".context_window;"
                + " if ($tanager_window -and $tanager_sid -cmatch '^[0-9A-Za-z_][0-9A-Za-z_-]{0,127}\\z') {"
                + " $tanager_dir = " + powerShellQuote(dir)
                + "; $tanager_file = $tanager_dir + '/' + $tanager_sid + '.json';"
                + " $tanager_tmp = $tanager_file + '.' + $PID + '.tmp';"
                + " if (-not [IO.File]::Exists($tanager_file)) { try {"
                + " if (-not [IO.Directory]::Exists($tanager_dir) -and"
                + " [IO.Directory]::Exists([IO.Path]::GetDirectoryName($tanager_dir))) {"
                + " [void][IO.Directory]::CreateDirectory($tanager_dir) };"
                + " if (-not ((New-Object IO.DirectoryInfo $tanager_dir).Attributes -band [IO.FileAttributes]::ReparsePoint)) {"
                + " Get-ChildItem -LiteralPath $tanager_dir -File -ErrorAction SilentlyContinue | Where-Object {"
                + " ($_.Name -like '*.json' -or $_.Name -like '*.json.*.tmp')"
                + " -and $_.LastWriteTime -lt (Get-Date).AddDays(-7) }"
                + " | Remove-Item -Force -ErrorAction SilentlyContinue } } catch {} };"
                // 쓰기 · 바꿔치기가 실패하면 임시 파일을 바로 지운다 — 돌 때마다 쌓이지 않게
                + " try { [IO.File]::WriteAllText($tanager_tmp, (@{ session_id = $tanager_sid;"
                + " context_window = $tanager_window } | ConvertTo-Json -Depth 5 -Compress));"
                + " if ([IO.File]::Exists($tanager_file)) { [IO.File]::Replace($tanager_tmp, $tanager_file,"
                + " [NullString]::Value) } else { [IO.File]::Move($tanager_tmp, $tanager_file) } }"
                + " catch { try { [IO.File]::Delete($tanager_tmp) } catch {} } } } catch {}";
    }

    /** 새 PowerShell 상태줄 스크립트. */
    static String powerShellScript(String usage, String contextDir) {
        return "$input_json = $input | Out-String | ConvertFrom-Json\n"
                + powerShellLine(usage) + "\n"
                + powerShellContextLine(contextDir) + "\n"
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
