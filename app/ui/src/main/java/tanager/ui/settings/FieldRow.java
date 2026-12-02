package tanager.ui.settings;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;
import tanager.application.port.in.SettingsRegistry.TextRange;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldProblem;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.SettingsValues;
import tanager.ui.font.FontFallback;
import tanager.ui.font.TerminalFontSet;
import tanager.ui.font.TerminalFonts;
import tanager.ui.html.Html;
import tanager.ui.html.WordWrap;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 오른쪽 폼의 항목 줄 하나(ADR-0006 개정 설정 창 S1): 왼쪽 이름(13px 600) + 설명(12px {@code muted}), 오른쪽 컨트롤, 바뀐 항목은 왼쪽 2px
 * {@code accent} + "↺ 변경됨", 아래에 그 칸의 경고와 안내(시작할 때만 읽는 값을 바꾸면 "다시 시작하면 적용됩니다", #302). 마우스를 올리면 툴팁에 JSON 키. 값을 쓰기 전에 항목 종류의 검사({@link FieldType#check})와 글꼴의
 * 한글 검사를 하고, 걸리면 받지 않고 그 칸에 알린다. EDT 에서만 쓴다.
 *
 * <p>저장해야 반영(#310): 값을 바꾸면 창 안 값({@link SettingsDraft})만 바꾸고, 저장하지 않은 변경이 있는 줄은 이름 왼쪽에 점을 보인다. 받지 않은
 * 값({@link #invalid})이 있는 줄은 고칠 때까지 적은 글자를 그대로 두고 경고를 보인다 — 그동안 창은 저장하지 않는다.
 *
 * <p>줄 배치(#296): 이름이 한 줄로 들어갈 폭이 남으면 컨트롤을 오른쪽에, 아니면(색 구성표 카드처럼 넓은 컨트롤) 이름 아래로 내린다. 이름 칸은 가장 긴 낱말보다
 * 좁아지지 않고, 줄을 바꿔야 하면 낱말 사이에서만 바꾼다({@link WordWrap}). 컨트롤이 줄 폭보다 넓으면 그 폭에서 여러 줄로 놓인 높이를 잡는다.
 */
final class FieldRow implements FieldEditor.Sink {
    private static final int LABEL_SIZE = 13;
    private static final int HELP_SIZE = 12;
    // 안내 문구 한 줄의 최대 폭(px). 전의 340px(1.3 배로 그려져 실제 약 440)과 같은 폭
    private static final int HELP_WIDTH = 440;
    private static final int ACCENT_BAR = 2;
    private static final int PAD = 10;
    // 이름 칸과 컨트롤 사이 · "↺ 변경됨" 과 컨트롤 사이 · 줄 사이
    private static final int GAP = 16;
    private static final int CONTROL_GAP = 6;
    private static final int LINE_GAP = 4;
    // 옆에 둘 때 이름 칸의 최소 폭 — 설명이 너무 잘게 줄 바뀌지 않게
    private static final int WORDS_MIN = 200;
    // 저장하지 않은 변경 점(#310) — 줄 왼쪽 여백(PAD) 안, 이름 첫 줄 높이 가운데
    private static final String DOT = "●";
    private static final int DOT_SIZE = 10;

    private final SettingField field;
    private final FieldEditor editor;
    private final Consumer<Map<ConfigPath, Optional<JsonValue>>> edit;
    private final Consumer<Optional<String>> preview;
    // 폼(BoxLayout)이 줄을 세로로 늘리지 않게 — 최대 높이는 지금 내용의 높이
    private final JPanel panel = new JPanel(new RowLayout()) {
        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    };
    private final JLabel label = new JLabel();
    private final JLabel help = new JLabel();
    private final JButton changed = new JButton(Msg.SETTINGS_WINDOW_CHANGED.text());
    private final JLabel warning = new JLabel();
    // 경고 원문 — 칸에는 줄 폭에서 낱말 사이로 줄을 바꿔 보인다(#306, 긴 경고가 줄 오른쪽 끝에서 잘렸다)
    private String warningMessage = "";
    private final JLabel notice = new JLabel();
    private final JLabel unsaved = new JLabel(DOT);
    private final FieldEditors.Context context;
    private final String plainLabel;
    private final List<TextRange> hits;
    private final String helpText;
    private SettingsDraft draft = SettingsDraft.of(AppConfig.defaults());
    // 검사에 걸려 받지 않은 값이 칸에 있다
    private boolean invalid;

    FieldRow(
            SettingsSection section,
            SettingField field,
            List<TextRange> hits,
            FieldEditors.Context context,
            Consumer<Map<ConfigPath, Optional<JsonValue>>> edit,
            Consumer<Optional<String>> preview) {
        this.field = Objects.requireNonNull(field, "field");
        this.edit = Objects.requireNonNull(edit, "edit");
        this.preview = Objects.requireNonNull(preview, "preview");
        this.context = Objects.requireNonNull(context, "context");
        this.editor = FieldEditors.create(section, field, context, this);
        this.plainLabel = context.text().text(section, field.labelKey());
        this.hits = List.copyOf(hits);
        this.helpText = context.text().text(section, field.helpKey());
        label.setText(Highlight.html(plainLabel, this.hits, List.of()));
        label.setFont(label.getFont().deriveFont(Font.BOLD, (float) LABEL_SIZE));
        Themed.foreground(label, ColorToken.TEXT);
        help.setFont(help.getFont().deriveFont((float) HELP_SIZE));
        help.setText(helpHtml(HELP_WIDTH));
        Themed.foreground(help, ColorToken.MUTED);
        Themed.foreground(warning, ColorToken.WARN);
        warning.setVisible(false);
        notice.setText(Msg.SETTINGS_WINDOW_RESTART.text());
        notice.setFont(notice.getFont().deriveFont((float) HELP_SIZE));
        Themed.foreground(notice, ColorToken.ACCENT);
        notice.setVisible(false);
        changed.setToolTipText(Msg.SETTINGS_WINDOW_CHANGED_TIP.text());
        changed.setFocusable(false);
        changed.setContentAreaFilled(false);
        changed.setBorderPainted(false);
        Themed.foreground(changed, ColorToken.ACCENT);
        changed.addActionListener(e -> reset());
        unsaved.setFont(unsaved.getFont().deriveFont((float) DOT_SIZE));
        unsaved.setToolTipText(Msg.SETTINGS_WINDOW_UNSAVED_TIP.text());
        Themed.foreground(unsaved, ColorToken.ACCENT);
        unsaved.setVisible(false);

        panel.setOpaque(false);
        panel.add(label);
        panel.add(help);
        panel.add(changed);
        panel.add(editor.component());
        panel.add(warning);
        panel.add(notice);
        panel.add(unsaved);
        panel.setToolTipText(Msg.SETTINGS_WINDOW_KEY_TIP.text(field.id()));
        label.setToolTipText(panel.getToolTipText());
        help.setToolTipText(panel.getToolTipText());
        mark(false);
    }

    JComponent component() {
        return panel;
    }

    SettingField field() {
        return field;
    }

    FieldEditor editor() {
        return editor;
    }

    /** 창 안 값이 바뀌었다 — 값 · "↺ 변경됨" · 저장하지 않은 변경 점을 맞춘다. 받지 않은 값이 칸에 있으면 그 글자는 그대로 둔다. */
    void update(SettingsDraft next) {
        this.draft = Objects.requireNonNull(next, "next");
        if (!invalid) {
            editor.show(next);
        }
        mark(next.changed(field));
        unsaved.setVisible(next.pendingFor(field));
        // 시작할 때의 값과 저장한 값이 다르면 다시 시작해야 적용된다(화면 언어, #302) — 저장한 뒤에 보인다(#310)
        boolean restart = context.startValue(field.key())
                .map(started -> !Optional.of(started).equals(SettingsValues.valueOf(next.saved(), field.key())))
                .orElse(false);
        if (restart != notice.isVisible()) {
            notice.setVisible(restart);
            panel.revalidate();
        }
    }

    boolean changedShown() {
        return changed.isVisible();
    }

    boolean unsavedShown() {
        return unsaved.isVisible();
    }

    /** 검사에 걸려 받지 않은 값이 칸에 있다 — 고칠 때까지 저장하지 않는다. */
    boolean invalid() {
        return invalid;
    }

    /** 변경을 버렸다 — 받지 않은 값 · 경고도 지운다. 값은 다음 {@link #update} 로 맞춘다. */
    void discard() {
        invalid = false;
        clearWarning();
    }

    String labelText() {
        return label.getText();
    }

    // ---- 테스트 · 진단 ----

    JLabel label() {
        return label;
    }

    String plainLabel() {
        return plainLabel;
    }

    JLabel help() {
        return help;
    }

    Optional<String> warningText() {
        return warning.isVisible() ? Optional.of(warningMessage) : Optional.empty();
    }

    Optional<String> noticeText() {
        return notice.isVisible() ? Optional.of(notice.getText()) : Optional.empty();
    }

    /** "↺ 변경됨": 이 항목만 창 안에서 기본값으로(저장할 때 키를 지운다, #310). */
    void reset() {
        List<ConfigPath> keys = draft.resetKeys(field);
        invalid = false;
        clearWarning();
        if (keys.isEmpty()) {
            editor.show(draft);
            return;
        }
        Map<ConfigPath, Optional<JsonValue>> changes = new TreeMap<>();
        for (ConfigPath key : keys) {
            changes.put(key, Optional.empty());
        }
        edit.accept(changes);
    }

    @Override
    public void submit(ConfigPath key, Optional<JsonValue> value) {
        Optional<String> problem = value.flatMap(this::problem);
        if (problem.isPresent()) {
            invalid = true;
            warn(problem.get());
            edit.accept(Map.of());
            return;
        }
        invalid = false;
        clearWarning();
        edit.accept(Map.of(key, value));
    }

    @Override
    public void reject(String message) {
        invalid = true;
        warn(message);
        edit.accept(Map.of());
    }

    @Override
    public void warn(String message) {
        warningMessage = message;
        warning.setText(message);
        warning.setVisible(true);
        panel.revalidate();
    }

    @Override
    public void preview(Optional<String> schemeId) {
        preview.accept(schemeId);
    }

    private void clearWarning() {
        if (warning.isVisible()) {
            warning.setVisible(false);
            panel.revalidate();
        }
    }

    private Optional<String> problem(JsonValue value) {
        Optional<String> typed = field.type().check(value).map(this::describe);
        if (typed.isPresent() || !(field.type() instanceof FieldType.Font)) {
            return typed;
        }
        String name = ((JsonValue.Text) value).value();
        return TerminalFonts.choose(name, TerminalFontSet.fallback())
                .fallback()
                .map(FontFallback::reason)
                .map(reason -> switch (reason) {
                    case NOT_FOUND -> Msg.SETTINGS_WINDOW_FONT_MISSING.text(name);
                    case NO_HANGUL -> Msg.SETTINGS_WINDOW_FONT_NO_HANGUL.text(name);
                });
    }

    private String describe(FieldProblem problem) {
        return switch (problem) {
            case OUT_OF_RANGE -> range();
            case BLANK -> Msg.SETTINGS_WINDOW_BLANK.text();
            case INVALID_GLOB -> Msg.SETTINGS_WINDOW_INVALID_PATTERN.text();
            case INVALID_ID -> Msg.SETTINGS_WINDOW_INVALID_ID.text();
            case WRONG_TYPE, NOT_AN_OPTION -> Msg.SETTINGS_WINDOW_INVALID.text();
        };
    }

    private String range() {
        return switch (field.type()) {
            case FieldType.Int number -> Msg.SETTINGS_WINDOW_RANGE.text(number.min(), number.max());
            case FieldType.Decimal number -> Msg.SETTINGS_WINDOW_RANGE.text(number.min(), number.max());
            default -> Msg.SETTINGS_WINDOW_INVALID.text();
        };
    }

    private void mark(boolean value) {
        changed.setVisible(value);
        Border bar = value ? Themed.line(0, ACCENT_BAR, 0, 0, ColorToken.ACCENT) : new EmptyBorder(0, ACCENT_BAR, 0, 0);
        panel.setBorder(new CompoundBorder(bar, new EmptyBorder(PAD, PAD, PAD, 0)));
        panel.repaint();
    }

    // ---- 배치 ----

    // 낱말 사이에서만 줄을 바꾼다(#306). 전에는 <div style='width:Npx'> 였는데 Swing HTML 은 px 를 1.3 배로 그려 안내 문구가 칸 오른쪽
    // 끝을 넘어 잘렸고, 한글을 글자마다 끊었다
    private String helpHtml(int width) {
        return Html.lines(WordWrap.lines(helpText, width, this::helpWidth));
    }

    private int warningWidth(String text) {
        return warning.getFontMetrics(warning.getFont()).stringWidth(text);
    }

    private int helpWidth(String text) {
        return help.getFontMetrics(help.getFont()).stringWidth(text);
    }

    // 그 HTML 을 이 컴포넌트의 글꼴로 그렸을 때의 크기 — 컴포넌트의 글자를 바꾸지 않고 잰다
    private static Dimension htmlSize(JComponent owner, String html) {
        View view = BasicHTML.createHTMLView(owner, html);
        return new Dimension((int) Math.ceil(view.getPreferredSpan(View.X_AXIS)), (int)
                Math.ceil(view.getPreferredSpan(View.Y_AXIS)));
    }

    private int textWidth(String text) {
        return htmlSize(label, "<html>" + Html.escape(text) + "</html>").width;
    }

    private String labelHtml(int width) {
        return Highlight.html(plainLabel, hits, WordWrap.breaks(plainLabel, width, this::textWidth));
    }

    // 컨트롤이 여러 줄로 놓일 수 있으면(FlowLayout) 그 폭에서의 높이, 아니면 선호 높이
    private static int heightAt(Component control, int width) {
        if (!(control instanceof Container container) || !(container.getLayout() instanceof FlowLayout flow)) {
            return control.getPreferredSize().height;
        }
        Insets insets = container.getInsets();
        int room = width - insets.left - insets.right - flow.getHgap() * 2;
        int height = 0;
        int rowWidth = 0;
        int rowHeight = 0;
        int rows = 0;
        for (Component part : container.getComponents()) {
            if (!part.isVisible()) {
                continue;
            }
            Dimension size = part.getPreferredSize();
            // FlowLayout.layoutContainer 와 같은 판정(사이 간격은 넣지 않고 잰다)
            if (rowWidth == 0 || rowWidth + size.width <= room) {
                rowWidth += (rowWidth == 0 ? 0 : flow.getHgap()) + size.width;
                rowHeight = Math.max(rowHeight, size.height);
            } else {
                height += rowHeight;
                rows++;
                rowWidth = size.width;
                rowHeight = size.height;
            }
        }
        if (rowWidth > 0) {
            height += rowHeight;
            rows++;
        }
        return insets.top + insets.bottom + flow.getVgap() * (rows + 1) + height;
    }

    /** 폭 {@code width}(테두리 안) 에서 줄 하나의 배치. */
    private record Plan(
            boolean beside, int words, int labelHeight, int helpHeight, int controlWidth, int controlHeight) {
        int wordsHeight() {
            return labelHeight + helpHeight;
        }

        // below: 아래 줄(경고 · 안내)의 높이 — 줄마다 앞 간격 포함
        int height(int below) {
            int top = beside ? Math.max(wordsHeight(), controlHeight) : wordsHeight() + LINE_GAP + controlHeight;
            return top + below;
        }
    }

    private Plan plan(int width) {
        // "↺ 변경됨" 자리는 보이지 않아도 잡아 둔다 — 값을 바꿀 때마다 배치가 뒤바뀌지 않게
        int changedWidth = changed.getPreferredSize().width + CONTROL_GAP;
        Dimension control = editor.component().getPreferredSize();
        int oneLine = textWidth(plainLabel);
        int beside = width - changedWidth - control.width - GAP;
        if (beside >= Math.max(oneLine, WORDS_MIN)) {
            return new Plan(
                    true,
                    beside,
                    htmlSize(label, labelHtml(beside)).height,
                    htmlSize(help, helpHtml(Math.min(HELP_WIDTH, beside))).height,
                    control.width,
                    control.height);
        }
        int longest = WordWrap.longestWord(plainLabel, this::textWidth);
        int words = Math.max(longest, width - changedWidth);
        int controlWidth = Math.min(control.width, width);
        return new Plan(
                false,
                words,
                htmlSize(label, labelHtml(words)).height,
                htmlSize(help, helpHtml(Math.min(HELP_WIDTH, words))).height,
                controlWidth,
                heightAt(editor.component(), controlWidth));
    }

    // 줄의 폭: 놓였으면 그 폭, 처음이면 폼의 폭(테두리 안), 그것도 없으면 이름 한 줄 + 컨트롤
    private int widthOf(Container row) {
        Insets insets = row.getInsets();
        if (row.getWidth() > 0) {
            return row.getWidth() - insets.left - insets.right;
        }
        Container form = row.getParent();
        if (form != null && form.getWidth() > 0) {
            Insets outer = form.getInsets();
            return form.getWidth() - outer.left - outer.right - insets.left - insets.right;
        }
        return natural();
    }

    private int natural() {
        return Math.max(textWidth(plainLabel), WORDS_MIN)
                + GAP
                + changed.getPreferredSize().width
                + CONTROL_GAP
                + editor.component().getPreferredSize().width;
    }

    private int belowHeight() {
        int height = 0;
        for (JLabel line : List.of(warning, notice)) {
            if (line.isVisible()) {
                height += LINE_GAP + line.getPreferredSize().height;
            }
        }
        return height;
    }

    private final class RowLayout implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {}

        @Override
        public void removeLayoutComponent(Component comp) {}

        @Override
        public Dimension preferredLayoutSize(Container row) {
            Insets insets = row.getInsets();
            Plan plan = plan(widthOf(row));
            return new Dimension(
                    natural() + insets.left + insets.right, plan.height(belowHeight()) + insets.top + insets.bottom);
        }

        @Override
        public Dimension minimumLayoutSize(Container row) {
            return preferredLayoutSize(row);
        }

        @Override
        public void layoutContainer(Container row) {
            Insets insets = row.getInsets();
            int width = widthOf(row);
            Plan plan = plan(width);
            int x = insets.left;
            int y = insets.top;
            setText(label, labelHtml(plan.words()));
            setText(help, helpHtml(Math.min(HELP_WIDTH, plan.words())));
            label.setBounds(x, y, plan.words(), plan.labelHeight());
            Dimension dot = unsaved.getPreferredSize();
            int firstLine = label.getFontMetrics(label.getFont()).getHeight();
            unsaved.setBounds(
                    Math.max(0, x - dot.width - 1),
                    y + Math.max(0, (firstLine - dot.height) / 2),
                    dot.width,
                    dot.height);
            help.setBounds(x, y + plan.labelHeight(), plan.words(), plan.helpHeight());
            Dimension changedSize = changed.getPreferredSize();
            int controlX = x + width - plan.controlWidth();
            int controlY = plan.beside() ? y : y + plan.wordsHeight() + LINE_GAP;
            if (plan.beside()) {
                changed.setBounds(
                        controlX - CONTROL_GAP - changedSize.width,
                        y + Math.max(0, (plan.controlHeight() - changedSize.height) / 2),
                        changedSize.width,
                        changedSize.height);
            } else {
                changed.setBounds(x + width - changedSize.width, y, changedSize.width, changedSize.height);
                controlX = x;
            }
            editor.component().setBounds(controlX, controlY, plan.controlWidth(), plan.controlHeight());
            int next = y + plan.height(0);
            if (warning.isVisible()) {
                setText(warning, Html.wrapped(warningMessage, width, FieldRow.this::warningWidth));
            }
            for (JLabel line : List.of(warning, notice)) {
                if (line.isVisible()) {
                    int height = line.getPreferredSize().height;
                    line.setBounds(x, next + LINE_GAP, width, height);
                    next += LINE_GAP + height;
                }
            }
            // 폭이 바뀌어 높이가 달라졌으면(카드가 한 줄 더 · 이름이 아래로) 폼이 다시 재게 한다
            int needed = plan.height(belowHeight()) + insets.top + insets.bottom;
            if (row.getHeight() > 0 && needed != row.getHeight()) {
                SwingUtilities.invokeLater(panel::revalidate);
            }
        }

        private static void setText(JLabel target, String text) {
            if (!text.equals(target.getText())) {
                target.setText(text);
            }
        }
    }
}
