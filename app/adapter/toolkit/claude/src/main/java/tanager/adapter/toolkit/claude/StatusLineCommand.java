package tanager.adapter.toolkit.claude;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tanager.domain.history.OsFamily;

/**
 * Claude Code {@code statusLine.command} 가 스크립트 파일 하나를 부르는지(#390, 순수). 사용률 자동 연결은 그 스크립트에 한 줄을 더할 뿐 명령은 바꾸지
 * 않으므로, 확실히 읽을 수 있는 모양만 스크립트로 보고 나머지는 모두 인라인(안내만)이다.
 *
 * <p>문법은 bash 를 따른다 — Claude Code 는 명령을 셸로 돌리고, Windows 에서도 Git Bash 가 있으면 Git Bash 로 돈다(공식 문서 statusline
 * "Windows configuration", 2026-12-04 확인). 그래서 Windows 경로의 역슬래시는 따옴표 · 공백 · {@code $} 앞이 아니면 글자로 둔다.
 */
sealed interface StatusLineCommand {

    /** 스크립트 파일 하나 — 경로는 그 환경의 절대 경로 원문이다. */
    record Script(String path, Interpreter interpreter) implements StatusLineCommand {
        public Script {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(interpreter, "interpreter");
        }
    }

    /** 스크립트 파일 하나가 아니다(파이프 · 치환 · 인자 · 모르는 변수 · 상대 경로 …) — 고치지 않는다. */
    record Inline() implements StatusLineCommand {}

    /** 스크립트를 부르는 방법. */
    enum Interpreter {
        /** 파일을 바로 실행한다 — 언어는 확장자 · {@code #!} 로 정한다. */
        DIRECT,
        /** bash · sh · zsh · dash 로. */
        BASH,
        /** powershell · pwsh {@code -File} 로. */
        POWERSHELL,
        /** 다른 해석기(node · python …) — 한 줄을 넣을 줄 모른다. */
        OTHER
    }

    /**
     * @param family 명령이 도는 환경의 OS 계열 — 절대 경로 모양과 Git Bash 의 {@code /c/…} 를 정한다
     * @param variables 펼칠 수 있는 변수(이름 → 그 환경의 값). {@code HOME} 은 {@code ~} 에도 쓴다. 모르는 변수가 있으면 인라인이다
     */
    static StatusLineCommand parse(String command, OsFamily family, Map<String, String> variables) {
        return Parser.parse(command, family, variables);
    }

    /** 판정. 낱말 나누기는 bash 중 스크립트 경로에 필요한 만큼이고, 펼칠 수 없는 것이 있으면 인라인이다. */
    final class Parser {
        private static final String METACHARACTERS = "|&;<>()`";
        private static final String ESCAPABLE = "'\"$\\ `";
        private static final Set<String> SHELLS = Set.of("bash", "sh", "zsh", "dash");
        private static final Set<String> POWERSHELLS = Set.of("powershell", "pwsh");
        private static final Set<String> POWERSHELL_FLAGS = Set.of("-noprofile", "-nologo", "-noninteractive");
        private static final Set<String> POWERSHELL_POLICY = Set.of("-executionpolicy", "-ep");
        private static final Set<String> POWERSHELL_FILE = Set.of("-file", "-f");
        private static final Pattern VARIABLE =
                Pattern.compile("\\$(?:\\{([A-Za-z_][A-Za-z0-9_]*)}|([A-Za-z_][A-Za-z0-9_]*))");
        private static final Pattern PERCENT_VARIABLE = Pattern.compile("%([A-Za-z_][A-Za-z0-9_]*)%");
        private static final Pattern GIT_BASH_DRIVE = Pattern.compile("^/([A-Za-z])(/.*)?$");
        private static final Pattern WINDOWS_ABSOLUTE = Pattern.compile("^(?:[A-Za-z]:[\\\\/]|\\\\\\\\).*");

        private Parser() {}

