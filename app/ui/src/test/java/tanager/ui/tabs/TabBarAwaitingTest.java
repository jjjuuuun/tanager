package tanager.ui.tabs;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.swing.JComponent;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.shared.PaneId;
import tanager.domain.shared.TabId;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Motion;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.SoftLightLaf;
import tanager.ui.theme.ThemeColors;

/** 기다리는 창이 든 탭의 표시(#375): 탭 글자 앞의 경고색 점. */
class TabBarAwaitingTest {
    private static final TabId T1 = new TabId("t1");
    private static final TabId T2 = new TabId("t2");
    private static final Motion INSTANT = new Motion(Duration.ZERO, false);

    private LookAndFeel previous;

    @BeforeEach
    void installTheme() throws Exception {
        previous = UIManager.getLookAndFeel();
        UIManager.setLookAndFeel(new SoftDarkLaf());
    }

    @AfterEach
    void restoreTheme() throws Exception {
        UIManager.setLookAndFeel(previous);
    }

    private static TabBar bar() {
        TabBar bar = new TabBar(new NoActions(), () -> INSTANT);
        bar.component().setSize(1000, TabBar.HEIGHT);
        bar.show(
                List.of(
                        new TabBar.Entry(T1, new TabTitle.Auto("bash", Optional.of("api"))),
                        new TabBar.Entry(T2, new TabTitle.Auto("cmd", Optional.of("work")))),
                0);
        bar.component().doLayout();
        return bar;
    }

    private static int pixel(TabBar bar, Point at) {
        BufferedImage image = new BufferedImage(1000, TabBar.HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        bar.component().paint(g);
        g.dispose();
        return image.getRGB(at.x, at.y) & 0xFFFFFF;
    }

    private static int warn() {
        return ThemeColors.get(ColorToken.WARN).getRGB() & 0xFFFFFF;
    }

    @Test
    @DisplayName("기다리는 창이 든 탭에만 경고색 점을 그린다 — 활성 탭이든 아니든")
    void awaitingTabsGetDot() {
        // given
        TabBar bar = bar();

        // when
        bar.awaiting(Set.of(T2));

        // then
        assertThat(pixel(bar, bar.awaitingDot(1))).isEqualTo(warn());
        assertThat(pixel(bar, bar.awaitingDot(0))).isNotEqualTo(warn());

        // when — 활성 탭도
        bar.awaiting(Set.of(T1, T2));

        // then
        assertThat(pixel(bar, bar.awaitingDot(0))).isEqualTo(warn());
    }

    @Test
    @DisplayName("기다림이 풀리면 점이 사라진다")
    void clearingRemovesDot() {
        // given
        TabBar bar = bar();
        bar.awaiting(Set.of(T2));

        // when
        bar.awaiting(Set.of());

        // then
        assertThat(pixel(bar, bar.awaitingDot(1))).isNotEqualTo(warn());
    }

    @Test
    @DisplayName("라이트 테마에서도 그때 테마의 경고색이다")
    void followsTheme() throws Exception {
        // given
        UIManager.setLookAndFeel(new SoftLightLaf());
        TabBar bar = bar();

        // when
        bar.awaiting(Set.of(T2));

        // then
        assertThat(pixel(bar, bar.awaitingDot(1))).isEqualTo(warn());
    }

    private static final class NoActions implements TabBar.Actions {
        @Override
        public void select(TabId tab) {}

        @Override
        public void close(TabId tab) {}

        @Override
        public void rename(TabId tab, Optional<String> name) {}

        @Override
        public void move(TabId tab, int toIndex) {}

        @Override
        public void create() {}

        @Override
        public void movePane(PaneId pane, TabId tab) {}

        @Override
        public void movePaneToNewTab(PaneId pane) {}

        @Override
        public void editingEnded() {}

        @Override
        public void chooseShell(JComponent invoker) {}
    }

    @Test
    @DisplayName("기다리는 탭의 툴팁은 입력 대기를 글로도 알린다 — 점의 색만으로 알리지 않는다")
    void awaitingTabTooltipSaysSo() {
        // given
        TabBar bar = bar();
        bar.awaiting(Set.of(T2));

        // when
        String awaitingTip = tooltipAt(bar, bar.awaitingDot(1));
        String otherTip = tooltipAt(bar, bar.awaitingDot(0));

        // then
        assertThat(awaitingTip)
                .isEqualTo(Msg.TAB_AWAITING_INPUT.text(new TabTitle.Auto("cmd", Optional.of("work")).text()));
        assertThat(otherTip).isNull();
    }

    private static String tooltipAt(TabBar bar, Point dot) {
        MouseEvent over = new MouseEvent(
                bar.component(), MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, dot.x + 20, dot.y, 0, false);
        return bar.component().getToolTipText(over);
    }
}
