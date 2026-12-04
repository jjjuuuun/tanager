package tanager.ui.notice;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.UIManager;
import tanager.ui.chrome.ChromeIcon;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Spacing;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;
import tanager.ui.toolkit.ToolkitIcon;

/**
 * 알림 아이콘을 누르면 뜨는 카드(#391): 제목 / 줄마다 ⚠ · ⓘ · 시각 · 한 줄 요약(경로는 가운데를 줄인다) · 경로 복사. 줄을 누르면 전체 문장이
 * 펼쳐진다. 툴팁은 전체 문장과 경로다. 줄이 많으면 카드 안에서 스크롤한다. 포커스를 받지 않는다 — 키보드는 터미널에 남는다. EDT 에서만 만진다.
 */
final class NoticeCard extends JPanel {
    /** 카드 폭. 한 줄 요약이 이 안에서 말줄임으로 끝난다. */
    static final int WIDTH = 400;
    /** 줄 목록이 이보다 길면 스크롤한다. */
    static final int MAX_LIST_HEIGHT = 320;

    private static final int GAP = 8;
    private static final int ICON = 14;
    private static final int COPY_SLOT = 24;

    private final Consumer<String> copy;
    private final ZoneId zone;
    private final Runnable resized;
    private final Rows rows = new Rows();
    private final JScrollPane scroll = new JScrollPane(rows);
    private final JLabel empty = new JLabel(Msg.NOTICES_EMPTY.text());
    private final Set<Long> expanded = new HashSet<>();
    private final List<Row> shown = new ArrayList<>();
    private List<NoticeEntry> entries = List.of();
    private Instant now = Instant.EPOCH;

    /**
     * @param copy 경로 복사 단추를 눌렀다 — 전체 경로를 받는다
     * @param resized 줄을 펼치거나 접어 크기가 바뀌었다 — 떠 있으면 자리를 다시 맞춘다
     */
    NoticeCard(Consumer<String> copy, ZoneId zone, Runnable resized) {
        super(new BorderLayout(GAP, GAP));
        this.copy = Objects.requireNonNull(copy, "copy");
        this.zone = Objects.requireNonNull(zone, "zone");
        this.resized = Objects.requireNonNull(resized, "resized");
        Themed.background(this, ColorToken.HEADER);
        setBorder(BorderFactory.createCompoundBorder(
                Themed.line(1, 1, 1, 1, ColorToken.BORDER),
                BorderFactory.createEmptyBorder(
                        Spacing.POPUP_Y.px() + Spacing.ROW_Y.px(),
                        Spacing.ROW_X.px(),
                        Spacing.POPUP_Y.px() + Spacing.ROW_Y.px(),
                        Spacing.ROW_X.px())));
        JLabel title = Themed.foreground(new JLabel(Msg.NOTICES_TITLE.text()), ColorToken.TEXT);
        Themed.foreground(empty, ColorToken.MUTED);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setFocusable(false);
        JPanel body = clear(new JPanel(new BorderLayout()));
        body.add(scroll, BorderLayout.CENTER);
        body.add(empty, BorderLayout.SOUTH);
        add(title, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
    }

    /** 목록을 새로 그린다. 시각은 {@code now} 기준(오늘이면 시:분). */
    void show(List<NoticeEntry> next, Instant at) {
        this.entries = List.copyOf(next);
        this.now = Objects.requireNonNull(at, "at");
        Set<Long> alive = new HashSet<>();
        for (NoticeEntry entry : entries) {
            alive.add(entry.id());
        }
        expanded.retainAll(alive);
        rebuild();
    }

    private void rebuild() {
        rows.removeAll();
        shown.clear();
        for (NoticeEntry entry : entries) {
            Row row = new Row(entry);
            shown.add(row);
            rows.add(row.panel);
        }
        empty.setVisible(entries.isEmpty());
        scroll.setVisible(!entries.isEmpty());
        int height = Math.min(rows.getPreferredSize().height, MAX_LIST_HEIGHT);
        scroll.setPreferredSize(new Dimension(WIDTH, height));
        // 화면에 없는 동안에도 다음에 띄울 크기가 맞게
        invalidate();
        revalidate();
        repaint();
    }

    private void toggle(NoticeEntry entry) {
        if (!expanded.remove(entry.id())) {
            expanded.add(entry.id());
        }
        rebuild();
        resized.run();
    }

    // 펼친 문장이 들어갈 폭: 카드 안쪽에서 아이콘 · 복사 단추 · 사이 간격 · 줄이 많을 때 생기는 세로 스크롤바를 뺀다
    private static int textWidth() {
        return WIDTH - ICON - COPY_SLOT - 2 * GAP - Math.max(0, UIManager.getInt("ScrollBar.width"));
    }

    /** 알림 한 줄. */
    private final class Row {
        final JPanel panel = clear(new JPanel(new BorderLayout(GAP, 0)));
        final NoticeEntry entry;
        final JLabel glyph;
        final JLabel time;
        final JLabel summary;
        final JLabel full = new JLabel();
        final List<String> fullLines;
        final Optional<JButton> copyButton;

        Row(NoticeEntry entry) {
            this.entry = entry;
            ChromeIcon.Shape shape = shape(entry.level());
            this.glyph = new JLabel(new ChromeIcon(
                    shape,
                    ICON,
                    Optional.of(entry.level() == NoticeLevel.WARNING ? ColorToken.WARN : ColorToken.MUTED)));
            glyph.setVerticalAlignment(JLabel.TOP);
            glyph.getAccessibleContext()
                    .setAccessibleName(
                            entry.level() == NoticeLevel.WARNING
                                    ? Msg.NOTICES_LEVEL_WARNING.text()
                                    : Msg.NOTICES_LEVEL_INFO.text());
            this.time = Themed.foreground(
                    new JLabel(NoticeLines.time(entry.at(), now, zone)),
                    entry.unread() ? ColorToken.WARN : ColorToken.MUTED);
            this.summary = Themed.foreground(new JLabel(NoticeLines.summary(entry)), ColorToken.TEXT);
            // 한 줄 칸 — 넘치면 JLabel 이 끝을 말줄임으로 자른다
            summary.setMinimumSize(new Dimension(0, summary.getPreferredSize().height));
            summary.setPreferredSize(new Dimension(1, summary.getPreferredSize().height));
            summary.setToolTipText(tooltip(entry));
            FontMetrics metrics = full.getFontMetrics(full.getFont());
            this.fullLines = NoticeLines.wrap(entry.text(), textWidth(), metrics::stringWidth);
            full.setText(Html.lines(fullLines));
            Themed.foreground(full, ColorToken.TEXT);
            full.setVisible(expanded.contains(entry.id()));
            JPanel line = clear(new JPanel(new BorderLayout(GAP, 0)));
            line.add(time, BorderLayout.WEST);
            line.add(summary, BorderLayout.CENTER);
            JPanel text = clear(new JPanel(new BorderLayout(0, Spacing.ROW_Y.px())));
            text.add(line, BorderLayout.NORTH);
            text.add(full, BorderLayout.CENTER);
            panel.add(glyph, BorderLayout.WEST);
            panel.add(text, BorderLayout.CENTER);
            this.copyButton = entry.path().map(path -> copyButton(path));
            copyButton.ifPresent(button -> panel.add(button, BorderLayout.EAST));
            panel.setBorder(BorderFactory.createEmptyBorder(Spacing.ROW_Y.px(), 0, Spacing.ROW_Y.px(), 0));
            panel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            panel.setToolTipText(Msg.NOTICES_EXPAND.text());
            MouseAdapter toggles = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    toggle(entry);
                }
            };
            // 툴팁이 붙은 글자 칸은 마우스 일을 부모로 넘기지 않는다 — 칸마다 단다
            for (JComponent part : List.of(panel, glyph, time, summary, full)) {
                part.addMouseListener(toggles);
            }
        }