        static StatusLineCommand parse(String command, OsFamily family, Map<String, String> variables) {
            Objects.requireNonNull(command, "command");
            Objects.requireNonNull(family, "family");
            Optional<List<String>> words = split(command, family, variables);
            if (words.isEmpty() || words.get().isEmpty()) {
                return new Inline();
            }
            List<String> rest = new ArrayList<>(words.get());
            if (rest.size() > 1 && name(rest.getFirst()).equals("env")) {
                rest.removeFirst();
            }
            String first = name(rest.getFirst());
            Optional<Script> script;
            if (rest.size() == 1) {
                script = Optional.of(new Script(rest.getFirst(), Interpreter.DIRECT));
            } else if (SHELLS.contains(first)) {
                script = rest.size() == 2 ? Optional.of(new Script(rest.get(1), Interpreter.BASH)) : Optional.empty();
            } else if (POWERSHELLS.contains(first)) {
                script = powerShell(rest.subList(1, rest.size()));
            } else {
                script = rest.size() == 2 && rest.get(1).matches(".*[/\\\\].*")
                        ? Optional.of(new Script(rest.get(1), Interpreter.OTHER))
                        : Optional.empty();
            }
            return script.filter(s -> absolute(s.path(), family))
                    .<StatusLineCommand>map(s -> s)
                    .orElse(new Inline());
        }

        // 실행 파일 이름(폴더 · .exe 를 뗀 소문자)
        private static String name(String word) {
            String last = word.substring(Math.max(word.lastIndexOf('/'), word.lastIndexOf('\\')) + 1)
                    .toLowerCase(Locale.ROOT);
            return last.endsWith(".exe") ? last.substring(0, last.length() - 4) : last;
        }

        // powershell [-NoProfile] [-NoLogo] [-NonInteractive] [-ExecutionPolicy X] -File <경로> — 스크립트 인자가 있으면 인라인
        private static Optional<Script> powerShell(List<String> args) {
            Optional<String> file = Optional.empty();
            for (int i = 0; i < args.size(); i++) {
                String arg = args.get(i).toLowerCase(Locale.ROOT);
                if (POWERSHELL_FLAGS.contains(arg)) {
                    continue;
                }
                if (POWERSHELL_POLICY.contains(arg) && i + 1 < args.size()) {
                    i++;
                    continue;
                }
                if (POWERSHELL_FILE.contains(arg) && i + 2 == args.size()) {
                    file = Optional.of(args.get(i + 1));
                    break;
                }
                return Optional.empty();
            }
            return file.map(path -> new Script(path, Interpreter.POWERSHELL));
        }

        private static boolean absolute(String path, OsFamily family) {
            return switch (family) {
                case WINDOWS -> WINDOWS_ABSOLUTE.matcher(path).matches();
                case LINUX, MACOS -> path.startsWith("/");
            };
        }

        static Optional<List<String>> split(String command, OsFamily family, Map<String, String> variables) {
            List<String> words = new ArrayList<>();
            StringBuilder word = new StringBuilder();
            boolean inWord = false;
            int i = 0;
            while (i < command.length()) {
                char c = command.charAt(i);
                if (Character.isWhitespace(c)) {
                    if (inWord) {
                        words.add(word.toString());
                        word.setLength(0);
                        inWord = false;
                    }
                    i++;
                } else if (METACHARACTERS.indexOf(c) >= 0) {
                    return Optional.empty();
                } else if (c == '\'') {
                    int close = command.indexOf('\'', i + 1);
                    if (close < 0) {
                        return Optional.empty();
                    }
                    word.append(command, i + 1, close);
                    inWord = true;
                    i = close + 1;
                } else if (c == '"') {
                    int close = closingQuote(command, i + 1);
                    if (close < 0) {
                        return Optional.empty();
                    }
                    Optional<String> inside = expand(unescape(command.substring(i + 1, close)), variables);
                    if (inside.isEmpty()) {
                        return Optional.empty();
                    }
                    word.append(inside.get());
                    inWord = true;
                    i = close + 1;
                } else if (c == '\\' && i + 1 < command.length() && ESCAPABLE.indexOf(command.charAt(i + 1)) >= 0) {
                    word.append(command.charAt(i + 1));
                    inWord = true;
                    i += 2;
                } else {
                    int end = i;
                    while (end < command.length()
                            && !Character.isWhitespace(command.charAt(end))
                            && "'\"".indexOf(command.charAt(end)) < 0
                            && METACHARACTERS.indexOf(command.charAt(end)) < 0
                            && !(command.charAt(end) == '\\'
                                    && end + 1 < command.length()
                                    && ESCAPABLE.indexOf(command.charAt(end + 1)) >= 0)) {
                        end++;
                    }
                    String bare = command.substring(i, end);
                    if (!inWord) {
                        bare = tilde(bare, variables);
                    }
                    Optional<String> expanded =
                            expand(bare, variables).flatMap(text -> percent(text, family, variables));
                    if (expanded.isEmpty()) {
                        return Optional.empty();
                    }
                    word.append(expanded.get());
                    inWord = true;
                    i = end;
                }
            }
            if (inWord) {
                words.add(word.toString());
            }
            List<String> converted = new ArrayList<>();
            for (String each : words) {
                converted.add(gitBashDrive(each, family));
            }
            return Optional.of(converted);
        }

