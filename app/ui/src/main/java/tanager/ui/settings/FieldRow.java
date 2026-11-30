package tanager.ui.settings;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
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
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 오른쪽 폼의 항목 줄 하나(ADR-0006 개정 설정 창 S1): 왼쪽 이름(13px 600) + 설명(12px {@code muted}), 오른쪽 컨트롤, 바뀐 항목은 왼쪽 2px
 * {@code accent} + "↺ 변경됨", 아래에 그 칸의 경고. 마우스를 올리면 툴팁에 JSON 키. 값을 쓰기 전에 항목 종류의 검사({@link FieldType#check})와 글꼴의
 * 한글 검사를 하고, 걸리면 쓰지 않고 그 칸에 알린다. EDT 에서만 쓴다.
 */
final class FieldRow implements FieldEditor.Sink {
    private static final int LABEL_SIZE = 13;
    private static final int HELP_SIZE = 12;
    private static final int HELP_WIDTH = 340;
    private static final int ACCENT_BAR = 2;
    private static final int PAD = 10;

    private final SettingField field;
    private final FieldEditor editor;
    private final Consumer<Map<ConfigPath, Optional<JsonValue>>> write;
    private final Consumer<Optional<String>> preview;
    // 폼(BoxLayout)이 줄을 세로로 늘리지 않게 — 최대 높이는 지금 내용의 높이
    private final JPanel panel = new JPanel(new BorderLayout(16, 4)) {
        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    };
    private final JLabel label = new JLabel();
    private final JLabel help = new JLabel();
    private final JButton changed = new JButton(Msg.SETTINGS_WINDOW_CHANGED.text());
    private final JLabel warning = new JLabel();
    private final String labelText;
    private AppConfig config = AppConfig.defaults();

    FieldRow(
            SettingsSection section,
            SettingField field,
            List<TextRange> hits,
            FieldEditors.Context context,
            Consumer<Map<ConfigPath, Optional<JsonValue>>> write,
            Consumer<Optional<String>> preview) {
        this.field = Objects.requireNonNull(field, "field");
        this.write = Objects.requireNonNull(write, "write");
        this.preview = Objects.requireNonNull(preview, "preview");
        this.editor = FieldEditors.create(section, field, context, this);
        this.labelText = Highlight.html(context.text().text(section, field.labelKey()), hits);
        label.setText(labelText);
        label.setFont(label.getFont().deriveFont(Font.BOLD, (float) LABEL_SIZE));
        Themed.foreground(label, ColorToken.TEXT);
        help.setText("<html><div style='width:" + HELP_WIDTH + "px'>"
                + Html.escape(context.text().text(section, field.helpKey())) + "</div></html>");
        help.setFont(help.getFont().deriveFont((float) HELP_SIZE));
        Themed.foreground(help, ColorToken.MUTED);
        Themed.foreground(warning, ColorToken.WARN);
        warning.setVisible(false);
        changed.setToolTipText(Msg.SETTINGS_WINDOW_CHANGED_TIP.text());
        changed.setFocusable(false);
        changed.setContentAreaFilled(false);
        changed.setBorderPainted(false);
        Themed.foreground(changed, ColorToken.ACCENT);
        changed.addActionListener(e -> reset());

        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        words.add(label);
        words.add(help);
        JPanel control = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        control.setOpaque(false);
        control.add(changed);
        control.add(editor.component());
        panel.setOpaque(false);
        panel.add(words, BorderLayout.CENTER);
        panel.add(control, BorderLayout.EAST);
        panel.add(warning, BorderLayout.SOUTH);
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

    /** 설정이 바뀌었다 — 값 · "↺ 변경됨" 을 맞춘다. */
    void update(AppConfig next) {
        this.config = Objects.requireNonNull(next, "next");
        editor.show(next);
        mark(SettingsValues.changed(field, next));
    }

    boolean changedShown() {
        return changed.isVisible();
    }

    String labelText() {
        return labelText;
    }

    Optional<String> warningText() {
        return warning.isVisible() ? Optional.of(warning.getText()) : Optional.empty();
    }

    /** "↺ 변경됨": 이 항목만 기본값으로(키를 지운다). */
    void reset() {
        List<ConfigPath> keys = SettingsValues.resetKeys(field, config);
        if (keys.isEmpty()) {
            return;
        }
        Map<ConfigPath, Optional<JsonValue>> changes = new TreeMap<>();
        for (ConfigPath key : keys) {
            changes.put(key, Optional.empty());
        }
        clearWarning();
        write.accept(changes);
    }

    @Override
    public void submit(ConfigPath key, Optional<JsonValue> value) {
        Optional<String> problem = value.flatMap(this::problem);
        if (problem.isPresent()) {
            warn(problem.get());
            return;
        }
        clearWarning();
        write.accept(Map.of(key, value));
    }

    @Override
    public void warn(String message) {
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
}
