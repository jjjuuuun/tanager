package tanager.ui.tabs;

import static org.assertj.core.api.Assertions.assertThat;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JTextField;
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
 * 가운데 찾기 상자(#273, ADR-0006 개정 창 구성 A "찾기 상자 (한 곳)"). 사이드바 폴더 찾기의 칸을 제목 표시줄에 품는다 — 글자는 이 칸에 남고 사이드바
 * 트리를 거른다. {@code >} 로 시작하면 명령 팔레트(#275)로 넘긴다. 창 폭 1100 미만이면 돋보기 버튼으로 줄어들고, 누르면 칸으로 펼친다.
 */
class TitleSearchTest {
    private final List<String> commands = new ArrayList<>();
    // LaF 를 깐 뒤에 만든다 — 칸의 테마 스타일은 UI 를 깔 때 읽는다
    private JTextField field;
    private LookAndFeel previous;

    @BeforeEach
    void installTheme() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
        field = new JTextField();
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private TitleSearch search() {
        TitleSearch search = new TitleSearch(field, Keymap.defaults());
        search.onCommand(commands::add);
        return search;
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
    @DisplayName("좁은 창에서도 칸에 글자가 있거나 칸을 펼쳤으면 칸 그대로다")
    void wideWhileInUse() {
        assertThat(TitleSearch.wide(1000, false, false)).isFalse();
        assertThat(TitleSearch.wide(1000, true, false)).isTrue();
        assertThat(TitleSearch.wide(1000, false, true)).isTrue();
        assertThat(TitleSearch.wide(1280, false, false)).isTrue();
    }

    @Test
    @DisplayName("창 폭 1280 이면 380×28 찾기 칸, 1000 이면 32×28 돋보기 버튼이 놓인다")
    void fitSwitchesBetweenFieldAndButton() {
        // given
        TitleSearch search = search();

        // when
        search.fit(1280);

        // then
        assertThat(search.component().getPreferredSize()).isEqualTo(new Dimension(380, 28));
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
    @DisplayName("품은 칸은 사이드바 찾기의 그 칸이다 — 친 글자가 칸에 그대로 남는다")
    void hostsTheGivenField() {
        // given
        TitleSearch search = search();
        search.fit(1280);

        // when
        search.field().replaceSelection("rel");

        // then
        assertThat(search.field()).isSameAs(field);
        assertThat(field.getText()).isEqualTo("rel");
        assertThat(commands).isEmpty();
    }

    @Test
    @DisplayName("> 로 시작하면 > 뒤 글자로 명령 팔레트를 부른다")
    void greaterThanOpensCommand() {
        // given
        TitleSearch search = search();
        search.fit(1280);

        // when: 헤드리스 · EDT 밖이라 캐럿이 따라오지 않는다 — 글자 전체를 바꾼다
        search.field().setText(">");
        search.field().setText(">s");

        // then
        assertThat(commands).containsExactly("", "s");
    }

    @Test
    @DisplayName("돋보기 버튼을 누르면 칸으로 펼친다 — 버튼은 포커스를 받지 않는다")
    void buttonExpandsField() {
        // given
        TitleSearch search = search();
        search.fit(1000);

        // when
        search.button().doClick();

        // then
        assertThat(search.button().isFocusable()).isFalse();
        assertThat(search.field().getParent()).isSameAs(search.component());
        assertThat(search.component().getPreferredSize()).isEqualTo(new Dimension(380, 28));
    }

    @Test
    @DisplayName("안내 글자는 '폴더 찾기 · > 명령', 단축키 · 툴팁은 지금 키 표에서 온다")
    void textComesFromBundleAndKeymap() {
        // given
        TitleSearch search = search();
        Keymap keys = Keymap.defaults();
        String key = keys.keyOf(new KeyAction.SearchTree()).orElseThrow();

        // then
        assertThat(search.field().getClientProperty(FlatClientProperties.PLACEHOLDER_TEXT))
                .isEqualTo("폴더 찾기 · > 명령");
        assertThat(Msg.TITLE_SEARCH_PLACEHOLDER.text()).isEqualTo("폴더 찾기 · > 명령");
        assertThat(search.shortcut().getText()).isEqualTo(key);
        assertThat(search.field().getToolTipText())
                .isEqualTo(KeyHelp.withKey(keys, Msg.KEYS_TREE_SEARCH.text(), new KeyAction.SearchTree()));
        assertThat(search.button().getToolTipText()).isEqualTo(search.field().getToolTipText());
    }

    @Test
    @DisplayName("찾기 칸 바탕은 다크에서 window, 라이트에서 term 토큰이다(시안 A)")
    void backgroundFollowsTheme() throws Exception {
        // given
        TitleSearch dark = search();

        // then
        assertThat(dark.field().getBackground()).isEqualTo(ThemeColors.get(ColorToken.WINDOW));

        // when
        UIManager.setLookAndFeel(new SoftLightLaf());
        TitleSearch light = new TitleSearch(new JTextField(), Keymap.defaults());

        // then
        assertThat(light.field().getBackground()).isEqualTo(ThemeColors.get(ColorToken.TERM));
    }
}
