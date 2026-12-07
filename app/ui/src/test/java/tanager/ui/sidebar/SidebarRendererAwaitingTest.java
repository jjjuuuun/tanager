package tanager.ui.sidebar;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.Optional;
import java.util.Set;
import javax.swing.JTree;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;
import javax.swing.tree.DefaultMutableTreeNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.history.ConversationId;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;
import tanager.ui.motion.Loading;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.SoftDarkLaf;
import tanager.ui.theme.ThemeColors;

/** 사이드바 트리의 실행 중 대화 줄: 기다리는 창에서 도는 대화는 초록 점 옆에 경고색 점(#375). */
class SidebarRendererAwaitingTest {
    private static final ConversationId ID = new ConversationId("c1");
    private static final ConversationRef TALK = new ConversationRef(VisitSource.CLAUDE_CODE, ID);
    private static final int WIDTH = 320;
    private static final int HEIGHT = 24;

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

    private static SidebarItem conversation(boolean running) {
        return new SidebarItem(
                new NodeKey.Conversation(VisitSource.CLAUDE_CODE, ID),
                "작업 정리",
                Optional.empty(),
                Optional.empty(),
                SidebarItem.Kind.CONVERSATION,
                false,
                Optional.empty(),
                false,
                false,
                new SidebarItem.Decoration.Dated("1h", Optional.empty(), running));
    }

    private static SidebarItem loadingFolder() {
        return new SidebarItem(
                new NodeKey.Environment(new ShellEnvironment.Wsl("Ubuntu")),
                "Ubuntu",
                Optional.empty(),
                Optional.empty(),
                SidebarItem.Kind.ENVIRONMENT,
                false,
                Optional.empty(),
                false,
                false,
                new SidebarItem.Decoration.Pending(new Loading.Look(Loading.Stage.READING, true)));
    }

    private static ConversationLine render(SidebarRenderer renderer, SidebarItem item) {
        Component c = renderer.getTreeCellRendererComponent(
                new JTree(), new DefaultMutableTreeNode(item), false, false, true, 0, false);
        assertThat(c).isInstanceOf(ConversationLine.class);
        ConversationLine line = (ConversationLine) c;
        line.setSize(WIDTH, HEIGHT);
        return line;
    }

    private static int pixel(ConversationLine line, Point at) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        line.paint(g);
        g.dispose();
        return image.getRGB(at.x, at.y) & 0xFFFFFF;
    }

    private static int rgb(ColorToken token) {
        return ThemeColors.get(token).getRGB() & 0xFFFFFF;
    }

    @Test
    @DisplayName("기다리는 창의 대화는 초록 점 옆에 경고색 점이 있다")
    void awaitingConversationGetsWarnDot() {
        // given
        SidebarRenderer renderer = new SidebarRenderer(() -> 0);
        renderer.awaiting(Set.of(TALK));

        // when
        ConversationLine line = render(renderer, conversation(true));

        // then
        assertThat(pixel(line, line.runningDot())).isEqualTo(rgb(ColorToken.OK));
        assertThat(pixel(line, line.awaitingDot())).isEqualTo(rgb(ColorToken.WARN));
    }

    @Test
    @DisplayName("기다리지 않는 대화에는 경고색 점이 없다")
    void otherConversationHasNoWarnDot() {
        // given
        SidebarRenderer renderer = new SidebarRenderer(() -> 0);

        // when
        ConversationLine line = render(renderer, conversation(true));

        // then
        assertThat(pixel(line, line.runningDot())).isEqualTo(rgb(ColorToken.OK));
        assertThat(pixel(line, line.awaitingDot())).isNotEqualTo(rgb(ColorToken.WARN));
    }

    @Test
    @DisplayName("실행 중이 아닌 대화 줄(복원 대기 · 잠시 남은 옛 대화)에는 기다림 점을 그리지 않는다")
    void notRunningConversationHasNoWarnDot() {
        // given
        SidebarRenderer renderer = new SidebarRenderer(() -> 0);
        renderer.awaiting(Set.of(TALK));

        // when
        ConversationLine line = render(renderer, conversation(false));

        // then
        assertThat(pixel(line, line.awaitingDot())).isNotEqualTo(rgb(ColorToken.WARN));
        assertThat(pixel(line, line.runningDot())).isNotEqualTo(rgb(ColorToken.WARN));
    }

    @Test
    @DisplayName("준비 중 원호(#401)가 도는 줄과 기다리는 대화 줄을 한 렌더러가 번갈아 그려도 서로 섞이지 않는다")
    void loadingArcAndAwaitingDotCoexist() {
        // given
        SidebarRenderer renderer = new SidebarRenderer(() -> 0.25);
        renderer.awaiting(Set.of(TALK));

        // when
        Component env = renderer.getTreeCellRendererComponent(
                new JTree(), new DefaultMutableTreeNode(loadingFolder()), false, false, false, 0, false);
        boolean arc = env == renderer && renderer.getIcon() instanceof LoadingIcon;
        ConversationLine line = render(renderer, conversation(true));
        Component again = renderer.getTreeCellRendererComponent(
                new JTree(), new DefaultMutableTreeNode(loadingFolder()), false, false, false, 1, false);

        // then
        assertThat(arc).as("환경 줄은 준비 중 원호").isTrue();
        assertThat(pixel(line, line.runningDot())).isEqualTo(rgb(ColorToken.OK));
        assertThat(pixel(line, line.awaitingDot())).isEqualTo(rgb(ColorToken.WARN));
        assertThat(again).isSameAs(renderer);
        assertThat(renderer.getIcon()).isInstanceOf(LoadingIcon.class);
    }

    @Test
    @DisplayName("기다림이 풀리면 다음 그리기부터 점이 없다")
    void clearingRemovesDot() {
        // given
        SidebarRenderer renderer = new SidebarRenderer(() -> 0);
        renderer.awaiting(Set.of(TALK));
        render(renderer, conversation(true));

        // when
        renderer.awaiting(Set.of());
        ConversationLine line = render(renderer, conversation(true));

        // then
        assertThat(pixel(line, line.awaitingDot())).isNotEqualTo(rgb(ColorToken.WARN));
    }
}
