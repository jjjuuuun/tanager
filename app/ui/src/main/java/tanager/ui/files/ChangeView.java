package tanager.ui.files;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToolTip;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;
import tanager.domain.toolkit.FileChange;
import tanager.domain.toolkit.FileText;
import tanager.domain.toolkit.FileText.Encoding;
import tanager.domain.toolkit.FileText.Format;
import tanager.domain.toolkit.FileText.LineEnding;
import tanager.domain.toolkit.LineDiff;
import tanager.ui.font.TerminalFonts;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ChangeTint;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.ThemeColors;
import tanager.ui.theme.Themed;

/**
 * 바뀐 내용 보기(#374): 머리(경로 · {@code +N −M} · 비교 기준)와 이전 · 지금을 나란히 놓은 읽기 전용 표. 뺀 줄은 왼쪽, 더한 줄은 오른쪽을 강조한다
 * ({@link ChangeTint}). 비교할 수 없으면 표 대신 이유 한 줄이다. 파일 글자는 남이 쓴 글이다 — HTML 로 그리지 않는다. EDT 에서만 만진다.
 */
public final class ChangeView {
    private static final int PAD = 10;
    private static final String TAB = "    ";
    /** 칸 · 툴팁에 보일 한 줄의 최대 글자 수. */
    static final int MAX_CHARS = 2000;

    private static final String ELLIPSIS = "\u2026";
    private static final String TABLE = "table";
    private static final String MESSAGE = "message";
    private static final int NUMBER_COLUMN = 56;

    private final JPanel panel = new JPanel(new BorderLayout());
    private final JLabel path = new JLabel();
    private final JLabel summary = new JLabel();
    private final CardLayout cards = new CardLayout();
    private final JPanel center = new JPanel(cards);
    private final JLabel message = new JLabel("", SwingConstants.CENTER);
    private final Model model = new Model();
    private final JTable table = new JTable(model) {
        // 툴팁은 줄 글자 그대로다 — 남이 쓴 <html> 이 원격 이미지를 부르지 않게
        @Override
        public JToolTip createToolTip() {
            JToolTip tip = super.createToolTip();
            tip.putClientProperty("html.disable", Boolean.TRUE);
            return tip;
        }
    };
    private final Renderer renderer = new Renderer();

    /** @param file 머리에 보일 경로 */
    public ChangeView(String file) {
        Themed.background(panel, ColorToken.WINDOW);
        JPanel head = new JPanel(new BorderLayout(0, 2));
        head.setOpaque(false);
        head.setBorder(new EmptyBorder(PAD, PAD, PAD, PAD));
        path.putClientProperty("html.disable", Boolean.TRUE);
        path.setText(file);
        path.setFont(path.getFont().deriveFont(Font.BOLD));
        Themed.foreground(path, ColorToken.TEXT);
        Themed.foreground(summary, ColorToken.MUTED);
        head.add(path, BorderLayout.NORTH);
        head.add(summary, BorderLayout.SOUTH);
        panel.add(head, BorderLayout.NORTH);
        setUpTable();
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        Themed.background(scroll.getViewport(), ColorToken.TERM);
        Themed.foreground(message, ColorToken.MUTED);
        center.setOpaque(false);
        center.add(scroll, TABLE);
        center.add(message, MESSAGE);
        panel.add(center, BorderLayout.CENTER);
        say(Msg.TOOLKIT_LOADING.text());
    }

    private void setUpTable() {
        Font mono = new Font(TerminalFonts.FAMILY, Font.PLAIN, table.getFont().getSize());
        table.setFont(mono);
        table.setRowHeight(table.getFontMetrics(mono).getHeight() + 4);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.getTableHeader().setReorderingAllowed(false);
        Themed.background(table, ColorToken.TERM);
        table.setDefaultRenderer(Object.class, renderer);
        for (int column : new int[] {0, 2}) {
            TableColumn numbers = table.getColumnModel().getColumn(column);
            numbers.setMinWidth(NUMBER_COLUMN);
            numbers.setMaxWidth(NUMBER_COLUMN);
        }
    }

    /** 놓을 컴포넌트. */
    public JComponent component() {
        return panel;
    }

