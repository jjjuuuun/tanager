package tanager.ui.pane;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.toolkit.ContextUsage;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;

/** 창 머리줄의 컨텍스트 사용률(#376) — 이슈의 인수 조건(값이 있음 · 없음 · 경고 기준 넘음 · 대화가 끝남)을 본다. */
class ContextBadgeTest {
    private LookAndFeel previous;

    @BeforeEach
    void theme() {
        // 색은 테마 토큰이라 소프트 테마를 깐다
        previous = onEdt(UIManager::getLookAndFeel);
        onEdt(() -> {
            try {
                UIManager.setLookAndFeel(new SoftDarkLaf());
            } catch (UnsupportedLookAndFeelException e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
    }

    @AfterEach
    void restore() {
        onEdt(() -> {
            try {
                UIManager.setLookAndFeel(previous);
            } catch (UnsupportedLookAndFeelException e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
    }

    @Test
    @DisplayName("값이 있으면 ctx 45% 가 보이고, 값이 없어지면(대화가 끝남) 사라진다")
    void showsAndHides() {
        // given
        ContextBadge badge = onEdt(ContextBadge::new);

        // then — 처음엔 아무것도 없다
        assertThat(onEdt(() -> badge.component().isVisible())).isFalse();

        // when
        onEdt(() -> {
            badge.show(Optional.of(ContextUsage.ofPercent(45)));
            return null;
        });

        // then
        assertThat(onEdt(() -> badge.component().isVisible())).isTrue();
        assertThat(onEdt(() -> badge.component().getText()))
                .isEqualTo(Msg.PANE_CONTEXT.text(45))
                .contains("45%");
        assertThat(onEdt(() -> badge.component().getToolTipText())).contains("45");

        // when
        onEdt(() -> {
            badge.show(Optional.empty());
            return null;
        });

        // then
        assertThat(onEdt(() -> badge.component().isVisible())).isFalse();
    }

    @Test
    @DisplayName("경고 기준을 넘으면 사용률 아이콘과 같은 단계 색(높음 = 경고, 위험 = 위험), 그 아래는 흐린 글자색")
    void toneFollowsUsageLevels() {
        assertThat(ContextBadge.tone(ContextUsage.ofPercent(30))).isEqualTo(ColorToken.MUTED);
        assertThat(ContextBadge.tone(ContextUsage.ofPercent(60))).isEqualTo(ColorToken.MUTED);
        assertThat(ContextBadge.tone(ContextUsage.ofPercent(80))).isEqualTo(ColorToken.WARN);
        assertThat(ContextBadge.tone(ContextUsage.ofPercent(95))).isEqualTo(ColorToken.BAD);
    }

    private static <T> T onEdt(Supplier<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> result.set(action.get()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return result.get();
    }
}
