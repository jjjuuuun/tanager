package tanager.ui.settings;

import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;
import tanager.ui.i18n.Msg;

/**
 * 셸 실행 파일 칸에 보일 것(#328, 순수 계산).
 *
 * @param text 칸의 글자 — 지금 연결된 경로. 저장하지 않은 변경이 있으면 저장할 경로다
 * @param mark 칸 끝 표시
 * @param tip 표시의 툴팁. 표시가 없으면 빈 글자
 * @param placeholder 칸이 비었을 때의 안내
 */
record ShellExecutableView(String text, Mark mark, String tip, String placeholder) {
    /** 칸 끝 표시. */
    enum Mark {
        NONE,
        /** ✓ 이 파일에 연결됨. */
        CONNECTED,
        /** ⚠ 지정한 파일을 쓸 수 없어 자동으로 찾은 파일을 쓴다. */
        SUBSTITUTED
    }

    ShellExecutableView {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(mark, "mark");
        Objects.requireNonNull(tip, "tip");
        Objects.requireNonNull(placeholder, "placeholder");
    }

    /**
     * @param chosen 창 안에서 지정한 경로. 비면 자동
     * @param unsaved 저장하지 않은 변경인가 — 아직 그 파일에 연결된 것이 아니라 표시하지 않는다
     * @param now 지금 연결된 파일. 아직 모르면 비어 있다
     */
    static ShellExecutableView of(Optional<String> chosen, boolean unsaved, Optional<ShellExecutable> now) {
        if (now.isEmpty()) {
            return plain(chosen.orElse(""), Msg.SETTINGS_WINDOW_SHELLS_LOADING.text());
        }
        ShellExecutable executable = now.get();
        String automatic = executable.automatic().orElse("");
        if (unsaved) {
            return plain(chosen.orElse(automatic), notFound());
        }
        if (chosen.isPresent() && executable.unusable().equals(chosen)) {
            String tip = executable.used().isPresent()
                    ? Msg.SETTINGS_WINDOW_SHELL_SUBSTITUTED.text(chosen.get())
                    : Msg.SETTINGS_WINDOW_SHELL_UNUSABLE.text(chosen.get());
            return new ShellExecutableView(automatic, Mark.SUBSTITUTED, tip, notFound());
        }
        String text = chosen.orElse(automatic);
        // 설정만 먼저 바뀌고 연결 상태를 다시 읽는 중이면 표시하지 않는다
        boolean connected = !text.isEmpty() && executable.used().equals(Optional.of(text.strip()));
        return connected
                ? new ShellExecutableView(text, Mark.CONNECTED, connectedTip(executable), notFound())
                : plain(text, notFound());
    }

    /** 지정할 수 없는 파일을 칸에 알리는 글자. */
    static String problem(ExecutableProblem problem, ShellTool tool, String path) {
        return switch (problem) {
            case NOT_FOUND -> Msg.SETTINGS_WINDOW_SHELL_NO_FILE.text(path);
            case WRONG_FILE -> Msg.SETTINGS_WINDOW_SHELL_WRONG_FILE.text(tool.fileName());
        };
    }

    private static ShellExecutableView plain(String text, String placeholder) {
        return new ShellExecutableView(text, Mark.NONE, "", placeholder);
    }

    private static String notFound() {
        return Msg.SETTINGS_WINDOW_SHELL_NOT_FOUND.text();
    }

    private static String connectedTip(ShellExecutable executable) {
        return executable
                .version()
                .map(version -> switch (executable.tool()) {
                    case WSL -> Msg.SETTINGS_WINDOW_VERSION_WSL.text(version);
                    case POWERSHELL -> Msg.SETTINGS_WINDOW_VERSION_POWERSHELL.text(version);
                    case CMD -> Msg.SETTINGS_WINDOW_VERSION_CMD.text(version);
                    case GIT_BASH -> Msg.SETTINGS_WINDOW_VERSION_GIT.text(version);
                })
                .orElseGet(Msg.SETTINGS_WINDOW_SHELL_CONNECTED::text);
    }
}
