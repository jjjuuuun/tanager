package tanager.ui.theme;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;

/**
 * 대화 상자 · 팝업 · 툴팁 · 대화 상자 제목 표시줄의 안쪽 여백 기준(#306 · #308). 숫자의 원본은 {@code themes/soft-spacing.properties} 하나이고, 같은 파일이 FlatLaf
 * 컴포넌트(JOptionPane · JPopupMenu · JMenuItem · JList · JToolTip)의 기본 여백도 정한다 — 직접 만든 대화 상자 · 팝업 행 · 셀 렌더러는
 * 여기 값을 써서 FlatLaf 것과 같은 여백이 된다.
 *
 * <p>소프트 LaF 가 깔려 있으면 UIManager 에서, 아니면(테스트 · LaF 전) 파일에서 직접 읽는다. 두 테마가 같으므로 테마를 바꿔도 다시 칠할 필요가
 * 없다.
 */
public enum Spacing {
    /** 대화 상자 본문 네 변. */
    DIALOG("Tanager.space.dialog"),
    /** 대화 상자의 문장 묶음과 버튼 줄 사이. */
    DIALOG_BUTTONS("Tanager.space.dialogButtons"),
    /** 버튼 사이. */
    BUTTON_GAP("Tanager.space.buttonGap"),
    /** 대화 상자 아이콘과 문장 사이. */
    ICON_GAP("Tanager.space.iconGap"),
    /** 팝업(메뉴 · 목록)의 위아래. */
    POPUP_Y("Tanager.space.popupY"),
    /** 팝업 · 목록 행의 좌우. */
    ROW_X("Tanager.space.rowX"),
    /** 팝업 · 목록 행의 위아래. */
    ROW_Y("Tanager.space.rowY"),
    /** 툴팁 안쪽 좌우. */
    TOOLTIP_X("Tanager.space.tooltipX"),
    /** 툴팁 안쪽 위아래. */
    TOOLTIP_Y("Tanager.space.tooltipY"),
    /** 긴 툴팁 문장을 낱말 사이에서 줄 바꿀 폭. */
    TOOLTIP_WIDTH("Tanager.space.tooltipWidth"),
    /** 대화 상자 제목 표시줄에서 제목 글자의 좌우(#308). 아이콘이 없어 왼쪽 끝에서 시작하던 제목을 띄운다. */
    TITLE_X("Tanager.space.titleX");

    /** 여백 기준 파일(클래스패스). */
    public static final String RESOURCE = "themes/soft-spacing.properties";

    private final String key;

    Spacing(String key) {
        this.key = key;
    }

    /** UIManager 키, 예 {@code "Tanager.space.dialog"}. */
    public String key() {
        return key;
    }

    /** 값(px). */
    public int px() {
        if (UIManager.get(key) instanceof Integer value) {
            return value;
        }
        return Integer.parseInt(
                Objects.requireNonNull(File.VALUES.get(key), key).strip());
    }

    /** 대화 상자 본문의 네 변 여백. */
    public static Border dialog() {
        int pad = DIALOG.px();
        return new EmptyBorder(pad, pad, pad, pad);
    }

    /** 팝업 · 목록 행 하나의 여백(위아래 {@link #ROW_Y}, 좌우 {@link #ROW_X}). */
    public static Border row() {
        return new EmptyBorder(ROW_Y.px(), ROW_X.px(), ROW_Y.px(), ROW_X.px());
    }

    /** 팝업 안에 행이 아닌 한 줄(안내 · "없음")을 홀로 둘 때 — 팝업 위아래와 행 여백을 더한다. */
    public static Border popupLine() {
        int y = POPUP_Y.px() + ROW_Y.px();
        return new EmptyBorder(y, ROW_X.px(), y, ROW_X.px());
    }

    // LaF 가 깔리기 전에 읽을 때만 연다
    private static final class File {
        static final Map<String, String> VALUES = values(SoftTheme.load(RESOURCE));

        private static Map<String, String> values(Properties properties) {
            Map<String, String> values = new HashMap<>();
            for (String name : properties.stringPropertyNames()) {
                values.put(name, properties.getProperty(name));
            }
            return Map.copyOf(values);
        }
    }
}