        private JButton copyButton(String path) {
            JButton button = new JButton(new ToolkitIcon(ToolkitIcon.Shape.COPY, ColorToken.MUTED, ICON));
            button.setFocusable(false);
            button.setContentAreaFilled(false);
            button.setBorderPainted(false);
            button.setMargin(new Insets(0, 0, 0, 0));
            button.setPreferredSize(new Dimension(COPY_SLOT, COPY_SLOT));
            button.setToolTipText(Msg.NOTICES_COPY_PATH.text());
            button.getAccessibleContext().setAccessibleName(Msg.NOTICES_COPY_PATH.text());
            button.addActionListener(e -> copy.accept(path));
            return button;
        }
    }

    // 툴팁: 전체 문장, 경로가 있으면 그 아래 전체 경로. 툴팁 기준 폭에서 줄을 바꾸고 긴 경로는 쪼갠다
    private static String tooltip(NoticeEntry entry) {
        JLabel probe = new JLabel();
        FontMetrics metrics = probe.getFontMetrics(
                Optional.ofNullable(UIManager.getFont("ToolTip.font")).orElseGet(probe::getFont));
        int width = Spacing.TOOLTIP_WIDTH.px();
        List<String> lines = new ArrayList<>(NoticeLines.wrap(entry.text(), width, metrics::stringWidth));
        entry.path()
                .filter(path -> !entry.text().contains(path))
                .ifPresent(path -> lines.addAll(NoticeLines.wrap(path, width, metrics::stringWidth)));
        return Html.lines(lines);
    }

    private static ChromeIcon.Shape shape(NoticeLevel level) {
        return switch (level) {
            case WARNING -> ChromeIcon.Shape.WARNING;
            case INFO -> ChromeIcon.Shape.INFO;
        };
    }

    private static JPanel clear(JPanel panel) {
        panel.setOpaque(false);
        return panel;
    }

    // 테마를 바꿔도 바탕이 남지 않게 토큰에서 읽는다
    @Override
    protected void paintComponent(Graphics g) {
        g.setColor(ThemeColors.get(ColorToken.HEADER));
        g.fillRect(0, 0, getWidth(), getHeight());
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        Insets insets = getInsets();
        return new Dimension(WIDTH + insets.left + insets.right, size.height);
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    /** 줄 목록 — 폭은 카드를 따르고(가로 스크롤 없음) 높이만 스크롤한다. */
    private static final class Rows extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return Spacing.ROW_Y.px() * 4;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return visible.height;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    // ---- 테스트 ----

    int rowCount() {
        return shown.size();
    }

    String summary(int row) {
        return shown.get(row).summary.getText();
    }

    String time(int row) {
        return shown.get(row).time.getText();
    }

    String tooltip(int row) {
        return shown.get(row).summary.getToolTipText();
    }

    Optional<JButton> copyButton(int row) {
        return shown.get(row).copyButton;
    }

    ChromeIcon.Shape glyph(int row) {
        return ((ChromeIcon) shown.get(row).glyph.getIcon()).shape();
    }

    void toggle(int row) {
        toggle(shown.get(row).entry);
    }

    boolean expanded(int row) {
        return shown.get(row).full.isVisible();
    }

    String fullText(int row) {
        return String.join("", shown.get(row).fullLines);
    }

    boolean emptyShown() {
        return empty.isVisible();
    }
}
