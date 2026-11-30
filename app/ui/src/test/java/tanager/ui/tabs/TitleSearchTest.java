package tanager.ui.tabs;

import static org.assertj.core.api.Assertions.assertThat;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.Dimension;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.util.ArrayList;
import java.util.List;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.KeyAction;
import tanager.ui.keys.KeyHelp;
import tanager.ui.keys.Keymap;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;
import tanager.ui.theme.ThemeColors;

/**
 * 제목 표시줄 검색 상자(#255, ADR-0006 개정 시안 A). 누르거나 글자를 치면 사이드바 검색으로 넘기고, 창 폭 1100 미만이면 돋보기 버튼으로 줄어든다.
 * 헤드리스에서 포커스 · 입력 이벤트를 직접 보낸다.
 */
class TitleSearchTest {
    private final List<String> opened = new ArrayList<>();
    private LookAndFeel previous;

    @BeforeEach
    void installTheme() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private TitleSearch search() {
        return new TitleSearch(opened::add, Keymap.defaults());
    }

    @Test
    @DisplayName("창 폭 1100 미만이면 돋보기로 줄인다 — 1100 은 넓은 상자")
    void compactBelow1100() {
        assertThat(TitleSearch.compact(1280)).isFalse();
        assertThat(TitleSearch.compact(1100)).isFalse();
        assertThat(TitleSearch.compact(1099)).isTrue();
        assertThat(TitleSearch.compact(1000)).isTrue();
    }

    @Test
    @DisplayName("창 폭 1280 이면 280×28 검색 칸, 1000 이면 32×28 돋보기 버튼이 놓인다")
    void fitSwitchesBetweenFieldAndButton() {
        // given
        TitleSearch search = search();

        // when
        search.fit(1280);

        // then
        assertThat(search.component().getPreferredSize()).isEqualTo(new Dimension(280, 28));
        assertThat(search.field().getParent()).isSameAs(search.component());
        assertThat(search.button().getParent()).isNull();

        // when
        search.fit(1000);

        // then
        assertThat(search.component().getPreferredSize()).isEqualTo(new Dimension(32, 28));
        assertThat(search.button().getParent()).isSameAs(search.component());
        assertThat(search.field().getParent()).isNull();
    }

    @Test
    @DisplayName("검색 칸을 누르면(포커스) 빈 글자로 사이드바 검색을 연다")
    void focusOpensSidebarSearch() {
        // given
        TitleSearch search = search();
        search.fit(1280);

        // when
        // 헤드리스에서는 포커스 관리자가 화면에 없는 칸의 포커스 이벤트를 버린다 — 리스너에 직접 보낸다
        FocusEvent gained = new FocusEvent(search.field(), FocusEvent.FOCUS_GAINED);
        for (FocusListener listener : search.field().getFocusListeners()) {
            listener.focusGained(gained);
        }

        // then
        assertThat(opened).containsExactly("");
    }

    @Test
    @DisplayName("검색 칸에 친 글자는 칸에 남기지 않고 그대로 사이드바 검색에 넘긴다")
    void typedTextIsHandedOver() {
        // given
        TitleSearch search = search();
        search.fit(1280);

        // when
        search.field().replaceSelection("r");
        search.field().replaceSelection("e");
        search.field().replaceSelection("l");

        // then
        assertThat(opened).containsExactly("r", "e", "l");
        assertThat(search.field().getText()).isEmpty();
    }

    @Test
    @DisplayName("돋보기 버튼을 누르면 빈 글자로 사이드바 검색을 연다 — 버튼은 포커스를 받지 않는다")
    void buttonOpensSidebarSearch() {
        // given
        TitleSearch search = search();
        search.fit(1000);

        // when
        search.button().doClick();

        // then
        assertThat(opened).containsExactly("");
        assertThat(search.button().isFocusable()).isFalse();
    }

    @Test
    @DisplayName("안내 글자 · 단축키 · 툴팁은 번들과 지금 키 표에서 온다")
    void textComesFromBundleAndKeymap() {
        // given
        TitleSearch search = search();
        Keymap keys = Keymap.defaults();
        String key = keys.keyOf(new KeyAction.SearchTree()).orElseThrow();

        // then
        assertThat(search.field().getClientProperty(FlatClientProperties.PLACEHOLDER_TEXT))
                .isEqualTo(Msg.TITLE_SEARCH_PLACEHOLDER.text());
        assertThat(search.shortcut().getText()).isEqualTo(key);
        assertThat(search.field().getToolTipText())
                .isEqualTo(KeyHelp.withKey(keys, Msg.KEYS_TREE_SEARCH.text(), new KeyAction.SearchTree()));
        assertThat(search.button().getToolTipText()).isEqualTo(search.field().getToolTipText());
    }

    @Test
    @DisplayName("검색 칸 바탕은 다크에서 window, 라이트에서 term 토큰이다(시안 A)")
    void backgroundFollowsTheme() throws Exception {
        // given
        TitleSearch dark = search();

        // then
        assertThat(dark.field().getBackground()).isEqualTo(ThemeColors.get(ColorToken.WINDOW));

        // when
        UIManager.setLookAndFeel(new SoftLightLaf());
        TitleSearch light = search();

        // then
        assertThat(light.field().getBackground()).isEqualTo(ThemeColors.get(ColorToken.TERM));
    }
}
