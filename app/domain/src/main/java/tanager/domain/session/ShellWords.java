package tanager.domain.session;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.StringJoiner;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/**
 * 셸에 넣을 낱말을 만든다(순수 함수, #384) — 탐색기에서 복사하거나 끌어 놓은 파일 경로를 그 창의 셸이 한 인수로 읽게 한다. 필요할 때만 감싼다(경로가
 * 그대로 보이게).
 *
 * <ul>
 *   <li>bash · zsh · Git Bash: 안전 문자 밖이 있으면 작은따옴표. 안의 {@code '} 는 {@code '\''}. 작은따옴표 안은 {@code $} ·
 *       {@code `} · {@code \} 도 글자 그대로다.
 *   <li>Windows PowerShell 5.1: 작은따옴표. PowerShell 은 둥근 작은따옴표(U+2018–U+201B)도 작은따옴표로 읽으므로 그것들도 두 번 쓴다.
 *   <li>cmd: {@code cmd /?} 가 꼽는 글자(공백 {@code &()[]{}^=;!'+,`~})와 {@code %} 가 있으면 큰따옴표. Windows 파일 이름에는
 *       {@code "} 가 없다. 큰따옴표 안의 {@code %이름%} 은 cmd 가 여전히 펼친다 — 대화형 cmd 에는 이를 막는 방법이 없다. 지연 확장을
 *       켠 cmd({@code /V:ON})는 큰따옴표 안의 {@code !이름!} 도 펼친다(기본은 꺼짐).
 * </ul>
 *
 * <p>제어 문자(C0 · DEL · C1, {@link Character#CONTROL})가 든 낱말은 넣지 않는다({@link #join} 이 뺀다). 셸에는 키(Enter ·
 * Ctrl+C)로 읽히고, ESC 는 bracketed paste 의 끝 표시({@code ESC[201~})를 꾸며 붙여넣기 밖으로 글자를 낼 수 있다. U+FFFD 같은 글자로
 * 바꾸지 않는 이유: 바꾼 경로는 없는 파일을 가리킨다 — 틀린 경로를 넣느니 빼는 편이 낫다.
 */
public final class ShellWords {
    // bash 가 따옴표 없이 글자 그대로 읽는 ASCII. ~ (앞에서 홈) · = (zsh 의 =명령) · \ 는 뺀다
    private static final String POSIX_SAFE = "_./:@%+,-";
    // PowerShell 이 명령 인수로 글자 그대로 읽는 ASCII
    private static final String POWERSHELL_SAFE = "_.\\:/-";
    // cmd /? 의 "공백이나 다음 특수 문자가 있으면 따옴표" 목록 + 환경 변수 %
    private static final String CMD_SPECIAL = "&()[]{}^=;!'+,`~%";
    // PowerShell 이 작은따옴표로 읽는 글자: ' ‘ ’ ‚ ‛
    private static final String POWERSHELL_SINGLE_QUOTES = "'\u2018\u2019\u201A\u201B";

    private ShellWords() {}

    /** {@code word} 를 셸에 넣을 수 있는가 — 제어 문자(C0 · DEL · C1)가 없다. */
    public static boolean typeable(String word) {
        return Objects.requireNonNull(word, "word")
                .codePoints()
                .noneMatch(c -> Character.getType(c) == Character.CONTROL);
    }

    /**
     * {@code text} 를 {@code kind} 셸이 한 인수로 읽게 감싼다. 감쌀 필요가 없으면 그대로, 빈 글자는 빈 따옴표다.
     *
     * @throws IllegalArgumentException {@code text} 에 제어 문자가 있을 때({@link #typeable} 로 먼저 거른다)
     */
    public static String quote(ShellKind kind, String text) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(text, "text");
        if (!typeable(text)) {
            throw new IllegalArgumentException("제어 문자가 든 낱말은 감쌀 수 없다");
        }
        return switch (kind) {
            case BASH, ZSH, GIT_BASH -> posix(text);
            case WINDOWS_POWERSHELL -> powershell(text);
            case CMD -> cmd(text);
        };
    }

    /**
     * {@code path} 를 {@code kind} 셸이 쓰는 형식의 글자로(감싸지 않는다). Git Bash 는 Windows 경로를 MSYS 형식({@code C:\a} → {@code
     * /c/a}, UNC {@code \\host\share} → {@code //host/share})으로 쓴다. 그 밖은 경로 그대로다.
     */
    public static String pathText(ShellKind kind, WorkspacePath path) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(path, "path");
        if (kind == ShellKind.GIT_BASH && path.env() instanceof ShellEnvironment.Windows) {
            return msys(path);
        }
        return path.path();
    }

    /** 넣을 수 있는 낱말({@link #typeable})마다 {@link #quote} 로 감싸 공백 하나로 잇는다. 그런 낱말이 없으면 빈 글자. */
    public static String join(ShellKind kind, List<String> words) {
        Objects.requireNonNull(kind, "kind");
        StringJoiner line = new StringJoiner(" ");
        for (String word : List.copyOf(words)) {
            if (typeable(word)) {
                line.add(quote(kind, word));
            }
        }
        return line.toString();
    }

    private static String posix(String text) {
        if (!text.isEmpty() && text.codePoints().allMatch(c -> safe(c, POSIX_SAFE))) {
            return text;
        }
        return "'" + text.replace("'", "'\\''") + "'";
    }

    private static String powershell(String text) {
        if (!text.isEmpty() && text.codePoints().allMatch(c -> safe(c, POWERSHELL_SAFE))) {
            return text;
        }
        StringBuilder quoted = new StringBuilder("'");
        text.codePoints().forEach(c -> {
            quoted.appendCodePoint(c);
            if (POWERSHELL_SINGLE_QUOTES.indexOf(c) >= 0) {
                quoted.appendCodePoint(c);
            }
        });
        return quoted.append('\'').toString();
    }

    private static String cmd(String text) {
        boolean plain = !text.isEmpty()
                && text.codePoints()
                        .noneMatch(c -> CMD_SPECIAL.indexOf(c) >= 0
                                || Character.isWhitespace(c)
                                || Character.isSpaceChar(c)
                                || Character.isISOControl(c));
        return plain ? text : "\"" + text + "\"";
    }

    // ASCII 는 영숫자와 extra 만, 그 밖은 글자 · 숫자만 안전하다(공백 · 서식 문자 · 기호는 감싼다)
    private static boolean safe(int c, String extra) {
        if (c < 128) {
            return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || extra.indexOf(c) >= 0;
        }
        return Character.isLetterOrDigit(c);
    }

    private static String msys(WorkspacePath path) {
        String root = path.root();
        String tail = String.join("/", path.segments());
        if (root.startsWith("\\\\")) {
            String unc = "//" + root.substring(2).replace('\\', '/');
            return tail.isEmpty() ? unc : unc + "/" + tail;
        }
        String drive = "/" + root.substring(0, 1).toLowerCase(Locale.ROOT);
        return tail.isEmpty() ? drive : drive + "/" + tail;
    }
}
