package tanager.ui;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import tanager.application.port.out.TerminalConfig;
import tanager.application.port.out.TerminalScheme;
import tanager.ui.terminal.TerminalSettings;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftTheme;
import tanager.ui.theme.TerminalSchemes;

/**
 * 고른 터미널 색 구성표를 열린 터미널에 바로 쓴다(#274). 색을 바꾸는 길은 실행 중 테마 전환(#185)과 같은 {@link TerminalSettings#colors} 다 — 위젯을
 * 다시 만들지 않는다. 테마가 바뀔 때 {@link LiveTheme} 는 {@link #colorsFor} 로 그 테마에 고른 구성표 색을 받는다. EDT 에서만 쓴다.
 */
final class LiveSchemes {
    private final TerminalSettings terminal;
    private final Supplier<SoftTheme> theme;
    private TerminalConfig.ColorSchemes chosen = TerminalConfig.ColorSchemes.defaults();
    private List<TerminalScheme> user = List.of();
    private Optional<String> previewing = Optional.empty();

    /** @param theme 지금 깔린 테마 */
    LiveSchemes(TerminalSettings terminal, Supplier<SoftTheme> theme) {
        this.terminal = Objects.requireNonNull(terminal, "terminal");
        this.theme = Objects.requireNonNull(theme, "theme");
    }

    /** 그 테마에서 쓸 터미널 색 — 고른 구성표, 없으면 테마의 원래 색. */
    JediTermColors colorsFor(SoftTheme next) {
        return TerminalSchemes.colorsFor(next, chosen, user);
    }

    /** 설정이 바뀌었다. 고른 구성표가 달라졌으면 지금 테마의 색을 바로 바꾼다. */
    void settingsChanged(TerminalConfig config) {
        TerminalConfig.ColorSchemes next =
                Objects.requireNonNull(config, "config").colorScheme();
        if (next.equals(chosen)) {
            return;
        }
        chosen = next;
        repaint();
    }

    /** 사용자 구성표 목록이 들어왔다(시작 · 가져오기 뒤). 고른 id 가 이 목록에 있으면 그 색이 된다. */
    void userSchemes(List<TerminalScheme> schemes) {
        user = List.copyOf(schemes);
        repaint();
    }

    /** 지금 아는 사용자 구성표. */
    List<TerminalScheme> userSchemes() {
        return user;
    }

    /** 카드에 마우스를 올린 동안 그 구성표로 미리 본다. 비면 고른 구성표로 되돌린다. */
    void preview(Optional<String> id) {
        previewing = Objects.requireNonNull(id, "id");
        repaint();
    }

    private void repaint() {
        terminal.colors(
                previewing.flatMap(id -> TerminalSchemes.colorsOf(id, user)).orElseGet(() -> colorsFor(theme.get())));
    }
}