    /** 읽은 결과를 보인다. */
    public void show(FileChange change) {
        switch (change) {
            case FileChange.NoSnapshot none -> fail(Msg.ARTIFACTS_NO_SNAPSHOT.text());
            case FileChange.Binary binary -> fail(Msg.ARTIFACTS_BINARY.text());
            case FileChange.TooLarge large ->
                fail(Msg.CHANGES_TOO_LARGE.text(FileText.MAX_BYTES / (1024 * 1024), FileText.MAX_LINES));
            case FileChange.Compared compared -> compared(compared);
        }
    }

    private void fail(String reason) {
        summary.setText("");
        model.rows(List.of());
        say(reason);
    }

    private void compared(FileChange.Compared compared) {
        LineDiff diff = compared.diff();
        List<String> notes = new ArrayList<>();
        notes.add(ArtifactNodes.summary(compared.summary()));
        notes.add((compared.created() ? Msg.CHANGES_CREATED : Msg.CHANGES_SINCE_FIRST_EDIT).text());
        if (compared.gone()) {
            notes.add(Msg.ARTIFACTS_GONE.text());
        }
        // 줄 비교에 들지 않는 차이 — 없던 쪽 · 없는 쪽에는 모양이 없다
        if (!compared.created() && !compared.gone()) {
            notes.addAll(formatNotes(compared.before(), compared.after()));
        }
        summary.setText(String.join(" · ", notes));
        model.rows(diff.rows());
        if (diff.added() + diff.removed() == 0) {
            say(Msg.CHANGES_NONE.text());
            return;
        }
        message.setText("");
        cards.show(center, TABLE);
        firstChange().ifPresent(this::scrollTo);
    }

    /** 줄바꿈 종류 · 인코딩 · 마지막 줄바꿈이 바뀌었으면 그 알림. */
    static List<String> formatNotes(Format before, Format after) {
        List<String> notes = new ArrayList<>();
        if (before.ending() != after.ending()
                && before.ending() != LineEnding.NONE
                && after.ending() != LineEnding.NONE) {
            notes.add(Msg.CHANGES_LINE_ENDINGS.text(ending(before.ending()), ending(after.ending())));
        }
        if (before.encoding() != after.encoding()) {
            notes.add(Msg.CHANGES_ENCODING.text(encoding(before.encoding()), encoding(after.encoding())));
        }
        if (before.finalNewline() != after.finalNewline()) {
            notes.add((after.finalNewline() ? Msg.CHANGES_FINAL_NEWLINE_ADDED : Msg.CHANGES_FINAL_NEWLINE_REMOVED)
                    .text());
        }
        return notes;
    }

    private static String ending(LineEnding ending) {
        return switch (ending) {
            case NONE, LF -> Msg.CHANGES_ENDING_LF.text();
            case CRLF -> Msg.CHANGES_ENDING_CRLF.text();
            case MIXED -> Msg.CHANGES_ENDING_MIXED.text();
        };
    }

    private static String encoding(Encoding encoding) {
        return switch (encoding) {
            case UTF_8 -> Msg.CHANGES_ENCODING_UTF8.text();
            case UTF_8_BOM -> Msg.CHANGES_ENCODING_UTF8_BOM.text();
            case UTF_16LE -> Msg.CHANGES_ENCODING_UTF16LE.text();
            case UTF_16BE -> Msg.CHANGES_ENCODING_UTF16BE.text();
        };
    }

    // 첫 바뀐 줄 세 줄 위를 맨 위에 — scrollRectToVisible 은 아래로 갈 때 사각형을 아래 끝에 맞춘다
    private void scrollTo(int row) {
        Rectangle top = table.getCellRect(Math.max(0, row - 3), 0, true);
        int height = Math.max(top.height, table.getParent().getHeight());
        table.scrollRectToVisible(new Rectangle(0, top.y, 1, height));
    }

    private void say(String text) {
        message.setText(text);
        cards.show(center, MESSAGE);
    }

