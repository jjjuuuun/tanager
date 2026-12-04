package tanager.domain.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

/** 셸이 한 인수로 읽게 감싸기 · 셸 형식 경로(#384). 규칙은 이 표가 고정한다. */
class ShellWordsTest {
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    private static final ShellEnvironment UBUNTU = new ShellEnvironment.Wsl("Ubuntu");

    static Stream<Arguments> quoting() {
        return Stream.of(
                // bash · zsh · Git Bash: 안전 문자만이면 그대로, 아니면 작은따옴표(안의 ' 는 '\'')
                arguments(ShellKind.BASH, "/mnt/c/Users/me/a.txt", "/mnt/c/Users/me/a.txt"),
                arguments(ShellKind.BASH, "/mnt/c/my docs/b.txt", "'/mnt/c/my docs/b.txt'"),
                arguments(ShellKind.BASH, "/mnt/c/it's/a", "'/mnt/c/it'\\''s/a'"),
                arguments(ShellKind.BASH, "/mnt/c/$HOME/a", "'/mnt/c/$HOME/a'"),
                arguments(ShellKind.BASH, "/mnt/c/a`b`", "'/mnt/c/a`b`'"),
                arguments(ShellKind.BASH, "/mnt/c/a&b(1)!", "'/mnt/c/a&b(1)!'"),
                arguments(ShellKind.BASH, "/mnt/c/~a/*.txt", "'/mnt/c/~a/*.txt'"),
                arguments(ShellKind.BASH, "/mnt/c/a=b", "'/mnt/c/a=b'"),
                arguments(ShellKind.BASH, "/mnt/c/a\\b", "'/mnt/c/a\\b'"),
                arguments(ShellKind.BASH, "/mnt/c/v1.2_x-y+z@w%,:", "/mnt/c/v1.2_x-y+z@w%,:"),
                arguments(ShellKind.BASH, "/mnt/c/문서/보고서.txt", "/mnt/c/문서/보고서.txt"),
                arguments(ShellKind.BASH, "/mnt/c/a\u3000b", "'/mnt/c/a\u3000b'"),
                arguments(ShellKind.BASH, "", "''"),
                arguments(ShellKind.ZSH, "/home/me/my docs", "'/home/me/my docs'"),
                arguments(ShellKind.GIT_BASH, "/c/my docs/b.txt", "'/c/my docs/b.txt'"),
                // PowerShell 5.1: 작은따옴표(' 와 둥근 작은따옴표 ‘ ’ ‚ ‛ 는 두 번), $ · ` 는 그 안에서 글자 그대로
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\Users\\me\\a.txt", "C:\\Users\\me\\a.txt"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\my docs\\b.txt", "'C:\\my docs\\b.txt'"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\it's\\a", "'C:\\it''s\\a'"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\it’s\\a", "'C:\\it’’s\\a'"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\$x\\a", "'C:\\$x\\a'"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "\\\\wsl$\\Ubuntu\\a", "'\\\\wsl$\\Ubuntu\\a'"),
                arguments(
                        ShellKind.WINDOWS_POWERSHELL,
                        "C:\\a\u201Ab\u201Bc\u2018d",
                        "'C:\\a\u201A\u201Ab\u201B\u201Bc\u2018\u2018d'"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\a`b", "'C:\\a`b'"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\a&b;c,d{e}(f)@g#h", "'C:\\a&b;c,d{e}(f)@g#h'"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\a[1].txt", "'C:\\a[1].txt'"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "\\\\server\\share\\a", "\\\\server\\share\\a"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "C:\\문서\\a.txt", "C:\\문서\\a.txt"),
                arguments(ShellKind.WINDOWS_POWERSHELL, "", "''"),
                // cmd: 공백 · & ( ) [ ] { } ^ = ; ! ' + , ` ~ % 가 있으면 큰따옴표(Windows 파일 이름에는 " 가 없다)
                arguments(ShellKind.CMD, "C:\\Users\\me\\a.txt", "C:\\Users\\me\\a.txt"),
                arguments(ShellKind.CMD, "C:\\my docs\\b.txt", "\"C:\\my docs\\b.txt\""),
                arguments(ShellKind.CMD, "C:\\a&b", "\"C:\\a&b\""),
                arguments(ShellKind.CMD, "C:\\a^b", "\"C:\\a^b\""),
                arguments(ShellKind.CMD, "C:\\100%\\a", "\"C:\\100%\\a\""),
                arguments(ShellKind.CMD, "C:\\a(1)", "\"C:\\a(1)\""),
                arguments(ShellKind.CMD, "C:\\it's", "\"C:\\it's\""),
                arguments(ShellKind.CMD, "C:\\a,b;c=d!e+f`g~h", "\"C:\\a,b;c=d!e+f`g~h\""),
                arguments(ShellKind.CMD, "C:\\문서\\a.txt", "C:\\문서\\a.txt"),
                arguments(ShellKind.CMD, "C:\\a\u3000b\u00A0c", "\"C:\\a\u3000b\u00A0c\""),
                arguments(ShellKind.CMD, "", "\"\""));
    }

    @ParameterizedTest(name = "{0}: {1} → {2}")
    @MethodSource("quoting")
    @DisplayName("셸마다 한 인수로 읽히게 감싼다 — 필요할 때만")
    void quote(ShellKind kind, String text, String expected) {
        // when · then
        assertThat(ShellWords.quote(kind, text)).isEqualTo(expected);
    }

    static Stream<Arguments> paths() {
        return Stream.of(
                arguments(ShellKind.BASH, UBUNTU, "/mnt/c/Users/me/a.txt", "/mnt/c/Users/me/a.txt"),
                arguments(ShellKind.WINDOWS_POWERSHELL, WINDOWS, "C:\\Users\\me\\a.txt", "C:\\Users\\me\\a.txt"),
                arguments(ShellKind.CMD, WINDOWS, "C:\\Users\\me\\a.txt", "C:\\Users\\me\\a.txt"),
                // Git Bash(MSYS)는 드라이브를 /c 로 쓴다 — Windows Terminal 의 msys2 경로 변환과 같다
                arguments(ShellKind.GIT_BASH, WINDOWS, "C:\\Users\\me\\a.txt", "/c/Users/me/a.txt"),
                arguments(ShellKind.GIT_BASH, WINDOWS, "D:\\", "/d"),
                arguments(ShellKind.GIT_BASH, WINDOWS, "\\\\host\\share", "//host/share"),
                arguments(
                        ShellKind.GIT_BASH,
                        WINDOWS,
                        "\\\\wsl.localhost\\Ubuntu\\home\\me",
                        "//wsl.localhost/Ubuntu/home/me"),
                // Git Bash 창이라도 WSL 경로를 받으면 그대로 둔다(셸 형식으로 바꿀 수 없는 경로)
                arguments(ShellKind.GIT_BASH, UBUNTU, "/home/me", "/home/me"));
    }

    @ParameterizedTest(name = "{0}: {2} → {3}")
    @MethodSource("paths")
    @DisplayName("경로를 그 셸이 쓰는 형식의 글자로")
    void pathText(ShellKind kind, ShellEnvironment env, String raw, String expected) {
        // given
        WorkspacePath path = WorkspacePath.of(env, raw).value().orElseThrow();

        // when · then
        assertThat(ShellWords.pathText(kind, path)).isEqualTo(expected);
    }

    @Test
    @DisplayName("여러 낱말은 하나씩 감싸 공백으로 잇는다")
    void joinQuotesEachAndJoinsWithSpace() {
        // when
        String line = ShellWords.join(ShellKind.BASH, List.of("/mnt/c/a.txt", "/mnt/c/my docs/b.txt"));

        // then
        assertThat(line).isEqualTo("/mnt/c/a.txt '/mnt/c/my docs/b.txt'");
    }

    @Test
    @DisplayName("낱말이 없으면 빈 글자")
    void joinOfNothingIsEmpty() {
        // when · then
        assertThat(ShellWords.join(ShellKind.CMD, List.of())).isEmpty();
    }

    static Stream<Arguments> controls() {
        List<String> words =
                List.of("/mnt/c/a\nb", "/mnt/c/a\u001b[201~b", "/mnt/c/a\u0003b", "/mnt/c/a\u007fb", "/mnt/c/a\u009bb");
        return Stream.of(ShellKind.values()).flatMap(kind -> words.stream().map(word -> arguments(kind, word)));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("controls")
    @DisplayName("제어 문자(C0 · DEL · C1)가 든 낱말은 넣지 않는다 — 셸에 키로 읽히거나 붙여넣기 끝 표시를 꾸밀 수 있다")
    void wordsWithControlCharactersAreLeftOut(ShellKind kind, String word) {
        // when
        String line = ShellWords.join(kind, List.of(word, "/mnt/c/ok"));

        // then
        assertThat(ShellWords.typeable(word)).isFalse();
        assertThat(line).isEqualTo(ShellWords.quote(kind, "/mnt/c/ok"));
        assertThat(line.codePoints()).noneMatch(c -> Character.getType(c) == Character.CONTROL);
        assertThat(ShellWords.join(kind, List.of(word))).isEmpty();
    }

    @Test
    @DisplayName("제어 문자가 없으면 넣을 수 있는 낱말이다(공백 · 한글 · 서식 문자는 감쌀 뿐 빼지 않는다)")
    void typeableWords() {
        // when · then
        assertThat(ShellWords.typeable("/mnt/c/my docs/보고서.txt")).isTrue();
        assertThat(ShellWords.typeable("C:\\a\u3000b\u00A0c")).isTrue();
        assertThat(ShellWords.typeable("")).isTrue();
    }
}
