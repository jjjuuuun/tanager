package tanager.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.TerminalConfig;
import tanager.application.port.out.TerminalConfig.ColorSchemes;
import tanager.application.port.out.TerminalScheme;
import tanager.application.port.out.Theme;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.terminal.TerminalSettings;
import tanager.ui.theme.JediTermColors;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftTheme;

/** 고른 터미널 색 구성표를 열린 터미널에 바로 쓴다(#274 — #185 의 실행 중 테마 길을 다시 쓴다). */
class LiveSchemesTest {
    private final AtomicReference<SoftTheme> theme = new AtomicReference<>(SoftTheme.DARK);
    private LookAndFeel previous;
    private TerminalSettings terminal;
    private LiveSchemes schemes;

    private static void onEdt(Runnable task) throws Exception {
        SwingUtilities.invokeAndWait(task);
    }

    private static TerminalConfig terminalWith(ColorSchemes chosen) {
        TerminalConfig base = TerminalConfig.defaults();
        return new TerminalConfig(
                base.font(), base.size(), base.lineHeight(), base.scrollback(), chosen, base.copyOnSelect());
    }

    @BeforeEach
    void setUp() throws Exception {
        onEdt(() -> {
            previous = UIManager.getLookAndFeel();
            try {
                UIManager.setLookAndFeel(new SoftDarkLaf());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            terminal = new TerminalSettings(TerminalFontSet.fallback(), JediTermColors.of(SoftTheme.DARK));
            schemes = new LiveSchemes(terminal, theme::get);
        });
    }

    @AfterEach
    void tearDown() throws Exception {
        onEdt(() -> {
            try {
                UIManager.setLookAndFeel(previous);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    @DisplayName("다크 테마에서 다크용 구성표를 Soft Paper 로 바꾸면 열린 터미널이 바로 Soft Paper 색이다")
    void appliesChosenScheme() throws Exception {
        // when
        onEdt(() -> schemes.settingsChanged(terminalWith(new ColorSchemes("soft-paper", "soft-paper"))));

        // then
        assertThat(terminal.getDefaultBackground())
                .isEqualTo(JediTermColors.of(SoftTheme.LIGHT).background());
    }

    @Test
    @DisplayName("테마가 바뀔 때 쓸 색은 그 테마에 고른 구성표다")
    void colorsForTheme() throws Exception {
        // given
        onEdt(() -> schemes.settingsChanged(terminalWith(new ColorSchemes("soft-midnight", "soft-midnight"))));

        // when
        AtomicReference<JediTermColors> light = new AtomicReference<>();
        onEdt(() -> light.set(schemes.colorsFor(SoftTheme.LIGHT)));

        // then
        assertThat(light.get().background())
                .isEqualTo(JediTermColors.of(SoftTheme.DARK).background());
    }

    @Test
    @DisplayName("미리 보기는 그 구성표 색을 잠깐 쓰고, 끝나면 고른 구성표로 되돌린다")
    void previewAndRestore() throws Exception {
        // given
        onEdt(() -> schemes.settingsChanged(TerminalConfig.defaults()));

        // when
        onEdt(() -> schemes.preview(Optional.of("soft-paper")));
        Object previewing = terminal.getDefaultBackground();
        onEdt(() -> schemes.preview(Optional.empty()));

        // then
        assertThat(previewing).isEqualTo(JediTermColors.of(SoftTheme.LIGHT).background());
        assertThat(terminal.getDefaultBackground())
                .isEqualTo(JediTermColors.of(SoftTheme.DARK).background());
    }

    @Test
    @DisplayName("가져온 구성표를 고르면 목록이 들어온 뒤 그 색을 쓴다")
    void userSchemeArrivesLater() throws Exception {
        // given
        TerminalScheme dusk = new TerminalScheme(
                "dusk",
                "Dusk",
                Theme.DARK,
                "#DDDDDD",
                "#101010",
                "#EEEEEE",
                "#333333",
                Collections.nCopies(16, "#445566"));
        onEdt(() -> schemes.settingsChanged(terminalWith(new ColorSchemes("dusk", "soft-paper"))));
        Object before = terminal.getDefaultBackground();

        // when
        onEdt(() -> schemes.userSchemes(List.of(dusk)));

        // then
        assertThat(before).isEqualTo(JediTermColors.of(SoftTheme.DARK).background());
        assertThat(terminal.getDefaultBackground()).isNotEqualTo(before);
        assertThat(schemes.userSchemes()).containsExactly(dusk);
    }
}
