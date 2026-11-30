package tanager.ui.sidebar;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.Icon;
import javax.swing.JTree;
import javax.swing.JViewport;
import javax.swing.SwingConstants;
import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import tanager.ui.html.Html;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 사이드바 노드 그리기. 색은 테마 토큰만 쓴다(ArchUnit {@code colorsOnlyFromThemeTokens}).
 *
 * <p>줄은 트리 폭에 맞춘다(ADR-0006 개정 #203 — 이름 · 요약은 한 줄 말줄임). 폭을 넘는 글자는 끝을 줄이고, 줄 오른쪽에 붙는 것(Claude 사용
 * 표시 · 대화 날짜)은 오른쪽 끝에 붙인다. 트리 폭을 모르면(화면에 놓이기 전) 글자에 맞춘다.
 */
final class SidebarRenderer extends DefaultTreeCellRenderer {
    private static final int DOT = 8;
    private static final int RIGHT_MARGIN = 4;
    private static final int MIN_GAP = 6;
    private static final float SMALL_POINTS = 12f;

    private final ConversationLine line = new ConversationLine();
    private final int defaultGap = getIconTextGap();
    // 이번 줄이 차지할 폭(모르면 음수)과 오른쪽 끝까지 채울지
    private int available = -1;
    private boolean fill;

    @Override
    public Component getTreeCellRendererComponent(
            JTree tree, Object value, boolean selected, boolean expanded, boolean leaf, int row, boolean hasFocus) {
        super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
        setHorizontalTextPosition(SwingConstants.TRAILING);
        setIconTextGap(defaultGap);
        available = -1;
        fill = false;
        if (!(value instanceof DefaultMutableTreeNode node) || !(node.getUserObject() instanceof SidebarItem item)) {
            return this;
        }
        available = availableWidth(tree, node);
        setText(item.secondary()
                .map(alias -> "<html>" + Html.escape(item.label()) + " <font color=\"" + hex(ColorToken.MUTED) + "\">"
                        + Html.escape(alias) + "</font></html>")
                .orElse(item.label()));
        setToolTipText(item.tooltip().orElse(null));
        setForeground(ThemeColors.get(colorOf(item)));
        switch (item.kind()) {
            case SESSION_RUNNING -> setIcon(new Dot(ColorToken.OK));
            case SESSION_EXITED -> setIcon(new Dot(ColorToken.BAD));
            case CONVERSATION_GROUP -> setIcon(ConversationIcon.group(getFont(), getFontMetrics(getFont())));
            case CONVERSATION, MORE_CONVERSATIONS -> setIcon(null);
            case PINNED_SECTION, PINNED, ENVIRONMENT, FOLDER -> {}
        }
        switch (item.decoration()) {
            case SidebarItem.Decoration.Dated dated -> {
                line.setForeground(getForeground());
                line.setToolTipText(getToolTipText());
                line.show(item.label(), dated.date(), dated.highlight(), getFont(), available);
                return line;
            }
            case SidebarItem.Decoration.ClaudeUse claude -> trailing(claude.conversations());
            case SidebarItem.Decoration.None _ -> {}
        }
        return this;
    }

    // 말풍선 + 대화 수를 글자 뒤 오른쪽 끝에 둔다: 아이콘을 글자 뒤에 놓고 사이 간격으로 오른쪽 끝까지 민다
    private void trailing(int conversations) {
        Font small = getFont().deriveFont(SMALL_POINTS);
        setIcon(ConversationIcon.claudeUse(conversations, small, getFontMetrics(small)));
        setHorizontalTextPosition(SwingConstants.LEADING);
        if (available > 0) {
            int natural = super.getPreferredSize().width;
            setIconTextGap(Math.max(MIN_GAP, defaultGap + available - natural));
            fill = true;
        }
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        // HTML 글자(별칭)는 좁히면 줄을 바꾸므로 줄이지 않는다
        if (available > 0 && !getText().startsWith("<html>")) {
            size.width = fill ? Math.max(size.width, available) : Math.min(size.width, available);
        }
        return size;
    }

    // 트리 폭 - 이 줄의 들여쓰기(BasicTreeUI: 단계마다 왼쪽 + 오른쪽 들여쓰기). 트리가 뷰포트에 놓이기 전이면 모른다
    private static int availableWidth(JTree tree, DefaultMutableTreeNode node) {
        Container parent = tree.getParent();
        if (!(parent instanceof JViewport viewport)
                || viewport.getWidth() <= 0
                || !(tree.getUI() instanceof BasicTreeUI ui)) {
            return -1;
        }
        int depth = node.getLevel() - (tree.isRootVisible() ? 0 : 1) + (tree.getShowsRootHandles() ? 1 : 0);
        int x = tree.getInsets().left + (ui.getLeftChildIndent() + ui.getRightChildIndent()) * depth;
        return viewport.getWidth() - x - RIGHT_MARGIN;
    }

    // 검색어에 맞은 노드는 강조색(#85), 숨긴 · 사라진 폴더는 흐리게(#86 · #186). 대화 줄은 흐리지 않고 맞은 부분만 강조한다(#219)
    private static ColorToken colorOf(SidebarItem item) {
        return switch (item.kind()) {
            case CONVERSATION, CONVERSATION_GROUP -> ColorToken.TEXT;
            case MORE_CONVERSATIONS, ENVIRONMENT, PINNED_SECTION -> ColorToken.MUTED;
            case PINNED, FOLDER, SESSION_RUNNING, SESSION_EXITED -> {
                if (item.matched()) {
                    yield ColorToken.ACCENT;
                }
                yield item.hidden() || item.missing() ? ColorToken.MUTED : ColorToken.TEXT;
            }
        };
    }

    private static String hex(ColorToken token) {
        return String.format("#%06x", ThemeColors.get(token).getRGB() & 0xFFFFFF);
    }

    /** 세션 상태 점(실행 중 = ok, 끝남 = bad). */
    private record Dot(ColorToken token) implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color color = ThemeColors.get(token);
                g2.setColor(color);
                g2.fillOval(x + 2, y + (getIconHeight() - DOT) / 2, DOT, DOT);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return DOT + 4;
        }

        @Override
        public int getIconHeight() {
            return DOT + 4;
        }
    }
}
