package tanager.ui.chrome;

import java.util.Objects;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.KeyHelp;
import tanager.ui.keys.Keymap;

/** 패널 토글 ◧ ◨ 의 모양 판정(#273, ADR-0006 개정 창 구성 A "패널 토글"). 켜짐 = 패널 쪽을 채운 아이콘 + select 바탕, 꺼짐 = 윤곽선만. */
public final class PanelToggle {
    /** 어느 패널의 토글인가. */
    public enum Side {
        /** 왼쪽 사이드바(작업 폴더). */
        SIDEBAR,
        /** 오른쪽 도구함. */
        TOOLKIT
    }

    /**
     * 그릴 모양.
     *
     * @param filled 패널 쪽을 채워 그리고 select 바탕을 깐다(켜짐)
     * @param tooltip 누르면 할 일 + 지금 키
     */
    public record Look(boolean filled, String tooltip) {
        public Look {
            Objects.requireNonNull(tooltip, "tooltip");
        }
    }

    private PanelToggle() {}

    /** {@code side} 패널이 {@code shown} 일 때의 모양. 툴팁은 누르면 할 일이다(보이면 "숨기기"). */
    public static Look look(Side side, boolean shown, Keymap keymap) {
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(keymap, "keymap");
        return switch (side) {
            case SIDEBAR ->
                new Look(
                        shown,
                        KeyHelp.withKey(
                                keymap,
                                (shown ? Msg.CHROME_SIDEBAR_HIDE : Msg.CHROME_SIDEBAR_SHOW).text(),
                                new KeyAction.ToggleSidebar()));
            case TOOLKIT ->
                new Look(
                        shown,
                        KeyHelp.withKey(
                                keymap,
                                (shown ? Msg.CHROME_TOOLKIT_HIDE : Msg.CHROME_TOOLKIT_SHOW).text(),
                                new KeyAction.ToggleToolkit()));
        };
    }
}
