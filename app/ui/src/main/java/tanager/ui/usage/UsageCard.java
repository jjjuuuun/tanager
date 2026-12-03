package tanager.ui.usage;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import tanager.ui.html.Html;
import tanager.ui.i18n.Msg;
import tanager.ui.motion.Motion;
import tanager.ui.motion.Spin;
import tanager.ui.status.LevelTone;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Spacing;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;
import tanager.ui.toolkit.ToolkitIcon;

/**
 * 사용률 아이콘에 마우스를 올리면 뜨는 막대(FR-TK-11, #326): 제목 · 연결 방법 · ↻ / 줄마다 이름 · 막대 · % · 초기화 / 어디 · 언제 기준. 값이 없으면 막대
 * 대신 안내다. 포커스를 받지 않는다 — 키보드는 터미널에 남는다. EDT 에서만 만진다.
 */
final class UsageCard extends JPanel {
    private static final int GAP = 8;
    private static final int ICON = 14;

    private final JPanel rows = new JPanel(new GridBagLayout());
    private final JLabel basis = new JLabel();
    private final JLabel guide = new JLabel();
    private final ToolkitIcon refreshIcon = new ToolkitIcon(ToolkitIcon.Shape.REFRESH, ColorToken.MUTED, ICON);
    private final JButton refresh = new JButton(refreshIcon);
    private final JButton connect = new JButton(new ToolkitIcon(ToolkitIcon.Shape.PLUG, ColorToken.MUTED, ICON));
    private final Spin spin;
    private int rowCount;

    /** 막대에서 부르는 일. */
    interface Actions {
        /** 파일을 다시 읽는다 — 끝나면 {@code done}(EDT). */
        void refresh(Runnable done);

        /** 연결 방법 창을 띄운다. */
        void connect();
    }

    UsageCard(Supplier<Motion> motion, Actions actions) {
        super(new BorderLayout(GAP, GAP));
        Objects.requireNonNull(actions, "actions");
        Themed.background(this, ColorToken.HEADER);
        setBorder(BorderFactory.createCompoundBorder(
                Themed.line(1, 1, 1, 1, ColorToken.BORDER),
                BorderFactory.createEmptyBorder(
                        Spacing.POPUP_Y.px() + Spacing.ROW_Y.px(),
                        Spacing.ROW_X.px(),
                        Spacing.POPUP_Y.px() + Spacing.ROW_Y.px(),
                        Spacing.ROW_X.px())));
        this.spin = new Spin(motion, new Spin.Face() {
            @Override
            public void turn(double fraction) {
                refreshIcon.turn(fraction);
                refresh.repaint();
            }

            @Override
            public void highlight(boolean on) {
                refreshIcon.color(on ? ColorToken.ACCENT : ColorToken.MUTED);
                refresh.repaint();
            }
        });
        JLabel title = new JLabel(Msg.USAGE_TITLE.text());
        Themed.foreground(title, ColorToken.TEXT);
        flat(refresh);
        refresh.setToolTipText(Html.tooltip(Msg.USAGE_REFRESH_TIP.text()));
        refresh.addActionListener(e -> {
            if (spin.start()) {
                actions.refresh(spin::finish);
            }
        });
        flat(connect);
        connect.setToolTipText(Html.tooltip(Msg.USAGE_CONNECT.text()));
        connect.getAccessibleContext().setAccessibleName(Msg.USAGE_CONNECT.text());
        connect.addActionListener(e -> actions.connect());
        JPanel buttons = clear(new JPanel(new BorderLayout(GAP, 0)));
        buttons.add(connect, BorderLayout.WEST);
        buttons.add(refresh, BorderLayout.EAST);
        JPanel head = clear(new JPanel(new BorderLayout(GAP, 0)));
        head.add(title, BorderLayout.CENTER);
        head.add(buttons, BorderLayout.EAST);
        clear(rows);
        guide.setText(Html.tooltip(Msg.USAGE_NOT_CONNECTED.text()));
        Themed.foreground(guide, ColorToken.MUTED);
        Themed.foreground(basis, ColorToken.MUTED);
        JPanel body = clear(new JPanel(new BorderLayout()));
        body.add(rows, BorderLayout.NORTH);
        body.add(guide, BorderLayout.CENTER);
        add(head, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        add(basis, BorderLayout.SOUTH);
        show(Optional.empty());
    }

    /** 막대를 새로 그린다. 비면 연결 안내. */
    void show(Optional<UsageText.Shown> shown) {
        rows.removeAll();
        rowCount = 0;
        for (UsageText.Row row : shown.map(UsageText.Shown::rows).orElse(List.of())) {
            addRow(row);
        }
        rows.setVisible(shown.isPresent());
        guide.setVisible(shown.isEmpty());
        basis.setVisible(shown.isPresent());
        basis.setText(shown.map(UsageText.Shown::basis).orElse(""));
        // 화면에 없는 동안에도 다음에 띄울 크기가 맞게
        invalidate();
        revalidate();
        repaint();
    }

    private void addRow(UsageText.Row row) {
        ColorToken tone = row.level().map(LevelTone::of).orElse(ColorToken.MUTED);
        add(Themed.foreground(new JLabel(row.name()), ColorToken.TEXT), 0, 0);
        add(new UsageBar(row.ratio(), tone), 1, 1);
        add(Themed.foreground(new JLabel(row.percent()), tone), 2, 0);
        add(Themed.foreground(new JLabel(row.reset()), ColorToken.MUTED), 3, 0);
        rowCount++;
    }

    private void add(JComponent part, int column, double weight) {
        GridBagConstraints at = new GridBagConstraints();
        at.gridx = column;
        at.gridy = rowCount;
        at.weightx = weight;
        at.anchor = GridBagConstraints.WEST;
        at.fill = GridBagConstraints.HORIZONTAL;
        at.insets = new Insets(rowCount == 0 ? 0 : GAP, column == 0 ? 0 : GAP, 0, 0);
        rows.add(part, at);
    }

    private static JPanel clear(JPanel panel) {
        panel.setOpaque(false);
        return panel;
    }

    private static void flat(JButton button) {
        button.setFocusable(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setMargin(new Insets(0, 0, 0, 0));
    }

    // 테마를 바꿔도 바탕이 남지 않게 토큰에서 읽는다
    @Override
    protected void paintComponent(Graphics g) {
        g.setColor(ThemeColors.get(ColorToken.HEADER));
        g.fillRect(0, 0, getWidth(), getHeight());
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    // ---- 테스트 ----

    int rowCount() {
        return rowCount;
    }

    boolean guideShown() {
        return guide.isVisible();
    }

    String guideText() {
        return guide.getText().replace("<br>", " ");
    }

    String basisText() {
        return basis.getText();
    }

    JButton refreshButton() {
        return refresh;
    }

    JButton connectButton() {
        return connect;
    }

    boolean refreshing() {
        return spin.active();
    }
}
