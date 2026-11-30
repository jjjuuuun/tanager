package tanager.ui.theme;

import java.awt.Color;
import java.util.Objects;
import javax.swing.UIManager;

/**
 * 로고 Y6 의 색(#114, ADR-0006 개정 #175): 겹친 창 세 장(뒤 → 앞)과 한 획 t. 창 색은 테마 파일의 로고 변수에만 있고, t 는 그 테마의
 * {@link ColorToken#ACCENT} 다. 로고 색은 화면 토큰이 아니라서 순수 흰색 금지(토큰 12개 규칙)를 받지 않는다 — 라이트의 앞 창은 결정대로
 * 흰색이다.
 */
public record LogoColors(Color back, Color middle, Color front, Color mark) {
    /** UIManager 키(테마 파일 ④). */
    public static final String BACK_KEY = "Tanager.logo.back";

    public static final String MIDDLE_KEY = "Tanager.logo.middle";
    public static final String FRONT_KEY = "Tanager.logo.front";

    public LogoColors {
        Objects.requireNonNull(back, "back");
        Objects.requireNonNull(middle, "middle");
        Objects.requireNonNull(front, "front");
        Objects.requireNonNull(mark, "mark");
    }

    /** 설치된 소프트 테마의 로고 색(제목 표시줄 로고). EDT 에서 그릴 때마다 읽는다. */
    public static LogoColors current() {
        return new LogoColors(key(BACK_KEY), key(MIDDLE_KEY), key(FRONT_KEY), ThemeColors.get(ColorToken.ACCENT));
    }

    /** LaF 없이 테마 파일에서 읽은 로고 색(앱 아이콘 · 빌드의 아이콘 생성). */
    public static LogoColors of(SoftTheme theme) {
        ThemeFile file = theme.load();
        return new LogoColors(
                color(file.resolve("@logoBack")),
                color(file.resolve("@logoMiddle")),
                color(file.resolve("@logoFront")),
                color(file.resolve(ColorToken.ACCENT.variable())));
    }

    private static Color key(String key) {
        Color color = UIManager.getColor(key);
        if (color == null) {
            throw new IllegalStateException("테마 색 없음: " + key + " — 소프트 테마가 설치되지 않았다");
        }
        return color;
    }

    private static Color color(Rgb rgb) {
        return new Color(rgb.red(), rgb.green(), rgb.blue());
    }
}
