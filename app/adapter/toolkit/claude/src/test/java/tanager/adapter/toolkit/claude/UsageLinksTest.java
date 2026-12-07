package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.adapter.toolkit.claude.UsageLinks.StatusLine;
import tanager.application.port.out.UsageSetup.Shell;

/** 사용률 자동 연결의 판정 · 글 고치기(#390, 순수 함수). 고치는 것은 {@code statusLine} 키 하나 · 스크립트 한 줄뿐이고 나머지 글자는 그대로다. */
class UsageLinksTest {
    private static final String COMMAND = "bash '/home/me/.claude/tanager-statusline.sh'";
    private static final String MEMBER_2 = """
            "statusLine": {
                "type": "command",
                "command": "bash '/home/me/.claude/tanager-statusline.sh'"
              }""";
    private static final String USAGE = "/home/me/.claude/tanager-usage.json";
    private static final String CONTEXT = "/home/me/.claude/tanager-context";

    // ---- settings.json ----

    @Test
    @DisplayName("statusLine 이 없거나 파일이 비었으면 Missing, type command 면 그 명령, 그 밖의 모양이면 Other, 깨졌으면 empty")
    void readsStatusLine() {
        assertThat(UsageLinks.statusLine("{\"model\": \"opus\"}")).contains(new StatusLine.Missing());
        assertThat(UsageLinks.statusLine("  \n")).contains(new StatusLine.Missing());
        assertThat(UsageLinks.statusLine(
                        "{\"statusLine\": {\"type\": \"command\", \"command\": \"~/s.sh\", \"padding\": 2}}"))
                .contains(new StatusLine.Command("~/s.sh"));
        assertThat(UsageLinks.statusLine("{\"statusLine\": {\"type\": \"other\", \"command\": \"x\"}}"))
                .contains(new StatusLine.Other());
        assertThat(UsageLinks.statusLine("{\"statusLine\": \"~/s.sh\"}")).contains(new StatusLine.Other());
        assertThat(UsageLinks.statusLine("{\"statusLine\": {\"type\": \"command\"}}"))
                .contains(new StatusLine.Other());
        // 같은 키가 두 번이면 마지막 것(JSON.parse 와 같다)
        assertThat(
                        UsageLinks.statusLine(
                                "{\"statusLine\": {\"type\": \"command\", \"command\": \"a\"}, \"statusLine\": {\"type\": \"command\", \"command\": \"b\"}}"))
                .contains(new StatusLine.Command("b"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("올바른 JSON 객체가 아니면 empty — 쓰지 않는다")
    @ValueSource(
            strings = {
                "{\"a\": 1,}",
                "{\"a\": 1",
                "{\"a\": 1} trailing",
                "{\"a\": 1} {}",
                "[1, 2]",
                "\"text\"",
                "// 주석\n{\"a\": 1}",
                "{'a': 1}"
            })
    void brokenSettings(String text) {
        assertThat(UsageLinks.statusLine(text)).isEmpty();
        assertThat(UsageLinks.withStatusLine(text, COMMAND)).isEmpty();
    }

    @Test
    @DisplayName("두 칸 들여쓰기: 마지막 키 뒤에 statusLine 하나만 더하고 다른 키 · 순서 · 들여쓰기 · 끝 줄바꿈은 그대로다")
    void insertsWithTwoSpaces() {
        // given
        String text = """
                {
                  "model": "opus",
                  "permissions": {
                    "allow": ["Bash(ls:*)"]
                  },
                  "theme": "dark"
                }
                """;

        // when
        String edited = UsageLinks.withStatusLine(text, COMMAND).orElseThrow();

        // then
        assertThat(edited).isEqualTo("""
                {
                  "model": "opus",
                  "permissions": {
                    "allow": ["Bash(ls:*)"]
                  },
                  "theme": "dark",
                  "statusLine": {
                    "type": "command",
                    "command": "bash '/home/me/.claude/tanager-statusline.sh'"
                  }
                }
                """);
        assertThat(UsageLinks.statusLine(edited)).contains(new StatusLine.Command(COMMAND));
    }

    @Test
    @DisplayName("탭 · 네 칸 · CRLF 는 그 파일의 버릇을 따른다. 끝 줄바꿈이 없으면 없는 채로 둔다")
    void followsFileStyle() {
        assertThat(UsageLinks.withStatusLine("{\r\n\t\"a\": 1\r\n}", COMMAND).orElseThrow())
                .isEqualTo("{\r\n\t\"a\": 1,\r\n\t\"statusLine\": {\r\n\t\t\"type\": \"command\",\r\n\t\t\"command\": "
                        + "\"bash '/home/me/.claude/tanager-statusline.sh'\"\r\n\t}\r\n}");
        assertThat(UsageLinks.withStatusLine("{\n    \"a\": [1,\n        2]\n}\n", COMMAND)
                        .orElseThrow())
                .isEqualTo("{\n    \"a\": [1,\n        2],\n    \"statusLine\": {\n        \"type\": \"command\",\n"
                        + "        \"command\": \"bash '/home/me/.claude/tanager-statusline.sh'\"\n    }\n}\n");
    }

    @Test
    @DisplayName("한 줄 JSON 은 한 줄로, 빈 객체 · 빈 파일은 두 칸 들여쓰기로 statusLine 만 넣는다")
    void compactAndEmpty() {
        assertThat(UsageLinks.withStatusLine("{\"a\":1}", COMMAND).orElseThrow())
                .isEqualTo("{\"a\":1, \"statusLine\": {\"type\": \"command\", \"command\": "
                        + "\"bash '/home/me/.claude/tanager-statusline.sh'\"}}");
        String fresh = "{\n  " + MEMBER_2 + "\n}\n";
        assertThat(UsageLinks.withStatusLine("{}\n", COMMAND)).contains(fresh);
        assertThat(UsageLinks.withStatusLine("{\n}\n", COMMAND)).contains(fresh);
        assertThat(UsageLinks.withStatusLine("", COMMAND)).contains(UsageScripts.settings(COMMAND));
        assertThat(UsageScripts.settings(COMMAND)).isEqualTo(fresh);
    }

    @Test
    @DisplayName("이미 statusLine 이 있으면 고치지 않는다(empty) — 기존 값은 바꾸지 않는다")
    void neverReplacesStatusLine() {
        assertThat(UsageLinks.withStatusLine(
                        "{\"statusLine\": {\"type\": \"command\", \"command\": \"jq .\"}}", COMMAND))
                .isEmpty();
    }

    @Test
    @DisplayName("명령의 따옴표 · 역슬래시 · 한글은 JSON 문자열로 적는다")
    void quotesCommand() {
        String command = "powershell -NoProfile -ExecutionPolicy Bypass -File \"C:/Users/홍길동/.claude/x.ps1\"";
        String edited = UsageLinks.withStatusLine("{\"a\": \"\\\\\"}", command).orElseThrow();
        assertThat(UsageLinks.statusLine(edited)).contains(new StatusLine.Command(command));
        assertThat(edited).contains("홍길동").startsWith("{\"a\": \"\\\\\", ");
    }

    // ---- 스크립트 ----

    @ParameterizedTest(name = "{0}")
    @DisplayName("bash: 표준 입력을 변수에 읽는 줄 바로 다음에 그 변수로 사용률 · 컨텍스트 두 줄을 넣는다")
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            input=$(cat)                 | input
            json="$(cat)"                | json
            export DATA=$(cat -)         | DATA
            local in=$(cat /dev/stdin)   | in
              input=$(< /dev/stdin)      | input
            """)
    void bashInsertsAfterInput(String read, String variable) {
        // given
        String script = "#!/bin/bash\nset -euo pipefail\n" + read + "\necho \"$" + variable + "\" | jq -r .model\n";

        // when
        String edited = UsageLinks.withLines(script, Shell.BASH, USAGE, CONTEXT).orElseThrow();

        // then
        assertThat(edited)
                .isEqualTo("#!/bin/bash\nset -euo pipefail\n" + read + "\n"
                        + UsageScripts.bashLine(USAGE, variable) + "\n"
                        + UsageScripts.bashContextLine(CONTEXT, variable) + "\n"
                        + "echo \"$" + variable + "\" | jq -r .model\n");
        assertThat(UsageLinks.connected(edited, USAGE, CONTEXT)).isTrue();
        assertThat(UsageLinks.connected(script, USAGE, CONTEXT)).isFalse();
    }

    @Test
    @DisplayName("bash: CRLF 파일은 CRLF 로, 입력 줄이 마지막 줄이면 그 뒤에 붙인다")
    void bashKeepsNewlines() {
        assertThat(UsageLinks.withLines("input=$(cat)\r\necho x\r\n", Shell.BASH, USAGE, CONTEXT))
                .contains("input=$(cat)\r\n" + UsageScripts.bashLine(USAGE, "input") + "\r\n"
                        + UsageScripts.bashContextLine(CONTEXT, "input") + "\r\necho x\r\n");
        assertThat(UsageLinks.withLines("input=$(cat)", Shell.BASH, USAGE, CONTEXT))
                .contains("input=$(cat)\n" + UsageScripts.bashLine(USAGE, "input") + "\n"
                        + UsageScripts.bashContextLine(CONTEXT, "input"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("PowerShell: 입력을 JSON 으로 읽는 줄 바로 다음에 그 변수로 두 줄을 넣는다")
    @CsvSource(delimiter = '¦', quoteCharacter = '^', textBlock = """
            $input_json = $input | Out-String | ConvertFrom-Json        ¦ input_json
            $data=[Console]::In.ReadToEnd() | convertfrom-json          ¦ data
            $j = $input | ConvertFrom-Json                              ¦ j
            """)
    void powerShellInsertsAfterInput(String read, String variable) {
        // given
        String script = read + "\nWrite-Host $" + variable + ".model.display_name\n";

        // when
        String edited =
                UsageLinks.withLines(script, Shell.POWERSHELL, USAGE, CONTEXT).orElseThrow();

        // then
        assertThat(edited)
                .isEqualTo(read + "\n" + UsageScripts.powerShellLine(USAGE, variable) + "\n"
                        + UsageScripts.powerShellContextLine(CONTEXT, variable) + "\nWrite-Host $" + variable
                        + ".model.display_name\n");
        assertThat(UsageLinks.connected(edited, USAGE, CONTEXT)).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("입력을 읽는 줄을 찾지 못하면 고치지 않는다(empty)")
    @ValueSource(
            strings = {
                "#!/bin/bash\necho hi\n",
                "#!/bin/bash\nread -r line\n",
                "#!/bin/bash\n# input=$(cat)\n",
                "input=$(cat) | jq .\n"
            })
    void bashWithoutInput(String script) {
        assertThat(UsageLinks.withLines(script, Shell.BASH, USAGE, CONTEXT)).isEmpty();
    }

    @Test
    @DisplayName("두 줄이 다 있으면(같은 사용률 파일 · 컨텍스트 폴더) 연결됨이다 — 따옴표 모양으로도 찾는다")
    void detectsLines() {
        assertThat(UsageLinks.connected(UsageScripts.bashScript(USAGE, CONTEXT), USAGE, CONTEXT))
                .isTrue();
        String winUsage = "C:/u/.claude/tanager-usage.json";
        String winContext = "C:/u/.claude/tanager-context";
        assertThat(UsageLinks.connected(UsageScripts.powerShellScript(winUsage, winContext), winUsage, winContext))
                .isTrue();
        assertThat(UsageLinks.connected(UsageScripts.bashScript("/other/usage.json", CONTEXT), USAGE, CONTEXT))
                .isFalse();
        assertThat(UsageLinks.connected(UsageScripts.bashScript(USAGE, "/other/context"), USAGE, CONTEXT))
                .isFalse();
        String quoted = "/home/o'me/.claude/tanager-usage.json";
        String quotedContext = "/home/o'me/.claude/tanager-context";
        assertThat(UsageLinks.connected(UsageScripts.bashScript(quoted, quotedContext), quoted, quotedContext))
                .isTrue();
        assertThat(UsageLinks.connected(UsageScripts.powerShellScript(quoted, quotedContext), quoted, quotedContext))
                .isTrue();
    }

    @Test
    @DisplayName("옛 연결(#390 — 사용률 한 줄만): 빠진 컨텍스트 줄만 입력 줄 다음에 넣고 옛 줄 · 사용자가 고친 글은 그대로 둔다(#376)")
    void upgradesOldLink() {
        // given — #390 이 넣은 그대로의 줄, 사용자가 조금 고친 줄
        String old = "#!/bin/bash\ninput=$(cat)\n" + UsageScripts.bashLine(USAGE, "input") + "\necho hi\n";
        String edited = "#!/bin/bash\ninput=$(cat)\n# 내가 고친 줄\n"
                + UsageScripts.bashLine(USAGE, "input").replace("2>/dev/null", "2>>/tmp/err") + "\necho hi\n";

        // when · then
        assertThat(UsageLinks.connected(old, USAGE, CONTEXT)).isFalse();
        assertThat(UsageLinks.withLines(old, Shell.BASH, USAGE, CONTEXT))
                .contains("#!/bin/bash\ninput=$(cat)\n" + UsageScripts.bashContextLine(CONTEXT, "input") + "\n"
                        + UsageScripts.bashLine(USAGE, "input") + "\necho hi\n");
        assertThat(UsageLinks.withLines(edited, Shell.BASH, USAGE, CONTEXT))
                .contains("#!/bin/bash\ninput=$(cat)\n" + UsageScripts.bashContextLine(CONTEXT, "input")
                        + "\n# 내가 고친 줄\n"
                        + UsageScripts.bashLine(USAGE, "input").replace("2>/dev/null", "2>>/tmp/err")
                        + "\necho hi\n");
        // 컨텍스트 줄만 있고 사용률 줄이 없으면 사용률 줄만
        String contextOnly = "input=$(cat)\n" + UsageScripts.bashContextLine(CONTEXT, "input") + "\n";
        assertThat(UsageLinks.withLines(contextOnly, Shell.BASH, USAGE, CONTEXT))
                .contains("input=$(cat)\n" + UsageScripts.bashLine(USAGE, "input") + "\n"
                        + UsageScripts.bashContextLine(CONTEXT, "input") + "\n");
        // PowerShell 도 같다
        String ps = "$input_json = $input | Out-String | ConvertFrom-Json\n"
                + UsageScripts.powerShellLine(USAGE, "input_json") + "\n";
        assertThat(UsageLinks.withLines(ps, Shell.POWERSHELL, USAGE, CONTEXT))
                .contains("$input_json = $input | Out-String | ConvertFrom-Json\n"
                        + UsageScripts.powerShellContextLine(CONTEXT, "input_json") + "\n"
                        + UsageScripts.powerShellLine(USAGE, "input_json") + "\n");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("스크립트 언어: 확장자 먼저, 없으면 첫 줄의 #! 로. 모르면 empty")
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            statusline.sh      | echo                    | BASH
            statusline.bash    | echo                    | BASH
            statusline.PS1     | Write-Host              | POWERSHELL
            statusline         | #!/usr/bin/env bash     | BASH
            statusline         | #!/bin/sh               | BASH
            statusline         | #!/bin/zsh              | BASH
            statusline         | #!/usr/bin/env python3  | NONE
            statusline.js      | #!/usr/bin/env node     | NONE
            statusline         | echo                    | NONE
            """)
    void shellOf(String name, String firstLine, String shell) {
        Optional<Shell> expected = shell.equals("NONE") ? Optional.empty() : Optional.of(Shell.valueOf(shell));
        assertThat(UsageLinks.shellOf(name, firstLine + "\nrest\n")).isEqualTo(expected);
    }
}
