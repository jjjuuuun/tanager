package tanager.ui.chrome;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.Keymap;
import tanager.ui.keys.TabAction;

/**
 * 마지막 창을 닫은 뒤 터미널 자리의 빈 화면 판정(#291). 셸 버튼 줄은 {@link ShellChooser#rows} 를 쓰고, 키 안내는 지금 키 표에서 읽는다 — 키를
 * 바꾸면 바꾼 키, 키를 잃은 동작은 줄을 뺀다.
 */
public final class EmptyScreen {
    /** 키 안내 한 줄: 동작 이름과 그 키. */
    public record Hint(String label, String key) {
        public Hint {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(key, "key");
        }
    }

    // 메뉴 막대와 같은 이름을 쓴다 — 빈 화면에서 본 이름을 메뉴에서도 찾게
    private record Entry(Msg label, KeyAction action) {}

    private static final List<Entry> ENTRIES = List.of(
            new Entry(Msg.MENU_NEW_TAB, new TabAction.New()),
            new Entry(Msg.MENU_NEW_TAB_WITH, new KeyAction.ChooseShell()),
            new Entry(Msg.MENU_PALETTE, new KeyAction.CommandPalette()));

    private EmptyScreen() {}

    /** 새 탭(기본 셸) · 새 탭(셸 고르기) · 명령 팔레트 순의 키 안내. */
    public static List<Hint> hints(Keymap keymap) {
        Objects.requireNonNull(keymap, "keymap");
        List<Hint> hints = new ArrayList<>();
        for (Entry entry : ENTRIES) {
            keymap.keyOf(entry.action())
                    .ifPresent(key -> hints.add(new Hint(entry.label().text(), key)));
        }
        return List.copyOf(hints);
    }
}
