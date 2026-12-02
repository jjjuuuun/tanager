package tanager.ui.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;
import tanager.ui.i18n.Msg;
import tanager.ui.settings.ShellExecutableView.Mark;

/** 셸 실행 파일 칸의 글자와 표시(#328). */
class ShellExecutableViewTest {
    private static final Optional<String> AUTO = Optional.of("C:\\Windows\\System32\\cmd.exe");
    private static final Optional<String> CHOSEN = Optional.of("D:\\x\\cmd.exe");
    private static final Optional<String> NONE = Optional.empty();

    private static ShellExecutable cmd(Optional<String> used, Optional<String> unusable, Optional<String> version) {
        return new ShellExecutable(ShellTool.CMD, used, AUTO, unusable, version);
    }

    private static ShellExecutableView view(Optional<String> chosen, boolean unsaved, ShellExecutable now) {
        return ShellExecutableView.of(chosen, unsaved, Optional.of(now));
    }

    @Test
    @DisplayName("자동으로 찾은 파일은 그 경로를 그대로 보이고 ✓, 툴팁은 버전이다")
    void automatic() {
        ShellExecutableView view = view(NONE, false, cmd(AUTO, NONE, Optional.of("10.0.26100")));

        assertThat(view.text()).isEqualTo(AUTO.get());
        assertThat(view.mark()).isEqualTo(Mark.CONNECTED);
        assertThat(view.tip()).isEqualTo(Msg.SETTINGS_WINDOW_VERSION_CMD.text("10.0.26100"));
    }

    @Test
    @DisplayName("버전을 읽지 못하면 툴팁은 '연결됨' 이다")
    void connectedWithoutVersion() {
        assertThat(view(CHOSEN, false, cmd(CHOSEN, NONE, NONE)))
                .isEqualTo(new ShellExecutableView(
                        CHOSEN.get(),
                        Mark.CONNECTED,
                        Msg.SETTINGS_WINDOW_SHELL_CONNECTED.text(),
                        Msg.SETTINGS_WINDOW_SHELL_NOT_FOUND.text()));
    }

    @Test
    @DisplayName("지정한 파일을 쓸 수 없으면 대신 쓰는 경로를 보이고 ⚠, 툴팁에 지정한 경로가 있다")
    void substituted() {
        ShellExecutableView view = view(CHOSEN, false, cmd(AUTO, CHOSEN, NONE));

        assertThat(view.text()).isEqualTo(AUTO.get());
        assertThat(view.mark()).isEqualTo(Mark.SUBSTITUTED);
        assertThat(view.tip()).isEqualTo(Msg.SETTINGS_WINDOW_SHELL_SUBSTITUTED.text(CHOSEN.get()));
    }

    @Test
    @DisplayName("찾지 못했으면 칸은 비고 안내만 보인다")
    void notFound() {
        ShellExecutable git = new ShellExecutable(ShellTool.GIT_BASH, NONE, NONE, NONE, NONE);

        assertThat(view(NONE, false, git))
                .isEqualTo(new ShellExecutableView("", Mark.NONE, "", Msg.SETTINGS_WINDOW_SHELL_NOT_FOUND.text()));
    }

    @Test
    @DisplayName("저장하지 않은 경로는 아직 연결된 것이 아니라 표시하지 않고, 자동으로 되돌리면 자동 경로를 보인다")
    void unsaved() {
        assertThat(view(CHOSEN, true, cmd(AUTO, NONE, NONE)).mark()).isEqualTo(Mark.NONE);
        assertThat(view(CHOSEN, true, cmd(AUTO, NONE, NONE)).text()).isEqualTo(CHOSEN.get());
        assertThat(view(NONE, true, cmd(CHOSEN, NONE, NONE)).text()).isEqualTo(AUTO.get());
        assertThat(view(NONE, true, cmd(CHOSEN, NONE, NONE)).mark()).isEqualTo(Mark.NONE);
    }

    @Test
    @DisplayName("저장한 뒤 연결 상태를 다시 읽기 전에는 옛 파일에 ✓ 를 보이지 않는다")
    void staleState() {
        assertThat(view(CHOSEN, false, cmd(AUTO, NONE, NONE)).mark()).isEqualTo(Mark.NONE);
        assertThat(ShellExecutableView.of(CHOSEN, false, Optional.empty()).mark())
                .isEqualTo(Mark.NONE);
    }
}
