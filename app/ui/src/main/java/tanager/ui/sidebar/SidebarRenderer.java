package tanager.ui.sidebar;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import javax.swing.Icon;
import javax.swing.JTree;
import javax.swing.JViewport;
import javax.swing.SwingConstants;
import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import tanager.domain.history.ConversationRef;
import tanager.domain.history.RunningTask;
import tanager.ui.html.Html;
import tanager.ui.i18n.Messages;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Loading;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;

/**
 * 사이드바 노드 그리기. 색은 테마 토큰만 쓴다(ArchUnit {@code colorsOnlyFromThemeTokens}).
 *
 * <p>줄은 트리 폭에 맞춘다(ADR-0006 개정 #203 — 이름 · 요약은 한 줄 말줄임). 폭을 넘는 글자는 끝을 줄이고, 줄 오른쪽에 붙는 것(Claude 사용
 * 표시 · 대화 날짜)은 오른쪽 끝에 붙인다. 트리 폭을 모르면(화면에 놓이기 전) 글자에 맞춘다.
 *
 * <p>실행 중인 대화가 돌리는 일 줄(#378)은 {@link TaskLine} 이 그리고, 경과 시간은 그릴 때마다 {@code now} 로 잰다.
 *
 * <p>대화를 처음 읽는 중(#387)이면 말풍선 대신 도는 원호(지금 각도는 {@code turn})나, 애니메이션을 껐으면 작은 글자를 붙인다.
 */
final class SidebarRenderer extends DefaultTreeCellRenderer {
    private static final int RIGHT_MARGIN = 4;
    private static final int MIN_GAP = 6;
    private static final float SMALL_POINTS = 12f;

    private final ConversationLine line = new ConversationLine();
    private final TaskLine taskLine = new TaskLine();
    private final DoubleSupplier turn;
    private final Supplier<Instant> now;
    private final Messages messages;
    private final int defaultGap = getIconTextGap();
    // 이번 줄이 차지할 폭(모르면 음수)과 오른쪽 끝까지 채울지
    private int available = -1;
    private boolean fill;
    // Claude Code 가 입력을 기다리는 창에서 도는 대화(#375)
    private Set<ConversationRef> awaiting = Set.of();

    /** 입력을 기다리는 창에서 도는 대화들 — 다음 그리기부터 초록 점 옆에 경고색 점을 찍는다(#375). */
    void awaiting(Set<ConversationRef> conversations) {
        awaiting = Set.copyOf(conversations);
    }

    /** @param turn 준비 중 표시의 지금 각도(0..1 바퀴) */
    SidebarRenderer(DoubleSupplier turn) {
        this(turn, Instant::now, Messages.of(Locale.getDefault(Locale.Category.DISPLAY)));
    }

    /**
     * @param now 일 줄의 경과 시간을 잴 지금 시각(#378)
     * @param messages 경과 시간을 쓸 화면 언어
     */
    SidebarRenderer(DoubleSupplier turn, Supplier<Instant> now, Messages messages) {
        this.turn = Objects.requireNonNull(turn, "turn");
        this.now = Objects.requireNonNull(now, "now");
        this.messages = Objects.requireNonNull(messages, "messages");
    }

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
        boolean taskRow = item.kind() == SidebarItem.Kind.TASK || item.kind() == SidebarItem.Kind.MORE_TASKS;
        // 일 줄은 TaskLine 이 그린다 — 사용자 글자(일 이름)를 라벨에 넣어 HTML 로 해석시키지 않는다
        setText(
                taskRow
                        ? ""
                        : item.secondary()
                                .map(alias -> "<html>" + Html.escape(item.label()) + " <font color=\""
                                        + hex(ColorToken.MUTED) + "\">" + Html.escape(alias) + "</font></html>")
                                .orElse(item.label()));
        setToolTipText(item.tooltip().orElse(null));
        setForeground(ThemeColors.get(colorOf(item)));
        switch (item.kind()) {
            case CONVERSATION, MORE_CONVERSATIONS, TASK, MORE_TASKS -> setIcon(null);
            case PINNED_SECTION, PINNED, ENVIRONMENT, FOLDER -> {}
        }
        if (item.kind() == SidebarItem.Kind.MORE_TASKS) {
            taskLine.setForeground(getForeground());
            taskLine.setToolTipText(getToolTipText());
            taskLine.showMore(item.label(), getFont(), available);
            return taskLine;
        }
        switch (item.decoration()) {
            case SidebarItem.Decoration.Task task -> {
                taskLine.setForeground(getForeground());
                taskLine.setToolTipText(getToolTipText());
                taskLine.show(task.task(), elapsed(task.task()), getFont(), available);
                return taskLine;
            }
            case SidebarItem.Decoration.Dated dated -> {
                line.setForeground(getForeground());
                line.setToolTipText(getToolTipText());
                line.show(
                        item.label(),
                        dated.date(),
                        dated.highlight(),
                        dated.running(),
                        // 초록 점(실행 중) 옆에만 — 복원 대기 · 잠시 남은 옛 대화 줄에는 그리지 않는다
                        dated.running() && awaits(item.key()),
                        getFont(),
                        available);
                return line;
            }
            case SidebarItem.Decoration.ClaudeUse claude -> trailing(claudeUse(claude.conversations()));
            case SidebarItem.Decoration.Pending pending -> trailing(loadingIcon(pending.look()));
            case SidebarItem.Decoration.None _ -> {}
        }
        return this;
    }

    private String elapsed(RunningTask task) {
        return task.elapsed(now.get())
                .map(duration -> TaskElapsed.compact(duration, messages))
                .orElse("");
    }

    private boolean awaits(NodeKey key) {
        return key instanceof NodeKey.Conversation(var source, var id)
                && awaiting.contains(new ConversationRef(source, id));
    }

    private Icon claudeUse(int conversations) {
        Font small = getFont().deriveFont(SMALL_POINTS);
        return ConversationIcon.claudeUse(conversations, small, getFontMetrics(small));
    }

    private Icon loadingIcon(Loading.Look look) {
        if (look.spins()) {
            return LoadingIcon.spinning(turn.getAsDouble());
        }
        Font small = getFont().deriveFont(SMALL_POINTS);
        Msg text = switch (look.stage()) {
            case READING -> Msg.SIDEBAR_LOADING;
            case SLOW -> Msg.SIDEBAR_LOADING_SLOW;
        };
        return LoadingIcon.text(text.text(), small, getFontMetrics(small));
    }

    // 말풍선 + 대화 수(또는 준비 중 표시)를 글자 뒤 오른쪽 끝에 둔다: 아이콘을 글자 뒤에 놓고 사이 간격으로 오른쪽 끝까지 민다
    private void trailing(Icon icon) {
        setIcon(icon);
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

    // 검색어에 맞은 노드는 강조색(#85), 숨긴 · 사라진 폴더는 흐리게(#86 · #186). 대화 줄은 맞은 부분만 강조하고(#219), 보관한 대화(실행 중 ·
    // 보관한 대화 보기로 보이는 것)만 흐리게 그린다(#377)
    private static ColorToken colorOf(SidebarItem item) {
        return switch (item.kind()) {
            case CONVERSATION -> item.hidden() ? ColorToken.MUTED : ColorToken.TEXT;
            case TASK -> ColorToken.TEXT;
            case MORE_CONVERSATIONS, MORE_TASKS, ENVIRONMENT, PINNED_SECTION -> ColorToken.MUTED;
            case PINNED, FOLDER -> {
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
}