    /** 첫 바뀐 줄(표의 줄 번호). */
    Optional<Integer> firstChange() {
        List<LineDiff.Row> rows = model.rows;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).kind() != LineDiff.Kind.SAME) {
                return Optional.of(i);
            }
        }
        return Optional.empty();
    }

    // ---- 테스트 ----

    String message() {
        return message.getText();
    }

    String summary() {
        return summary.getText();
    }

    List<LineDiff.Row> rows() {
        return model.rows;
    }

    String cell(int row, int column) {
        Component drawn =
                renderer.getTableCellRendererComponent(table, model.getValueAt(row, column), false, false, row, column);
        return ((JLabel) drawn).getText();
    }

    Color background(int row, int column) {
        return renderer.getTableCellRendererComponent(table, model.getValueAt(row, column), false, false, row, column)
                .getBackground();
    }

    Color foreground(int row, int column) {
        return renderer.getTableCellRendererComponent(table, model.getValueAt(row, column), false, false, row, column)
                .getForeground();
    }

    String tooltip(int row, int column) {
        renderer.getTableCellRendererComponent(table, model.getValueAt(row, column), false, false, row, column);
        return renderer.getToolTipText();
    }

    boolean tooltipRendersHtml() {
        return !Boolean.TRUE.equals(table.createToolTip().getClientProperty("html.disable"));
    }

    boolean rendersHtml() {
        return !Boolean.TRUE.equals(renderer.getClientProperty("html.disable"));
    }

    /** 왼쪽 번호 · 이전 · 오른쪽 번호 · 지금. */
    private static final class Model extends AbstractTableModel {
        private List<LineDiff.Row> rows = List.of();

        void rows(List<LineDiff.Row> next) {
            rows = List.copyOf(next);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return 4;
        }

        @Override
        public String getColumnName(int column) {
            return switch (column) {
                case 1 -> Msg.CHANGES_BEFORE.text();
                case 3 -> Msg.CHANGES_AFTER.text();
                default -> "";
            };
        }

        @Override
        public Object getValueAt(int row, int column) {
            LineDiff.Row at = rows.get(row);
            Optional<LineDiff.Numbered> side = column < 2 ? at.before() : at.after();
            return side.map(line -> column % 2 == 0 ? Integer.toString(line.number()) : line.text())
                    .orElse("");
        }

        LineDiff.Kind kind(int row) {
            return rows.get(row).kind();
        }
    }

    /** 칸 · 툴팁에 보일 줄 — {@link #MAX_CHARS} 자를 넘으면 자르고 … 를 붙인다(긴 한 줄의 폭 재기 · 툴팁이 무거워지지 않게). */
    static String clip(String line) {
        return line.length() <= MAX_CHARS ? line : line.substring(0, MAX_CHARS) + ELLIPSIS;
    }

    /** 바뀐 쪽을 강조하고 탭을 칸으로 펼친다. */
    private final class Renderer extends DefaultTableCellRenderer {
        Renderer() {
            putClientProperty("html.disable", Boolean.TRUE);
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable owner, Object value, boolean selected, boolean focused, int row, int column) {
            super.getTableCellRendererComponent(owner, value, selected, false, row, column);
            String text = clip(String.valueOf(value)).replace("\t", TAB);
            setText(text);
            boolean number = column % 2 == 0;
            // 칸보다 긴 줄은 … 로 잘린다 — 툴팁으로 전체를 본다
            setToolTipText(number || text.isEmpty() ? null : text);
            setHorizontalAlignment(number ? SwingConstants.RIGHT : SwingConstants.LEADING);
            setBorder(new EmptyBorder(0, 6, 0, 6));
            if (!selected) {
                Color background = background(model.kind(row), column < 2);
                setBackground(background);
                // 흐린 번호는 강조 바탕 위에서 대비가 모자란다 — 그때는 본문 글자색
                boolean plain = background.equals(ThemeColors.get(ColorToken.TERM));
                setForeground(ThemeColors.get(number && plain ? ColorToken.MUTED : ColorToken.TEXT));
            }
            return this;
        }

        private Color background(LineDiff.Kind kind, boolean left) {
            boolean removed = left && (kind == LineDiff.Kind.CHANGED || kind == LineDiff.Kind.REMOVED);
            boolean added = !left && (kind == LineDiff.Kind.CHANGED || kind == LineDiff.Kind.ADDED);
            if (removed) {
                return ChangeTint.REMOVED.line();
            }
            return added ? ChangeTint.ADDED.line() : ThemeColors.get(ColorToken.TERM);
        }
    }
}
