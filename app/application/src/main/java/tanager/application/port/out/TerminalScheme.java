package tanager.application.port.out;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 사용자가 가져온 터미널 색 구성표 하나(#274). 색은 {@code #RRGGBB} 원문이다 — 색 객체로 바꾸는 일은 화면 테마가 한다. 기본 구성표(Soft Midnight ·
 * Soft Paper)는 테마 파일에 있고 이 값으로 만들지 않는다.
 *
 * @param id 구성표 id — 사용자 폴더 {@code schemes/<id>.json} 의 이름이자 {@code terminal.colorScheme.*} 의 값
 * @param name 화면에 보일 이름
 * @param kind 어울리는 테마(카드의 "다크" · "라이트")
 * @param ansi ANSI 16색(0..15)
 */
public record TerminalScheme(
        String id,
        String name,
        Theme kind,
        String foreground,
        String background,
        String cursor,
        String selection,
        List<String> ansi) {
    /** ANSI 색 수. */
    public static final int ANSI_COLORS = 16;
    /** 앱에 들어 있는 구성표 id — 사용자 구성표가 이 id 를 쓸 수 없다. */
    public static final Set<String> BUILT_IN_IDS =
            Set.of(TerminalConfig.ColorSchemes.SOFT_MIDNIGHT, TerminalConfig.ColorSchemes.SOFT_PAPER);

    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    private static final Pattern COLOR = Pattern.compile("#[0-9A-Fa-f]{6}");
    private static final Pattern NOT_ID = Pattern.compile("[^a-z0-9]+");

    public TerminalScheme {
        if (!isId(Objects.requireNonNull(id, "id"))) {
            throw new IllegalArgumentException("구성표 id 형식이 아니다: " + id);
        }
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("구성표 이름이 비어 있다");
        }
        Objects.requireNonNull(kind, "kind");
        requireColor(foreground, "foreground");
        requireColor(background, "background");
        requireColor(cursor, "cursor");
        requireColor(selection, "selection");
        ansi = List.copyOf(ansi);
        if (ansi.size() != ANSI_COLORS) {
            throw new IllegalArgumentException("ANSI 색은 16개여야 한다: " + ansi.size());
        }
        for (int i = 0; i < ansi.size(); i++) {
            requireColor(ansi.get(i), "ansi[" + i + "]");
        }
    }

    /** 구성표 id 로 쓸 수 있는가 — 소문자 · 숫자 · {@code -}, 소문자 · 숫자로 시작, 64자 이하. 파일 이름이 되므로 경로 글자는 없다. */
    public static boolean isId(String raw) {
        return ID.matcher(raw).matches();
    }

    /** {@code #RRGGBB} 인가. */
    public static boolean isColor(String raw) {
        return COLOR.matcher(raw).matches();
    }

    /** 가져온 파일 이름으로 id 를 만든다 — 확장자를 떼고 소문자로, 쓸 수 없는 글자는 {@code -} 하나로. 남는 글자가 없으면 비어 있다. */
    public static Optional<String> idFrom(String fileName) {
        String stem = fileName;
        int dot = stem.lastIndexOf('.');
        if (dot > 0) {
            stem = stem.substring(0, dot);
        }
        String slug = NOT_ID.matcher(stem.toLowerCase(Locale.ROOT)).replaceAll("-");
        slug = slug.replaceAll("^-+|-+$", "");
        if (slug.length() > 64) {
            slug = slug.substring(0, 64).replaceAll("-+$", "");
        }
        return isId(slug) ? Optional.of(slug) : Optional.empty();
    }

    private static void requireColor(String value, String name) {
        Objects.requireNonNull(value, name);
        if (!isColor(value)) {
            throw new IllegalArgumentException(name + " 색이 #RRGGBB 가 아니다: " + value);
        }
    }
}
