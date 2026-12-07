package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JLabel;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.OutdatedTool;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolVersion;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Motion;
import tanager.ui.theme.SoftDarkLaf;

/** 도구함 위의 "Claude Code X 이상이 필요합니다" 띠(#392). */
class OutdatedBannerTest {
    private static final ShellEnvironment WIN = new ShellEnvironment.Windows();
    private static final ToolVersion MINIMUM = new ToolVersion(2, 1, 275);
    private static final OutdatedTool OLD_CLAUDE =
            new OutdatedTool(Items.CLAUDE, WIN, MINIMUM, new ToolVersion(2, 1, 200));

    private LookAndFeel previous;

    private static <T> T onEdt(Callable<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(action.call());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return result.get();
    }

    @BeforeEach
    void installTheme() {
        onEdt(() -> {
            previous = UIManager.getLookAndFeel();
            UIManager.setLookAndFeel(new SoftDarkLaf());
            return null;
        });
    }

    @AfterEach
    void restoreTheme() {
        onEdt(() -> {
            UIManager.setLookAndFeel(previous);
            return null;
        });
    }

    @Test
    @DisplayName("처음에는 보이지 않는다")
    void initiallyHidden() {
        OutdatedBanner banner = onEdt(OutdatedBanner::new);

        assertThat(onEdt(banner::visible)).isFalse();
    }

    @Test
    @DisplayName("낮은 버전이 있으면 필요한 버전과 지금 버전을 보인다")
    void outdated_showsRequiredAndActual() {
        // given
        OutdatedBanner banner = onEdt(OutdatedBanner::new);

        // when
        onEdt(() -> {
            banner.show(List.of(OLD_CLAUDE));
            return null;
        });

        // then
        assertThat(onEdt(banner::visible)).isTrue();
        assertThat(onEdt(banner::lines))
                .containsExactly(Msg.TOOLKIT_OUTDATED.text(Msg.TOOL_CLAUDE_CODE.text(), "2.1.275", "2.1.200"));
        assertThat(onEdt(banner::lines).getFirst()).contains("2.1.275").contains("2.1.200");
        assertThat(onEdt(() -> banner.tooltips().getFirst())).contains("Windows");
    }

    @Test
    @DisplayName("모르는 공급자는 식별자를 이름으로 쓴다")
    void outdated_otherProvider_usesId() {
        // given
        OutdatedBanner banner = onEdt(OutdatedBanner::new);
        OutdatedTool codex =
                new OutdatedTool(new ProviderId("codex"), WIN, new ToolVersion(1, 0, 0), new ToolVersion(0, 9, 0));

        // when
        onEdt(() -> {
            banner.show(List.of(codex));
            return null;
        });

        // then
        assertThat(onEdt(banner::lines)).containsExactly(Msg.TOOLKIT_OUTDATED.text("codex", "1.0.0", "0.9.0"));
    }

    @Test
    @DisplayName("빈 목록이면 다시 숨는다")
    void empty_hides() {
        // given
        OutdatedBanner banner = onEdt(OutdatedBanner::new);
        onEdt(() -> {
            banner.show(List.of(OLD_CLAUDE));
            return null;
        });

        // when
        onEdt(() -> {
            banner.show(List.of());
            return null;
        });

        // then
        assertThat(onEdt(banner::visible)).isFalse();
        assertThat(onEdt(banner::lines)).isEmpty();
    }

    @Test
    @DisplayName("글자를 HTML 로 해석하지 않는다")
    void labels_htmlDisabled() {
        // given
        OutdatedBanner banner = onEdt(OutdatedBanner::new);

        // when
        onEdt(() -> {
            banner.show(List.of(OLD_CLAUDE));
            return null;
        });

        // then
        assertThat(onEdt(() -> banner.labels().stream()
                        .map(label -> label.getClientProperty("html.disable"))
                        .toList()))
                .containsOnly(Boolean.TRUE);
        assertThat(onEdt(banner::labels)).allSatisfy(label -> assertThat(label).isInstanceOf(JLabel.class));
    }

    @Test
    @DisplayName("도구함 패널이 띠를 맨 위에 두고 outdated 로 바꾼다")
    void panel_showsBanner() {
        // given
        ToolkitPanel panel = onEdt(() -> new ToolkitPanel(
                new FakeToolkitQuery(),
                () -> new Motion(Duration.ofMillis(180), false),
                Set.of(),
                InstantSource.fixed(Instant.parse("2026-12-07T00:00:00Z")),
                ZoneId.of("Asia/Seoul"),
                new ManualDelay()));
        assertThat(onEdt(panel::outdatedVisible)).isFalse();

        // when
        onEdt(() -> {
            panel.outdated(List.of(OLD_CLAUDE));
            return null;
        });

        // then
        assertThat(onEdt(panel::outdatedVisible)).isTrue();
    }
}
