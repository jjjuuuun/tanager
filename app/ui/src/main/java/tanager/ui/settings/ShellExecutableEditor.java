package tanager.ui.settings;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.Objects;
import java.util.Optional;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;
import tanager.ui.i18n.Msg;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Spacing;
import tanager.ui.theme.Themed;

/**
 * 셸 실행 파일 칸(#328): 지금 연결된 경로를 그대로 보이고 칸 끝에 ✓ · ⚠ 를 둔다({@link ShellExecutableView}). 고치면 직접 지정이 되고, 비우거나
 * 자동으로 찾은 경로와 같게 적으면 키를 지워 자동으로 돌아간다 — 그래서 자동 경로를 그대로 두고 저장하면 config 에 쓰지 않는다. ↺ 는 줄의 "변경됨" 이다.
 * 파일이 있는지는 백그라운드에서 보고 쓸 수 없으면 칸에 알린다. EDT 에서만 쓴다.
 */
final class ShellExecutableEditor implements FieldEditor {
    private static final String CHECK = "✓";
    private static final String WARNING = "⚠";
    private static final int CONTROL_HEIGHT = 28;
    // 900 폭 창에서 가장 긴 자동 경로(powershell.exe)가 다 보이는 너비. 좁은 창에서는 줄 배치가 줄인다
    private static final int COLUMNS = 42;

    private final SettingField field;
    private final ShellTool tool;
    private final FieldEditors.Context context;
    private final Sink sink;
    private final JTextField input = new JTextField(COLUMNS);
    private final JLabel mark = new JLabel();
    private final JPanel panel = new JPanel(new BorderLayout(Spacing.BUTTON_GAP.px(), 0));
    // 칸에 마지막으로 넣었거나 받은 글자 — 같으면 고친 것이 아니다
    private String shownText = "";
    private Optional<String> chosen = Optional.empty();

    ShellExecutableEditor(SettingField field, ShellTool tool, FieldEditors.Context context, Sink sink) {
        this.field = Objects.requireNonNull(field, "field");
        this.tool = Objects.requireNonNull(tool, "tool");
        this.context = Objects.requireNonNull(context, "context");
        this.sink = Objects.requireNonNull(sink, "sink");
        input.setPreferredSize(new Dimension(input.getPreferredSize().width, CONTROL_HEIGHT));
        input.putClientProperty("JTextField.trailingComponent", mark);
        input.addActionListener(e -> commit());
        input.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                commit();
            }
        });
        mark.setBorder(Spacing.row());
        JButton browse = new JButton(Msg.SETTINGS_WINDOW_BROWSE.text());
        browse.addActionListener(e -> context.chooseFile(panel, tool.fileName()).ifPresent(path -> {
            type(path.toString());
            commit();
        }));
        panel.setOpaque(false);
        panel.add(input, BorderLayout.CENTER);
        panel.add(browse, BorderLayout.EAST);
    }

    /** 칸에 글자를 넣는다(테스트 · 파일 고르기). {@link #commit()} 해야 받는다. */
    void type(String path) {
        input.setText(path);
    }

    void commit() {
        // 탐색기의 "경로로 복사" 는 큰따옴표로 감싼다
        String typed = input.getText().replace("\"", "").strip();
        if (typed.equals(shownText)) {
            return;
        }
        shownText = typed;
        boolean automatic = typed.isEmpty()
                || context.executable(tool)
                        .flatMap(ShellExecutable::automatic)
                        .filter(typed::equalsIgnoreCase)
                        .isPresent();
        sink.submit(field.key(), automatic ? Optional.empty() : Optional.of(new JsonValue.Text(typed)));
        if (!automatic) {
            context.checkExecutable(tool, typed, problem -> {
                // 확인하는 사이 다시 고쳤으면 그 글자의 확인을 기다린다
                if (shownText.equals(typed)) {
                    sink.reject(ShellExecutableView.problem(problem, tool, typed));
                }
            });
        }
    }

    @Override
    public JComponent component() {
        return panel;
    }

    @Override
    public void show(SettingsDraft draft) {
        chosen = draft.valueOf(field.key())
                .filter(JsonValue.Text.class::isInstance)
                .map(value -> ((JsonValue.Text) value).value());
        ShellExecutableView view = ShellExecutableView.of(chosen, draft.pendingFor(field), context.executable(tool));
        if (!view.text().equals(shownText)) {
            shownText = view.text();
            input.setText(view.text());
            input.setCaretPosition(0);
        }
        input.setToolTipText(view.text().isEmpty() ? null : view.text());
        input.putClientProperty("JTextField.placeholderText", view.placeholder());
        input.putClientProperty(
                "JComponent.outline", view.mark() == ShellExecutableView.Mark.SUBSTITUTED ? "warning" : null);
        switch (view.mark()) {
            case NONE -> mark.setText("");
            case CONNECTED -> {
                mark.setText(CHECK);
                Themed.foreground(mark, ColorToken.OK);
            }
            case SUBSTITUTED -> {
                mark.setText(WARNING);
                Themed.foreground(mark, ColorToken.WARN);
            }
        }
        mark.setVisible(view.mark() != ShellExecutableView.Mark.NONE);
        mark.setToolTipText(view.tip().isEmpty() ? null : view.tip());
    }

    @Override
    public Optional<JsonValue> shown() {
        return chosen.map(JsonValue.Text::new);
    }

    // ---- 테스트 · 진단 ----

    String text() {
        return input.getText();
    }

    String markText() {
        return mark.isVisible() ? mark.getText() : "";
    }

    String markTip() {
        return Optional.ofNullable(mark.getToolTipText()).orElse("");
    }
}
