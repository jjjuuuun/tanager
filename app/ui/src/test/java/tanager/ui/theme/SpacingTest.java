package tanager.ui.theme;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Insets;
import javax.swing.JLabel;
import javax.swing.UIDefaults;
import javax.swing.border.Border;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 여백 기준(#306): soft-spacing.properties 의 숫자가 두 테마의 LaF 에 그대로 들어가고, FlatLaf 컴포넌트 키(대화 상자 · 팝업 · 메뉴 항목 · 목록 셀 ·
 * 툴팁)가 같은 숫자를 쓰는지. FlatLaf 는 잘못된 값이면 로그만 남기고 기본값을 쓰므로 LaF 가 만든 기본값을 직접 본다(headless).
 */
class SpacingTest {
    private static UIDefaults defaults(SoftTheme theme) {
        return switch (theme) {
            case DARK -> new SoftDarkLaf().getDefaults();
            case LIGHT -> new SoftLightLaf().getDefaults();
        };
    }

    private static Insets insets(UIDefaults d, String key) {
        Border border = d.getBorder(key);
        assertThat(border).as(key).isNotNull();
        return border.getBorderInsets(new JLabel());
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("Tanager.space.* 가 두 테마 LaF 에 같은 값으로 들어간다 — LaF 없이 읽은 값과 같다")
    void tokensInBothThemes(SoftTheme theme) {
        UIDefaults d = defaults(theme);

        for (Spacing space : Spacing.values()) {
            assertThat(d.get(space.key())).as(space.key()).isInstanceOf(Integer.class);
            assertThat(d.getInt(space.key()))
                    .as(space.key())
                    .isEqualTo(space.px())
                    .isPositive();
        }
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("JOptionPane 대화 상자: 본문 네 변 · 버튼 줄 위 · 버튼 사이 · 아이콘 간격이 기준이다")
    void optionPaneUsesStandard(SoftTheme theme) {
        UIDefaults d = defaults(theme);
        int pad = Spacing.DIALOG.px();

        assertThat(insets(d, "OptionPane.border")).isEqualTo(new Insets(pad, pad, pad, pad));
        assertThat(insets(d, "OptionPane.buttonAreaBorder").top).isEqualTo(Spacing.DIALOG_BUTTONS.px());
        assertThat(d.getInt("OptionPane.buttonPadding")).isEqualTo(Spacing.BUTTON_GAP.px());
        assertThat(d.getInt("OptionPane.iconMessageGap")).isEqualTo(Spacing.ICON_GAP.px());
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("팝업 메뉴 위아래와 메뉴 항목(일반 · 하위 메뉴 · 체크 · 라디오) · 목록 셀 여백이 기준이다")
    void popupRowsUseStandard(SoftTheme theme) {
        UIDefaults d = defaults(theme);
        Insets row = new Insets(Spacing.ROW_Y.px(), Spacing.ROW_X.px(), Spacing.ROW_Y.px(), Spacing.ROW_X.px());

        Insets popup = d.getInsets("PopupMenu.borderInsets");
        assertThat(popup.top).isEqualTo(Spacing.POPUP_Y.px());
        assertThat(popup.bottom).isEqualTo(Spacing.POPUP_Y.px());
        for (String key : new String[] {
            "MenuItem.margin",
            "Menu.margin",
            "CheckBoxMenuItem.margin",
            "RadioButtonMenuItem.margin",
            "List.cellMargins"
        }) {
            assertThat(d.getInsets(key)).as(key).isEqualTo(row);
        }
        // 메뉴 막대의 맨 위 메뉴는 따로다 — 메뉴 막대 높이를 바꾸지 않는다
        assertThat(d.getInsets("MenuBar.itemMargins")).isEqualTo(new Insets(3, 8, 3, 8));
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("툴팁 안쪽 여백이 기준이다(위아래 6 · 좌우 10 — FlatLaf 기본 4×6 은 글자가 가장자리에 붙어 보였다)")
    void tooltipUsesStandard(SoftTheme theme) {
        UIDefaults d = defaults(theme);

        assertThat(insets(d, "ToolTip.border"))
                .isEqualTo(new Insets(
                        Spacing.TOOLTIP_Y.px(),
                        Spacing.TOOLTIP_X.px(),
                        Spacing.TOOLTIP_Y.px(),
                        Spacing.TOOLTIP_X.px()));
    }

    @ParameterizedTest
    @EnumSource(SoftTheme.class)
    @DisplayName("대화 상자 제목 표시줄: 제목 글자 왼쪽이 기준이고 위아래가 같다 — 아이콘 없는 왼쪽 틈은 메인 창 로고 칸 때문에 0 그대로(#308)")
    void titleBarUsesStandard(SoftTheme theme) {
        UIDefaults d = defaults(theme);

        Insets title = d.getInsets("TitlePane.titleMargins");
        assertThat(title.left).isEqualTo(Spacing.TITLE_X.px());
        assertThat(title.right).isEqualTo(Spacing.TITLE_X.px());
        assertThat(title.top).isEqualTo(title.bottom);
        assertThat(d.getInt("TitlePane.noIconLeftGap")).isZero();
    }

    @Test
    @DisplayName("기준은 사용자 의견의 범위다: 대화 상자 16~20 · 팝업 행 좌우 10~12 · 툴팁 좌우 8 이상 · 제목 표시줄 12~16")
    void withinAgreedRange() {
        assertThat(Spacing.DIALOG.px()).isBetween(16, 20);
        assertThat(Spacing.DIALOG_BUTTONS.px()).isGreaterThanOrEqualTo(12);
        assertThat(Spacing.BUTTON_GAP.px()).isGreaterThanOrEqualTo(8);
        assertThat(Spacing.ROW_X.px()).isBetween(10, 12);
        assertThat(Spacing.POPUP_Y.px()).isGreaterThanOrEqualTo(6);
        assertThat(Spacing.TOOLTIP_X.px()).isGreaterThanOrEqualTo(8);
        assertThat(Spacing.TOOLTIP_Y.px()).isGreaterThanOrEqualTo(5);
        assertThat(Spacing.TITLE_X.px()).isBetween(12, 16);
    }

    @Test
    @DisplayName("행 · 대화 상자 · 팝업 한 줄 테두리는 기준 값으로 만든다")
    void borders() {
        JLabel c = new JLabel();
        int pad = Spacing.DIALOG.px();
        int x = Spacing.ROW_X.px();
        int y = Spacing.ROW_Y.px();

        assertThat(Spacing.dialog().getBorderInsets(c)).isEqualTo(new Insets(pad, pad, pad, pad));
        assertThat(Spacing.row().getBorderInsets(c)).isEqualTo(new Insets(y, x, y, x));
        int line = Spacing.POPUP_Y.px() + y;
        assertThat(Spacing.popupLine().getBorderInsets(c)).isEqualTo(new Insets(line, x, line, x));
    }
}
