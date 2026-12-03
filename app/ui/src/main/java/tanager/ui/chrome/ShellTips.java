package tanager.ui.chrome;

import tanager.domain.session.ShellProfile;
import tanager.ui.i18n.Msg;

/** 셸 고르기 목록 · 창 메뉴의 셸 툴팁(#328). */
public final class ShellTips {
    private ShellTips() {}

    /** "연결됨: C:\\…\\bash.exe" — 그 셸이 실제로 띄우는 파일. */
    public static String connected(ShellProfile shell) {
        return Msg.SHELL_CONNECTED.text(shell.launch().executable());
    }
}
