package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tanager.adapter.toolkit.claude.StatusLineCommand.Interpreter;
import tanager.adapter.toolkit.claude.StatusLineCommand.Script;
import tanager.domain.history.OsFamily;

/**
 * {@code statusLine.command} 가 스크립트 파일 하나를 부르는지(#390). 공식 문서(code.claude.com/docs/en/statusline)의 예와 연결 방법 창이 주는
 * 명령을 쓴다. 판정은 bash 문법을 따른다 — Windows 에서도 Git Bash 가 있으면 Git Bash 로 돈다(같은 문서 Windows configuration).
 */
class StatusLineCommandTest {
    private static final Map<String, String> LINUX_VARS =
            Map.of("HOME", "/home/me", "CLAUDE_CONFIG_DIR", "/cfg/claude");
    private static final Map<String, String> WINDOWS_VARS = Map.of("HOME", "C:\\Users\\me");

    @ParameterizedTest(name = "{0} → {1} {2}")
    @DisplayName("리눅스: 스크립트 파일 하나를 부르는 명령이면 경로와 해석기를 돌려준다")
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            ~/.claude/statusline.sh                         | DIRECT     | /home/me/.claude/statusline.sh
            /home/me/.claude/statusline.sh                  | DIRECT     | /home/me/.claude/statusline.sh
            "$HOME/.claude/status line.sh"                  | DIRECT     | /home/me/.claude/status line.sh
            ${HOME}/.claude/statusline                      | DIRECT     | /home/me/.claude/statusline
            $CLAUDE_CONFIG_DIR/statusline.sh                | DIRECT     | /cfg/claude/statusline.sh
            bash ~/.claude/statusline.sh                    | BASH       | /home/me/.claude/statusline.sh
            sh /home/me/s.sh                                | BASH       | /home/me/s.sh
            /bin/bash '/home/me/a b.sh'                     | BASH       | /home/me/a b.sh
            /usr/bin/env bash /home/me/s.sh                 | BASH       | /home/me/s.sh
            bash '/home/o'\\''me/a b.sh'                    | BASH       | /home/o'me/a b.sh
            pwsh -NoProfile -File /home/me/s.ps1            | POWERSHELL | /home/me/s.ps1
            node ~/.claude/statusline.js                    | OTHER      | /home/me/.claude/statusline.js
            python3 /home/me/.claude/statusline.py          | OTHER      | /home/me/.claude/statusline.py
            """)
    void linuxScripts(String command, Interpreter interpreter, String path) {
        assertThat(StatusLineCommand.parse(command, OsFamily.LINUX, LINUX_VARS))
                .isEqualTo(new Script(path, interpreter));
    }

    @ParameterizedTest(name = "{0} → {1} {2}")
    @DisplayName("Windows: 슬래시 · Git Bash 드라이브 경로 · PowerShell 옵션 · ~ 을 받는다")
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            ~/.claude/statusline.sh                                                       | DIRECT     | C:\\Users\\me/.claude/statusline.sh
            powershell -NoProfile -File C:/Users/username/.claude/statusline.ps1          | POWERSHELL | C:/Users/username/.claude/statusline.ps1
            powershell -NoProfile -ExecutionPolicy Bypass -File "C:/A B/s.ps1"            | POWERSHELL | C:/A B/s.ps1
            powershell.exe -noprofile -file C:/x/s.ps1                                    | POWERSHELL | C:/x/s.ps1
            bash 'C:/Users/me/.claude/tanager-statusline.sh'                              | BASH       | C:/Users/me/.claude/tanager-statusline.sh
            /c/Users/me/.claude/statusline.sh                                             | DIRECT     | C:/Users/me/.claude/statusline.sh
            C:\\Users\\me\\.claude\\statusline.ps1                                        | DIRECT     | C:\\Users\\me\\.claude\\statusline.ps1
            %USERPROFILE%/.claude/statusline.sh                                           | DIRECT     | C:\\Users\\me/.claude/statusline.sh
            """)
    void windowsScripts(String command, Interpreter interpreter, String path) {
        assertThat(StatusLineCommand.parse(command, OsFamily.WINDOWS, WINDOWS_VARS))
                .isEqualTo(new Script(path, interpreter));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("스크립트 파일 하나가 아닌 명령(파이프 · 치환 · 연결 · 모르는 변수 · 인자 · 상대 경로)은 인라인이다 — 안내만 한다")
    @CsvSource(delimiter = '¦', quoteCharacter = '^', textBlock = """
            jq -r '"[\\(.model.display_name)] \\(.context_window.used_percentage // 0)% context"'
            ~/.claude/statusline.sh | tee /tmp/x
            echo $(cat)
            ~/.claude/a.sh; echo done
            ~/.claude/a.sh && echo ok
            ~/.claude/a.sh > /tmp/out
            $SOMEWHERE/statusline.sh
            bash -x ~/.claude/statusline.sh
            ~/.claude/statusline.sh --compact
            powershell -Command Get-Date
            powershell -NoProfile -File C:/x/s.ps1 extra
            ./statusline.sh
            statusline.sh
            'unterminated
            bash
            `date`
            """)
    void inline(String command) {
        assertThat(StatusLineCommand.parse(command, OsFamily.LINUX, LINUX_VARS))
                .isEqualTo(new StatusLineCommand.Inline());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("연결 방법 창 · 자동 연결이 만드는 명령은 다시 읽으면 같은 스크립트다")
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            /home/me/.claude/tanager-statusline.sh
            /home/o'me/a b/tanager-statusline.sh
            """)
    void roundTripsBashCommand(String script) {
        assertThat(StatusLineCommand.parse(UsageScripts.bashCommand(script), OsFamily.LINUX, LINUX_VARS))
                .isEqualTo(new Script(script, Interpreter.BASH));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("PowerShell 명령도 다시 읽으면 같은 스크립트다")
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            C:/Users/me/.claude/tanager-statusline.ps1
            C:/Users/홍 길동/.claude/tanager-statusline.ps1
            """)
    void roundTripsPowerShellCommand(String script) {
        assertThat(StatusLineCommand.parse(UsageScripts.powerShellCommand(script), OsFamily.WINDOWS, WINDOWS_VARS))
                .isEqualTo(new Script(script, Interpreter.POWERSHELL));
    }
}
