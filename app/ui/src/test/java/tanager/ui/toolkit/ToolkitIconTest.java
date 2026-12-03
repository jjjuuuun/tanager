package tanager.ui.toolkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JLabel;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;

/**
 * 도구함 머리의 새로고침 아이콘(#302 의견 C): "C 모양 원호만 보여 새로고침 같지 않다" → 270° 원호 + 끝의 채운 삼각 화살촉(↻). 32px 로 그려 화살촉 ·
 * 빈 사분면의 픽셀을 본다(좌표는 16×16 아이콘의 두 배).
 */
class ToolkitIconTest {
    private static final int SIZE = 32;

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"dark", "light"})
    void refreshHasArrowHeadAndGap(String theme) {
        // when
        BufferedImage image = onEdt(() -> {
            LookAndFeel previous = UIManager.getLookAndFeel();
            try {
                UIManager.setLookAndFeel(theme.equals("dark") ? new SoftDarkLaf() : new SoftLightLaf());
                return paint(new ToolkitIcon(ToolkitIcon.Shape.REFRESH, ColorToken.MUTED, SIZE));
            } finally {
                UIManager.setLookAndFeel(previous);
            }
        });

        // then 위쪽 끝에서 오른쪽(시계 방향)을 가리키는 화살촉 안쪽이 칠해져 있다 — 원호 선만으로는 닿지 않는 자리
        assertThat(alpha(image, 15, 7)).as("화살촉 안쪽").isGreaterThan(0);
        assertThat(alpha(image, 16, 6)).as("화살촉 가운데").isGreaterThan(0);
        // 오른쪽 위 사분면은 비어 있다(270° 원호의 틈)
        assertThat(alpha(image, 24, 8)).as("원호의 틈").isZero();
        // 나머지 세 방향에는 원호가 있다
        assertThat(alpha(image, 27, 16) + alpha(image, 26, 16)).as("오른쪽").isGreaterThan(0);
        assertThat(alpha(image, 16, 27) + alpha(image, 16, 26)).as("아래").isGreaterThan(0);
        assertThat(alpha(image, 5, 16) + alpha(image, 6, 16)).as("왼쪽").isGreaterThan(0);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"dark", "light"})
    void checkIsTickWithOkColor(String theme) {
        // when — 경로 복사의 복사됨 표시(#312)
        BufferedImage image = onEdt(() -> {
            LookAndFeel previous = UIManager.getLookAndFeel();
            try {
                UIManager.setLookAndFeel(theme.equals("dark") ? new SoftDarkLaf() : new SoftLightLaf());
                ToolkitIcon icon = new ToolkitIcon(ToolkitIcon.Shape.CHECK, ColorToken.OK, SIZE);
                assertThat(icon.shape()).isEqualTo(ToolkitIcon.Shape.CHECK);
                return paint(icon);
            } finally {
                UIManager.setLookAndFeel(previous);
            }
        });

        // then ✓ — 아래 꼭짓점과 오른쪽 위 끝에 선이 있고, 왼쪽 위 · 가운데 위는 비어 있다
        assertThat(alpha(image, 14, 23) + alpha(image, 14, 22)).as("아래 꼭짓점").isGreaterThan(0);
        assertThat(alpha(image, 25, 10) + alpha(image, 25, 11)).as("오른쪽 위 끝").isGreaterThan(0);
        assertThat(alpha(image, 8, 8)).as("왼쪽 위").isZero();
        assertThat(alpha(image, 14, 8)).as("가운데 위").isZero();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"dark", "light"})
    void plugHasTwoProngsBodyAndCord(String theme) {
        // when — 사용률 카드의 연결 방법(#366)
        BufferedImage image = onEdt(() -> {
            LookAndFeel previous = UIManager.getLookAndFeel();
            try {
                UIManager.setLookAndFeel(theme.equals("dark") ? new SoftDarkLaf() : new SoftLightLaf());
                return paint(new ToolkitIcon(ToolkitIcon.Shape.PLUG, ColorToken.MUTED, SIZE));
            } finally {
                UIManager.setLookAndFeel(previous);
            }
        });

        // then 위로 나온 핀 둘, 그 아래 몸통, 몸통에서 내려가는 선
        assertThat(alpha(image, 11, 8) + alpha(image, 12, 8)).as("왼쪽 핀").isGreaterThan(0);
        assertThat(alpha(image, 19, 8) + alpha(image, 20, 8)).as("오른쪽 핀").isGreaterThan(0);
        assertThat(alpha(image, 16, 8)).as("핀 사이").isZero();
        assertThat(alpha(image, 16, 11) + alpha(image, 16, 12)).as("몸통 위").isGreaterThan(0);
        assertThat(alpha(image, 16, 25) + alpha(image, 15, 25)).as("선").isGreaterThan(0);
        assertThat(alpha(image, 8, 25)).as("선 옆").isZero();
    }

    private static BufferedImage paint(ToolkitIcon icon) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            icon.paintIcon(new JLabel(), g, 0, 0);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >>> 24;
    }

    private interface Action<T> {
        T run() throws Exception;
    }

    private static <T> T onEdt(Action<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(action.run());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        }
        return result.get();
    }
}