        // 역슬래시로 감추지 않은 닫는 큰따옴표
        private static int closingQuote(String command, int from) {
            for (int i = from; i < command.length(); i++) {
                char c = command.charAt(i);
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    return i;
                }
            }
            return -1;
        }

        // 큰따옴표 안: \" \\ \$ \` 만 푼다(bash). $( 는 치환이라 펼치지 않는다 — expand 가 막는다
        private static String unescape(String text) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\\' && i + 1 < text.length() && "\"\\$`".indexOf(text.charAt(i + 1)) >= 0) {
                    out.append(text.charAt(++i));
                } else {
                    out.append(c);
                }
            }
            return out.toString();
        }

        private static String tilde(String bare, Map<String, String> variables) {
            String home = variables.get("HOME");
            if (home == null || !bare.startsWith("~")) {
                return bare;
            }
            if (bare.equals("~") || bare.startsWith("~/")) {
                return "${HOME}" + bare.substring(1);
            }
            return bare;
        }

        // $NAME · ${NAME} 를 펼친다. 모르는 변수 · $( · $1 같은 나머지 $ 가 있으면 empty
        private static Optional<String> expand(String text, Map<String, String> variables) {
            StringBuilder out = new StringBuilder();
            Matcher matcher = VARIABLE.matcher(text);
            int at = 0;
            while (matcher.find()) {
                String plain = text.substring(at, matcher.start());
                String value = variables.get(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
                if (plain.indexOf('$') >= 0 || value == null) {
                    return Optional.empty();
                }
                out.append(plain).append(value);
                at = matcher.end();
            }
            String tail = text.substring(at);
            return tail.indexOf('$') >= 0
                    ? Optional.empty()
                    : Optional.of(out.append(tail).toString());
        }

        // %USERPROFILE% 같은 cmd 변수 — Windows 에서 Git Bash 가 없어 PowerShell · cmd 로 돌 때. 홈만 안다
        private static Optional<String> percent(String text, OsFamily family, Map<String, String> variables) {
            if (family != OsFamily.WINDOWS) {
                return Optional.of(text);
            }
            StringBuilder out = new StringBuilder();
            Matcher matcher = PERCENT_VARIABLE.matcher(text);
            int at = 0;
            while (matcher.find()) {
                String name = matcher.group(1).toUpperCase(Locale.ROOT);
                String value = name.equals("USERPROFILE") ? variables.get("HOME") : variables.get(name);
                if (value == null) {
                    return Optional.empty();
                }
                out.append(text, at, matcher.start()).append(value);
                at = matcher.end();
            }
            return Optional.of(out.append(text.substring(at)).toString());
        }

        // Git Bash 의 /c/Users/… → C:/Users/…
        private static String gitBashDrive(String word, OsFamily family) {
            if (family != OsFamily.WINDOWS) {
                return word;
            }
            Matcher matcher = GIT_BASH_DRIVE.matcher(word);
            if (!matcher.matches()) {
                return word;
            }
            String rest = matcher.group(2) == null ? "/" : matcher.group(2);
            return matcher.group(1).toUpperCase(Locale.ROOT) + ":" + rest;
        }
    }
}
