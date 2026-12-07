package tanager.ui.notice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 알림 문장에서 경로 하나를 찾는다(#391) — 카드에서 가운데를 줄이고 복사한다. */
class NoticePathsTest {
    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "실행될 수 있는 파일이라 담긴 폴더를 열었다: /tmp/claude-1000/s/x/scratchpad/git_tab2.py"
                        + "|/tmp/claude-1000/s/x/scratchpad/git_tab2.py",
                "설정 파일을 열지 못했다 — 이 경로를 복사해 직접 여세요: C:\\Users\\me\\config.json" + "|C:\\Users\\me\\config.json",
                "폴더 기록용 스크립트를 C:\\x\\y.ps1 에 두지 못했다 (접근 거부)|C:\\x\\y.ps1",
                "폴더를 열 수 없다 (\\\\wsl.localhost\\Ubuntu\\home\\me)|\\\\wsl.localhost\\Ubuntu\\home\\me",
                "Opened the folder: /home/me/a.txt.|/home/me/a.txt",
                "\"/tmp/ab\" 를 열지 못했다|/tmp/ab",
                "D:/work/x 폴더가 없다|D:/work/x",
                "/tmp/x 폴더가 없다|/tmp/x",
                "폴더:/tmp/x 를 열었다|/tmp/x",
                "\u201C/tmp/x\u201D 를 열었다|/tmp/x",
            })
    @DisplayName("문장 속 첫 절대 경로를 찾고 뒤에 붙은 문장 부호는 뺀다")
    void findsFirstAbsolutePath(String text, String path) {
        assertThat(NoticePaths.find(text)).contains(path);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "키 설정에서 a/b 를 함께 써 기본 키를 쓴다",
                "https://example.com/x 에 연결하지 못했다",
                "1/2 단계",
                "경로 없음 / 그냥 문장",
                "/review is a Claude Code command in another environment",
                "start with /, a drive letter or **",
                "no /, \\, . or ..",
                "/tmp 하나뿐인 폴더",
                "C:\\Users\\me\\My Docs\\a.txt 를 열지 못했다",
                "/home/me/my project/src 폴더가 없다",
                "열지 못했다: D:\\Program Files\\x\\y.exe",
                "대화를 이어 할 창을 열지 못했다: C:\\x\\My Docs",
                "C:\\x\\My Project 을(를) 열지 못했다",
                "폴더가 없다: /home/me/my project",
                "Could not open C:\\x\\a.txt in the editor",
                "",
            })
    @DisplayName(
            "절대 경로가 없거나 믿을 수 없으면 비어 있다 — 상대 경로 · 주소 · 분수 · 홀로 선 / · 슬래시 명령 · 폴더 하나, 공백 뒤로 경로 조각이나 한글이 아닌 낱말이 이어져 어디서 끝나는지 모르는 것(복사 단추를 숨긴다)")
    void noPath(String text) {
        assertThat(NoticePaths.find(text)).isEmpty();
    }
}
