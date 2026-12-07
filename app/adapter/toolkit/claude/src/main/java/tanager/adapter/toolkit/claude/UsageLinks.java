package tanager.adapter.toolkit.claude;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tanager.application.port.out.UsageSetup.Shell;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * 사용률 자동 연결의 판정과 글 고치기(#390, ADR-0025, 순수 함수). 파일을 읽거나 쓰는 것은 {@link UsageLinkWriter} 다.
 *
 * <ul>
 *   <li>{@code settings.json} — 엄격한 JSON(도구함의 {@link SettingsJson} 과 같다). 맨 위 객체에 {@code statusLine} 이 없을 때만 그 객체 끝에
 *       키 하나를 더한다. 다른 글자(키 · 순서 · 들여쓰기 · 줄바꿈 · 끝 줄바꿈)는 그대로다. 들여쓰기 · 줄바꿈은 그 파일의 버릇을 따른다.
 *   <li>상태줄 스크립트 — 표준 입력을 변수에 읽는 줄(bash {@code input=$(cat)}, PowerShell {@code $input_json = $input | Out-String |
 *       ConvertFrom-Json} — 공식 문서 statusline 의 예) 바로 다음에 그 변수로 빠진 줄(사용률 · 대화별 컨텍스트, #376)을 넣는다. 그런 줄이 없으면 고치지
 *       않는다.
 * </ul>
 */
final class UsageLinks {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String KEY = "statusLine";
    private static final String DEFAULT_UNIT = "  ";

    // 변수=$(cat) · "$(cat -)" · $(cat /dev/stdin) · $(< /dev/stdin). export · local · readonly · declare 앞붙이 허용
    private static final Pattern BASH_INPUT = Pattern.compile(
            "^[ \\t]*(?:(?:export|local|readonly|declare(?:[ \\t]+-\\w+)*)[ \\t]+)?([A-Za-z_][A-Za-z0-9_]*)="
                    + "([\"']?)\\$\\([ \\t]*(?:cat(?:[ \\t]+-|[ \\t]+/dev/stdin)?|<[ \\t]*/dev/stdin)[ \\t]*\\)\\2"
                    + "[ \\t]*(?:#.*)?$");
    // $변수 = <$input 또는 [Console]::In.ReadToEnd() 를 쓰는 식> | ConvertFrom-Json
    private static final Pattern POWERSHELL_INPUT = Pattern.compile(
            "^[ \\t]*\\$([A-Za-z_][A-Za-z0-9_]*)[ \\t]*=[ \\t]*(.*)\\|[ \\t]*ConvertFrom-Json\\b[^|]*$",
            Pattern.CASE_INSENSITIVE);

    private UsageLinks() {}

    /** {@code settings.json} 의 {@code statusLine}. */
    sealed interface StatusLine {
        /** 없다(빈 파일 포함). */
        record Missing() implements StatusLine {}

        /** {@code type: "command"} 와 명령. */
        record Command(String command) implements StatusLine {
            public Command {
                Objects.requireNonNull(command, "command");
            }
        }

        /** 그 밖의 모양 — 고치지 않는다. */
        record Other() implements StatusLine {}
    }

    /** 맨 위 객체의 {@code statusLine}(같은 키가 여럿이면 마지막). 올바른 JSON 객체가 아니면 empty. */
    static Optional<StatusLine> statusLine(String text) {
        Objects.requireNonNull(text, "text");
        if (text.isBlank()) {
            return Optional.of(new StatusLine.Missing());
        }
        try (JsonParser p = JSON.createParser(text)) {
            if (p.nextToken() != JsonToken.START_OBJECT) {
                return Optional.empty();
            }
            StatusLine found = new StatusLine.Missing();
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                if (key.equals(KEY)) {
                    found = statusLine(p);
                } else {
                    p.skipChildren();
                }
            }
            return p.nextToken() == null ? Optional.of(found) : Optional.empty();
        } catch (JacksonException e) {
            return Optional.empty();
        }
    }

    private static StatusLine statusLine(JsonParser p) {
        if (!StreamingJson.enterObject(p)) {
            return new StatusLine.Other();
        }
        Optional<String> type = Optional.empty();
        Optional<String> command = Optional.empty();
        for (String key = p.nextName(); key != null; key = p.nextName()) {
            p.nextToken();
            switch (key) {
                case "type" -> type = StreamingJson.string(p);
                case "command" -> command = StreamingJson.string(p);
                default -> p.skipChildren();
            }
        }
        return type.equals(Optional.of("command")) && command.isPresent()
                ? new StatusLine.Command(command.get())
                : new StatusLine.Other();
    }

    /**
     * {@code statusLine}({@code type: command}, {@code command})을 더한 글. 비었으면 {@code statusLine} 만 든 새 글. 이미 {@code statusLine}
     * 이 있거나 올바른 JSON 객체가 아니면 empty — 기존 값을 바꾸지 않는다.
     */
    static Optional<String> withStatusLine(String text, String command) {
        Objects.requireNonNull(command, "command");
        if (!statusLine(text).equals(Optional.of(new StatusLine.Missing()))) {
            return Optional.empty();
        }
        if (text.isBlank()) {
            return Optional.of(UsageScripts.settings(command));
        }
        // 엄격한 JSON 이라 맨 위 객체는 첫 '{' 에서 시작해 마지막 '}' 에서 끝나고 그 밖에는 공백뿐이다
        int open = text.indexOf('{');
        int close = text.lastIndexOf('}');
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        String quoted = JSON.writeValueAsString(command);
        int lastValueEnd = lastNonBlank(text, close) + 1;
        if (lastValueEnd == open + 1) {
            // 빈 객체 — 두 칸 들여쓰기로 연다
            String member = member(quoted, DEFAULT_UNIT, newline);
            return Optional.of(
                    text.substring(0, open + 1) + newline + DEFAULT_UNIT + member + newline + text.substring(close));
        }
        int firstKey = text.indexOf('"', open);
        String between = text.substring(open + 1, firstKey);
        if (!between.contains("\n")) {
            String member = "\"" + KEY + "\": {\"type\": \"command\", \"command\": " + quoted + "}";
            return Optional.of(text.substring(0, lastValueEnd) + ", " + member + text.substring(lastValueEnd));
        }
        String unit = between.substring(between.lastIndexOf('\n') + 1);
        if (unit.isEmpty()) {
            unit = DEFAULT_UNIT;
        }
        return Optional.of(text.substring(0, lastValueEnd) + "," + newline + unit + member(quoted, unit, newline)
                + text.substring(lastValueEnd));
    }

    private static String member(String quoted, String unit, String newline) {
        String inner = unit + unit;
        return "\"" + KEY + "\": {" + newline
                + inner + "\"type\": \"command\"," + newline
                + inner + "\"command\": " + quoted + newline
                + unit + "}";
    }

    private static int lastNonBlank(String text, int before) {
        int at = before - 1;
        while (at >= 0 && Character.isWhitespace(text.charAt(at))) {
            at--;
        }
        return at;
    }

    // ---- 스크립트 ----

    /** 그 사용률 파일로 남기는 줄이 이미 있는가 — 경로 원문 또는 그 셸의 따옴표 모양으로 찾는다. */
    static boolean hasLine(String script, String usageFile) {
        return mentions(script, usageFile);
    }

    /** 그 폴더에 대화별 컨텍스트를 남기는 줄이 이미 있는가(#376) — {@link #hasLine} 과 같은 방식. */
    static boolean hasContextLine(String script, String contextDir) {
        return mentions(script, contextDir);
    }

    /**
     * 연결됨 — 사용률 · 컨텍스트 두 줄이 다 있다(#376). #390 의 옛 연결(사용률 줄만)은 아니다: 빠진 줄을 {@link #withLines} 로 더한다. 사용자가 고친
     * 줄도 그 경로가 있으면 있는 것으로 보고 건드리지 않는다.
     */
    static boolean connected(String script, String usageFile, String contextDir) {
        return hasLine(script, usageFile) && hasContextLine(script, contextDir);
    }

    private static boolean mentions(String script, String path) {
        return script.contains(path)
                || script.contains(UsageScripts.bashQuote(path))
                || script.contains(UsageScripts.powerShellQuote(path));
    }

    /**
     * 입력을 읽는 첫 줄 바로 다음에 <b>빠진</b> 줄(사용률 · 컨텍스트 순)을 넣은 글. 있던 줄 · 다른 글자는 그대로다 — 옛 연결(#390)은 컨텍스트 줄만
     * 더해진다(#376). 입력 줄이 없으면 empty. 빠진 줄이 없으면 그대로. 줄바꿈은 그 파일의 것을 쓴다.
     */
    static Optional<String> withLines(String script, Shell shell, String usageFile, String contextDir) {
        String newline = script.contains("\r\n") ? "\r\n" : "\n";
        int start = 0;
        while (start <= script.length()) {
            int end = script.indexOf('\n', start);
            int lineEnd = end < 0 ? script.length() : end;
            String line = script.substring(start, lineEnd);
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            Optional<String> variable = inputVariable(line, shell);
            if (variable.isPresent()) {
                List<String> missing = new ArrayList<>();
                if (!hasLine(script, usageFile)) {
                    missing.add(
                            switch (shell) {
                                case BASH -> UsageScripts.bashLine(usageFile, variable.get());
                                case POWERSHELL -> UsageScripts.powerShellLine(usageFile, variable.get());
                            });
                }
                if (!hasContextLine(script, contextDir)) {
                    missing.add(
                            switch (shell) {
                                case BASH -> UsageScripts.bashContextLine(contextDir, variable.get());
                                case POWERSHELL -> UsageScripts.powerShellContextLine(contextDir, variable.get());
                            });
                }
                if (missing.isEmpty()) {
                    return Optional.of(script);
                }
                String added = String.join(newline, missing);
                return Optional.of(
                        end < 0
                                ? script + newline + added
                                : script.substring(0, end + 1) + added + newline + script.substring(end + 1));
            }
            if (end < 0) {
                break;
            }
            start = end + 1;
        }
        return Optional.empty();
    }

    private static Optional<String> inputVariable(String line, Shell shell) {
        return switch (shell) {
            case BASH -> {
                Matcher matcher = BASH_INPUT.matcher(line);
                yield matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
            }
            case POWERSHELL -> {
                Matcher matcher = POWERSHELL_INPUT.matcher(line);
                String source = matcher.matches() ? matcher.group(2).toLowerCase(Locale.ROOT) : "";
                yield source.contains("$input") || source.contains("readtoend()")
                        ? Optional.of(matcher.group(1))
                        : Optional.empty();
            }
        };
    }

    /** 스크립트 언어: 확장자({@code .sh} · {@code .bash} · {@code .ps1}) 먼저, 없으면 첫 줄 {@code #!} 의 sh 계열. 모르면 empty. */
    static Optional<Shell> shellOf(String fileName, String script) {
        String name = fileName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".sh") || name.endsWith(".bash")) {
            return Optional.of(Shell.BASH);
        }
        if (name.endsWith(".ps1")) {
            return Optional.of(Shell.POWERSHELL);
        }
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            return Optional.empty();
        }
        String first = script.lines().findFirst().orElse("").strip();
        if (first.startsWith("#!") && first.matches("#!.*\\b(?:bash|sh|zsh|dash)\\b.*")) {
            return Optional.of(Shell.BASH);
        }
        return Optional.empty();
    }
}
