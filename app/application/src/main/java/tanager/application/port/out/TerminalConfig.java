package tanager.application.port.out;

import java.util.Objects;

/**
 * 터미널 설정(config {@code terminal}, FR-CFG-02). 불변식: 글꼴 이름이 비어 있지 않고, size 8~32, lineHeight 1.0~2.0, scrollback
 * 0~100000. 저장소는 읽을 때 범위 밖 값을 경계로 고정하고 경고한다.
 *
 * @param font 글꼴 이름
 * @param size 글자 크기(pt)
 * @param lineHeight 줄 높이 배수
 * @param scrollback 화면 밖으로 보관할 줄 수
 * @param colorScheme 테마마다 쓸 터미널 색 구성표({@code terminal.colorScheme}, #274)
 * @param copyOnSelect 마우스로 선택을 끝내면 바로 클립보드에 복사하는가({@code terminal.copyOnSelect}, #388)
 */
public record TerminalConfig(
        String font, int size, double lineHeight, int scrollback, ColorSchemes colorScheme, boolean copyOnSelect) {
    public static final int MIN_SIZE = 8;
    public static final int MAX_SIZE = 32;
    public static final double MIN_LINE_HEIGHT = 1.0;
    public static final double MAX_LINE_HEIGHT = 2.0;
    public static final int MIN_SCROLLBACK = 0;
    public static final int MAX_SCROLLBACK = 100_000;

    private static final TerminalConfig DEFAULTS = new TerminalConfig("D2Coding", 14, 1.2, 10_000);

    public TerminalConfig {
        Objects.requireNonNull(font, "font");
        if (font.isBlank()) {
            throw new IllegalArgumentException("글꼴 이름이 비어 있다");
        }
        Ranges.require("size", size, MIN_SIZE, MAX_SIZE);
        Ranges.require("lineHeight", lineHeight, MIN_LINE_HEIGHT, MAX_LINE_HEIGHT);
        Ranges.require("scrollback", scrollback, MIN_SCROLLBACK, MAX_SCROLLBACK);
        Objects.requireNonNull(colorScheme, "colorScheme");
    }

    /** 색 구성표 · 선택하면 복사는 기본값인 설정. */
    public TerminalConfig(String font, int size, double lineHeight, int scrollback) {
        this(font, size, lineHeight, scrollback, ColorSchemes.defaults());
    }

    /** 선택하면 복사는 기본값(켬)인 설정. */
    public TerminalConfig(String font, int size, double lineHeight, int scrollback, ColorSchemes colorScheme) {
        this(font, size, lineHeight, scrollback, colorScheme, true);
    }

    /** SDD §9.3 의 기본값: D2Coding · 14 · 1.2 · 10000 · Soft Midnight / Soft Paper · 선택하면 복사 켬. */
    public static TerminalConfig defaults() {
        return DEFAULTS;
    }

    /**
     * 다크 · 라이트 테마에서 쓸 터미널 색 구성표 id({@code terminal.colorScheme.dark} · {@code .light}, #274). 그 id 의 구성표가 없으면 화면은 그 테마의
     * 기본 구성표를 쓴다. 불변식: 둘 다 구성표 id 형식이다({@link TerminalScheme#isId}).
     */
    public record ColorSchemes(String dark, String light) {
        /** 다크 테마의 기본 구성표 — 소프트 다크 테마의 터미널 색. */
        public static final String SOFT_MIDNIGHT = "soft-midnight";
        /** 라이트 테마의 기본 구성표 — 소프트 라이트 테마의 터미널 색. */
        public static final String SOFT_PAPER = "soft-paper";

        private static final ColorSchemes DEFAULTS = new ColorSchemes(SOFT_MIDNIGHT, SOFT_PAPER);

        public ColorSchemes {
            requireId(dark, "dark");
            requireId(light, "light");
        }

        /** 다크 = Soft Midnight, 라이트 = Soft Paper. */
        public static ColorSchemes defaults() {
            return DEFAULTS;
        }

        /** 그 테마에서 쓸 구성표 id. */
        public String forTheme(Theme theme) {
            return switch (Objects.requireNonNull(theme, "theme")) {
                case DARK -> dark;
                case LIGHT -> light;
            };
        }

        private static void requireId(String id, String name) {
            Objects.requireNonNull(id, name);
            if (!TerminalScheme.isId(id)) {
                throw new IllegalArgumentException(name + " 구성표 id 형식이 아니다: " + id);
            }
        }
    }
}
