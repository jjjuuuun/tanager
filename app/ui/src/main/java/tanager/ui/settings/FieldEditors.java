package tanager.ui.settings;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SpinnerNumberModel;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.TerminalScheme;
import tanager.domain.session.ShellProfile;
import tanager.ui.i18n.Msg;
import tanager.ui.keys.ActionIds;
import tanager.ui.keys.Key;
import tanager.ui.keys.KeyConflicts;
import tanager.ui.keys.Keymap;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.TerminalSchemes;
import tanager.ui.theme.Themed;

/** 항목 종류마다의 컨트롤(#274, ADR-0006 개정 설정 창 S1 — 분할 버튼 28 · 토글 · 숫자 칸 72×28 · 카드). EDT 에서만 쓴다. */
final class FieldEditors {
    // 분할 버튼으로 보일 고를 값의 최대 개수. 넘으면 목록
    private static final int MAX_SEGMENTS = 4;
    private static final int CONTROL_HEIGHT = 28;
    private static final int NUMBER_WIDTH = 72;
    private static final int TEXT_COLUMNS = 22;
    private static final int LIST_ROWS = 3;

    private FieldEditors() {}

    /** 편집기가 쓰는 화면 밖의 값들 — 키 표 · 셸 목록 · 사용자 구성표 · 폴더 고르기 · 구성표 가져오기. */
    interface Context {
        SettingsText text();

        Keymap keymap();

        List<ShellProfile> shells();

        List<TerminalScheme> userSchemes();

        Optional<Path> chooseFolder(Component parent);

        /** 이름이 {@code fileName} 인 파일을 고른다. */
        Optional<Path> chooseFile(Component parent, String fileName);

        /** 셸이 지금 연결된 실행 파일(#328). 아직 읽지 못했으면 비어 있다. */
        Optional<ShellExecutable> executable(ShellTool tool);

        /** {@code path} 를 그 셸로 쓸 수 있는지 백그라운드에서 보고, 쓸 수 없을 때만 EDT 에서 이유를 준다. */
        void checkExecutable(ShellTool tool, String path, Consumer<ExecutableProblem> rejected);

        void importScheme(Component parent);

        /** 시작할 때만 읽는 키(화면 언어, #302)면 시작할 때의 값. 그 밖의 키는 비어 있다. */
        Optional<JsonValue> startValue(ConfigPath key);
    }

    static FieldEditor create(SettingsSection section, SettingField field, Context context, FieldEditor.Sink sink) {
        return switch (field.type()) {
            case FieldType.Bool bool -> new BoolEditor(field, sink);
            case FieldType.Choice(List<FieldType.Option> options) ->
                new ChoiceEditor(section, field, options, context, sink);
            case FieldType.Flags(List<FieldType.Option> options) ->
                new FlagsEditor(section, field, options, context, sink);
            case FieldType.Int number ->
                new NumberEditor(field, number.min(), number.max(), 1, true, number.unitKey(), context, sink);
            case FieldType.Decimal number ->
                new NumberEditor(
                        field, number.min(), number.max(), number.step(), false, number.unitKey(), context, sink);
            case FieldType.Text text -> new TextEditor(field, false, context, sink);
            case FieldType.Font font -> new TextEditor(field, false, context, sink);
            case FieldType.Path path -> new TextEditor(field, true, context, sink);
            case FieldType.TextList list -> new TextListEditor(field, sink);
            case FieldType.ColorScheme scheme -> new SchemeEditor(field, context, sink);
            case FieldType.KeyBinding(String actionId) -> new KeyEditor(field, actionId, context, sink);
            case FieldType.ShellExecutablePath(ShellTool tool) -> new ShellExecutableEditor(field, tool, context, sink);
            case FieldType.Profile profile -> new ProfileEditor(field, context, sink);
            case FieldType.ProfileMap(String property) -> new ProfileMapEditor(property, context, sink);
        };
    }

    private static Optional<JsonValue> current(SettingsDraft draft, SettingField field) {
        return draft.valueOf(field.key()).or(field::defaultValue);
    }

    private static JsonValue.Text text(String value) {
        return new JsonValue.Text(value);
    }

    // ---- 토글 ----

    private static final class BoolEditor implements FieldEditor {
        private final SettingField field;
        private final JCheckBox box = new JCheckBox();
        private boolean showing;

        BoolEditor(SettingField field, Sink sink) {
            this.field = field;
            box.setOpaque(false);
            box.addActionListener(e -> {
                if (!showing) {
                    sink.submit(field.key(), Optional.of(new JsonValue.Bool(box.isSelected())));
                }
            });
        }

        @Override
        public JComponent component() {
            return box;
        }

        @Override
        public void show(SettingsDraft draft) {
            showing = true;
            box.setSelected(current(draft, field).equals(Optional.of(new JsonValue.Bool(true))));
            showing = false;
        }

        @Override
        public Optional<JsonValue> shown() {
            return Optional.of(new JsonValue.Bool(box.isSelected()));
        }
    }

    // ---- 하나 고르기: 4개 이하 분할 버튼, 넘으면 목록 ----

    static final class ChoiceEditor implements FieldEditor {
        private final SettingField field;
        private final Sink sink;
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        private final Map<String, JToggleButton> buttons = new LinkedHashMap<>();
        private final JComboBox<String> combo = new JComboBox<>();
        private final List<FieldType.Option> options;
        private final boolean segmented;
        private boolean showing;

        ChoiceEditor(
                SettingsSection section,
                SettingField field,
                List<FieldType.Option> options,
                Context context,
                Sink sink) {
            this.field = field;
            this.sink = sink;
            this.options = List.copyOf(options);
            this.segmented = options.size() <= MAX_SEGMENTS;
            panel.setOpaque(false);
            if (segmented) {
                ButtonGroup group = new ButtonGroup();
                for (FieldType.Option option : options) {
                    JToggleButton button = new JToggleButton(context.text().text(section, option.labelKey()));
                    button.setPreferredSize(new Dimension(button.getPreferredSize().width, CONTROL_HEIGHT));
                    button.addActionListener(e -> choose(option.value()));
                    group.add(button);
                    buttons.put(option.value(), button);
                    panel.add(button);
                }
            } else {
                for (FieldType.Option option : options) {
                    combo.addItem(context.text().text(section, option.labelKey()));
                }
                combo.addActionListener(e -> {
                    int index = combo.getSelectedIndex();
                    if (index >= 0) {
                        choose(this.options.get(index).value());
                    }
                });
                panel.add(combo);
            }
        }

        // 클릭과 같은 길 — 테스트도 이것을 부른다
        void choose(String value) {
            if (showing) {
                return;
            }
            select(value);
            sink.submit(field.key(), Optional.of(text(value)));
        }

        // 고를 값의 화면 글자(표시 순서)
        List<String> labels() {
            List<String> labels = new ArrayList<>();
            if (segmented) {
                for (JToggleButton button : buttons.values()) {
                    labels.add(button.getText());
                }
            } else {
                for (int i = 0; i < combo.getItemCount(); i++) {
                    labels.add(combo.getItemAt(i));
                }
            }
            return labels;
        }

        private void select(String value) {
            showing = true;
            if (segmented) {
                Optional.ofNullable(buttons.get(value)).ifPresent(button -> button.setSelected(true));
            } else {
                for (int i = 0; i < options.size(); i++) {
                    if (options.get(i).value().equals(value)) {
                        combo.setSelectedIndex(i);
                    }
                }
            }
            showing = false;
        }

        @Override
        public JComponent component() {
            return panel;
        }

        @Override
        public void show(SettingsDraft draft) {
            current(draft, field).ifPresent(value -> {
                if (value instanceof JsonValue.Text(String chosen)) {
                    select(chosen);
                }
            });
        }

        @Override
        public Optional<JsonValue> shown() {
            if (segmented) {
                for (Map.Entry<String, JToggleButton> entry : buttons.entrySet()) {
                    if (entry.getValue().isSelected()) {
                        return Optional.of(text(entry.getKey()));
                    }
                }
                return Optional.empty();
            }
            int index = combo.getSelectedIndex();
            return index < 0
                    ? Optional.empty()
                    : Optional.of(text(options.get(index).value()));
        }
    }

    // ---- 여러 개 고르기 ----

    private static final class FlagsEditor implements FieldEditor {
        private final SettingField field;
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        private final Map<String, JCheckBox> boxes = new LinkedHashMap<>();
        private boolean showing;

        FlagsEditor(
                SettingsSection section,
                SettingField field,
                List<FieldType.Option> options,
                Context context,
                Sink sink) {
            this.field = field;
            panel.setOpaque(false);
            for (FieldType.Option option : options) {
                JCheckBox box = new JCheckBox(context.text().text(section, option.labelKey()));
                box.setOpaque(false);
                box.addActionListener(e -> {
                    if (!showing) {
                        sink.submit(field.key(), shown());
                    }
                });
                boxes.put(option.value(), box);
                panel.add(box);
            }
        }

        @Override
        public JComponent component() {
            return panel;
        }

        @Override
        public void show(SettingsDraft draft) {
            List<JsonValue> chosen = current(draft, field)
                    .filter(JsonValue.Array.class::isInstance)
                    .map(value -> ((JsonValue.Array) value).items())
                    .orElse(List.of());
            showing = true;
            boxes.forEach((value, box) -> box.setSelected(chosen.contains(text(value))));
            showing = false;
        }

        @Override
        public Optional<JsonValue> shown() {
            List<JsonValue> chosen = new ArrayList<>();
            boxes.forEach((value, box) -> {
                if (box.isSelected()) {
                    chosen.add(text(value));
                }
            });
            return Optional.of(new JsonValue.Array(chosen));
        }
    }

    // ---- 숫자 칸 ----

    private static final class NumberEditor implements FieldEditor {
        private final SettingField field;
        private final JSpinner spinner;
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        private final boolean integer;
        private boolean showing;

        NumberEditor(
                SettingField field,
                double min,
                double max,
                double step,
                boolean integer,
                Optional<String> unitKey,
                Context context,
                Sink sink) {
            this.field = field;
            this.integer = integer;
            SpinnerNumberModel model = integer
                    ? new SpinnerNumberModel(
                            Long.valueOf((long) min),
                            Long.valueOf((long) min),
                            Long.valueOf((long) max),
                            Long.valueOf(1))
                    : new SpinnerNumberModel(min, min, max, step);
            spinner = new JSpinner(model);
            spinner.setPreferredSize(
                    new Dimension(integer && max > 99_999 ? NUMBER_WIDTH + 24 : NUMBER_WIDTH, CONTROL_HEIGHT));
            spinner.addChangeListener(e -> {
                if (!showing) {
                    shown().ifPresent(value -> sink.submit(field.key(), Optional.of(value)));
                }
            });
            panel.setOpaque(false);
            panel.add(spinner);
            unitKey.ifPresent(
                    key -> panel.add(Themed.foreground(new JLabel(context.text().core(key)), ColorToken.MUTED)));
        }

        @Override
        public JComponent component() {
            return panel;
        }

        @Override
        public void show(SettingsDraft draft) {
            current(draft, field).ifPresent(value -> {
                showing = true;
                switch (value) {
                    case JsonValue.Int(long number) ->
                        spinner.setValue(integer ? (Object) number : (Object) (double) number);
                    case JsonValue.Real(double number) ->
                        spinner.setValue(integer ? (Object) (long) number : (Object) number);
                    default -> {}
                }
                showing = false;
            });
        }

        @Override
        public Optional<JsonValue> shown() {
            Object value = spinner.getValue();
            if (!(value instanceof Number number)) {
                return Optional.empty();
            }
            return Optional.of(
                    integer ? new JsonValue.Int(number.longValue()) : new JsonValue.Real(number.doubleValue()));
        }
    }

    // ---- 글자 · 글꼴 · 경로: Enter 나 포커스를 떠날 때 쓴다. 비우면 키를 지운다(기본값) ----

    private static final class TextEditor implements FieldEditor {
        private final SettingField field;
        private final Sink sink;
        private final JTextField input = new JTextField(TEXT_COLUMNS);
        private final JPanel panel = new JPanel(new BorderLayout(6, 0));
        private String shownText = "";

        TextEditor(SettingField field, boolean folder, Context context, Sink sink) {
            this.field = field;
            this.sink = sink;
            input.setPreferredSize(new Dimension(input.getPreferredSize().width, CONTROL_HEIGHT));
            input.addActionListener(e -> commit());
            input.addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    commit();
                }
            });
            panel.setOpaque(false);
            panel.add(input, BorderLayout.CENTER);
            if (folder) {
                JButton choose = new JButton(Msg.SETTINGS_WINDOW_CHOOSE_FOLDER.text());
                choose.addActionListener(e -> context.chooseFolder(panel).ifPresent(path -> {
                    input.setText(path.toString());
                    commit();
                }));
                panel.add(choose, BorderLayout.EAST);
            }
        }

        private void commit() {
            String typed = input.getText().strip();
            if (typed.equals(shownText)) {
                return;
            }
            shownText = typed;
            sink.submit(field.key(), typed.isEmpty() ? Optional.empty() : Optional.of(text(typed)));
        }

        @Override
        public JComponent component() {
            return panel;
        }

        @Override
        public void show(SettingsDraft draft) {
            String value = current(draft, field)
                    .filter(JsonValue.Text.class::isInstance)
                    .map(v -> ((JsonValue.Text) v).value())
                    .orElse("");
            if (!value.equals(shownText) || !input.getText().strip().equals(value)) {
                shownText = value;
                input.setText(value);
            }
        }

        @Override
        public Optional<JsonValue> shown() {
            return shownText.isEmpty() ? Optional.empty() : Optional.of(text(shownText));
        }
    }

    // ---- 글자 목록: 한 줄에 하나. 포커스를 떠날 때 쓴다. 비운 목록도 값이다(제외 없음 등) ----

    private static final class TextListEditor implements FieldEditor {
        private final SettingField field;
        private final JTextArea area = new JTextArea(LIST_ROWS, TEXT_COLUMNS);
        private final JScrollPane scroll = new JScrollPane(area);
        private List<String> shownLines = List.of();

        TextListEditor(SettingField field, Sink sink) {
            this.field = field;
            area.setToolTipText(Msg.SETTINGS_WINDOW_LIST_HINT.text());
            area.addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    List<String> typed = lines();
                    if (!typed.equals(shownLines)) {
                        shownLines = typed;
                        sink.submit(field.key(), Optional.of(array(typed)));
                    }
                }
            });
        }

        private List<String> lines() {
            List<String> lines = new ArrayList<>();
            for (String line : area.getText().split("\\R")) {
                if (!line.isBlank()) {
                    lines.add(line.strip());
                }
            }
            return lines;
        }

        private static JsonValue.Array array(List<String> lines) {
            List<JsonValue> items = new ArrayList<>();
            for (String line : lines) {
                items.add(text(line));
            }
            return new JsonValue.Array(items);
        }

        @Override
        public JComponent component() {
            return scroll;
        }

        @Override
        public void show(SettingsDraft draft) {
            List<String> values = new ArrayList<>();
            current(draft, field).ifPresent(value -> {
                if (value instanceof JsonValue.Array(List<JsonValue> items)) {
                    for (JsonValue item : items) {
                        if (item instanceof JsonValue.Text(String line)) {
                            values.add(line);
                        }
                    }
                }
            });
            if (!values.equals(shownLines) || !lines().equals(values)) {
                shownLines = List.copyOf(values);
                area.setText(String.join("\n", values));
            }
        }

        @Override
        public Optional<JsonValue> shown() {
            return Optional.of(array(shownLines));
        }
    }

    // ---- 색 구성표 카드 + 가져오기 ----

    static final class SchemeEditor implements FieldEditor {
        private final SettingField field;
        private final Context context;
        private final Sink sink;
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        private final List<SchemeCard> cards = new ArrayList<>();
        private String chosen = "";
        private List<TerminalScheme> known = List.of();

        SchemeEditor(SettingField field, Context context, Sink sink) {
            this.field = field;
            this.context = context;
            this.sink = sink;
            panel.setOpaque(false);
            rebuild();
        }

        private void rebuild() {
            known = context.userSchemes();
            panel.removeAll();
            cards.clear();
            for (TerminalSchemes.Card card : TerminalSchemes.cards(known)) {
                SchemeCard view = new SchemeCard(card, new SchemeCard.Listener() {
                    @Override
                    public void hovered(boolean inside) {
                        sink.preview(inside ? Optional.of(card.id()) : Optional.empty());
                    }

                    @Override
                    public void clicked() {
                        choose(card.id());
                    }
                });
                view.chosen(card.id().equals(chosen));
                cards.add(view);
                panel.add(view);
            }
            JButton importButton = new JButton(Msg.SETTINGS_WINDOW_SCHEME_IMPORT.text());
            importButton.addActionListener(e -> context.importScheme(panel));
            panel.add(importButton);
            panel.revalidate();
            panel.repaint();
        }

        void choose(String id) {
            sink.submit(field.key(), Optional.of(text(id)));
        }

        @Override
        public JComponent component() {
            return panel;
        }

        @Override
        public void show(SettingsDraft draft) {
            chosen = current(draft, field)
                    .filter(JsonValue.Text.class::isInstance)
                    .map(v -> ((JsonValue.Text) v).value())
                    .orElse("");
            if (!known.equals(context.userSchemes())) {
                rebuild();
            }
            for (SchemeCard card : cards) {
                card.chosen(card.id().equals(chosen));
            }
        }

        @Override
        public Optional<JsonValue> shown() {
            return chosen.isEmpty() ? Optional.empty() : Optional.of(text(chosen));
        }
    }

    // ---- 키 입력 칸 ----

    static final class KeyEditor implements FieldEditor {
        private final SettingField field;
        private final String actionId;
        private final Context context;
        private final Sink sink;
        private final JTextField input = new JTextField(14);
        private Optional<String> override = Optional.empty();

        KeyEditor(SettingField field, String actionId, Context context, Sink sink) {
            this.field = field;
            this.actionId = actionId;
            this.context = context;
            this.sink = sink;
            input.setEditable(false);
            input.setHorizontalAlignment(JTextField.CENTER);
            input.setPreferredSize(new Dimension(input.getPreferredSize().width, CONTROL_HEIGHT));
            input.putClientProperty("JTextField.placeholderText", Msg.SETTINGS_WINDOW_KEY_PRESS.text());
            // 터미널 · 창 키보다 먼저 이 칸이 키를 받는다 — 탭 · Esc 를 뺀 모든 키
            input.setFocusTraversalKeysEnabled(false);
            input.addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    e.consume();
                    if (e.getKeyCode() == KeyEvent.VK_ESCAPE && e.getModifiersEx() == 0) {
                        input.transferFocus();
                        return;
                    }
                    if (e.getKeyCode() == KeyEvent.VK_TAB && e.getModifiersEx() == 0) {
                        input.transferFocus();
                        return;
                    }
                    if (!KeyConflicts.isModifier(e.getKeyCode())) {
                        press(Key.pressed(e.getKeyCode(), e.getModifiersEx()));
                    }
                }
            });
        }

        void press(Key key) {
            switch (KeyConflicts.check(context.keymap(), actionId, key)) {
                case KeyConflicts.Accepted(String raw) -> sink.submit(field.key(), Optional.of(text(raw)));
                case KeyConflicts.ShellKey(String name, String raw) -> {
                    sink.submit(field.key(), Optional.of(text(raw)));
                    sink.warn(Msg.SETTINGS_WINDOW_KEY_SHELL.text(name));
                }
                case KeyConflicts.Reserved(String name) -> sink.warn(Msg.SETTINGS_WINDOW_KEY_RESERVED.text(name));
                case KeyConflicts.TakenBy(String name, String by) ->
                    sink.warn(Msg.SETTINGS_WINDOW_KEY_TAKEN.text(name, ownerName(by)));
            }
        }

        private String ownerName(String by) {
            return by.equals(Keymap.PREFIX_ID)
                    ? Msg.SETTINGS_WINDOW_KEY_PREFIX.text()
                    : context.text().core("settings.keys.action." + by);
        }

        @Override
        public JComponent component() {
            return input;
        }

        @Override
        public void show(SettingsDraft draft) {
            override = draft.valueOf(field.key())
                    .filter(JsonValue.Text.class::isInstance)
                    .map(v -> ((JsonValue.Text) v).value());
            input.setText(override.flatMap(Key::parse).map(Key::text).orElseGet(this::defaultText));
        }

        private String defaultText() {
            if (actionId.equals(Keymap.PREFIX_ID)) {
                return Msg.SETTINGS_WINDOW_KEY_NONE.text();
            }
            return ActionIds.actionOf(actionId)
                    .flatMap(action -> Keymap.defaults().keyOf(action))
                    .map(Msg.SETTINGS_WINDOW_KEY_DEFAULT::text)
                    .orElseGet(Msg.SETTINGS_WINDOW_KEY_NONE::text);
        }

        @Override
        public Optional<JsonValue> shown() {
            return override.map(FieldEditors::text);
        }
    }

    // ---- 기본 셸 ----

    private static final class ProfileEditor implements FieldEditor {
        private final SettingField field;
        private final Context context;
        private final JComboBox<String> combo = new JComboBox<>();
        private final List<Optional<String>> ids = new ArrayList<>();
        private boolean showing;

        ProfileEditor(SettingField field, Context context, Sink sink) {
            this.field = field;
            this.context = context;
            combo.setPreferredSize(new Dimension(240, CONTROL_HEIGHT));
            combo.addActionListener(e -> {
                int index = combo.getSelectedIndex();
                if (!showing && index >= 0) {
                    sink.submit(field.key(), ids.get(index).map(FieldEditors::text));
                }
            });
        }

        @Override
        public JComponent component() {
            return combo;
        }

        @Override
        public void show(SettingsDraft draft) {
            Optional<String> chosen = draft.valueOf(field.key())
                    .filter(JsonValue.Text.class::isInstance)
                    .map(v -> ((JsonValue.Text) v).value());
            showing = true;
            combo.removeAllItems();
            ids.clear();
            ids.add(Optional.empty());
            combo.addItem(Msg.SETTINGS_WINDOW_SHELL_NONE.text());
            boolean found = false;
            for (ShellProfile shell : context.shells()) {
                ids.add(Optional.of(shell.id().value()));
                combo.addItem(shell.name());
                found |= chosen.equals(Optional.of(shell.id().value()));
            }
            if (chosen.isPresent() && !found) {
                ids.add(chosen);
                combo.addItem(Msg.SETTINGS_WINDOW_SHELL_UNKNOWN.text(chosen.get()));
            }
            combo.setSelectedIndex(Math.max(0, ids.indexOf(chosen)));
            showing = false;
        }

        @Override
        public Optional<JsonValue> shown() {
            int index = combo.getSelectedIndex();
            return index < 0 ? Optional.empty() : ids.get(index).map(FieldEditors::text);
        }
    }

    // ---- 셸별 표 ----

    private static final class ProfileMapEditor implements FieldEditor {
        private final String property;
        private final Context context;
        private final Sink sink;
        private final JPanel panel = new JPanel(new GridBagLayout());
        private final Map<String, JTextField> cells = new LinkedHashMap<>();
        private final Map<String, String> shownValues = new LinkedHashMap<>();

        ProfileMapEditor(String property, Context context, Sink sink) {
            this.property = property;
            this.context = context;
            this.sink = sink;
            panel.setOpaque(false);
        }

        private ConfigPath cell(String id) {
            return ConfigPath.of("profiles", id, property);
        }

        private void rebuild(SettingsDraft draft) {
            Map<String, String> rows = new LinkedHashMap<>();
            for (ShellProfile shell : context.shells()) {
                rows.put(shell.id().value(), shell.name());
            }
            for (String id : draft.profileIds()) {
                rows.putIfAbsent(id, id);
            }
            if (rows.keySet().equals(cells.keySet())) {
                return;
            }
            panel.removeAll();
            cells.clear();
            GridBagConstraints at = new GridBagConstraints();
            at.insets = new Insets(2, 0, 2, 8);
            at.anchor = GridBagConstraints.WEST;
            int row = 0;
            for (Map.Entry<String, String> entry : rows.entrySet()) {
                String id = entry.getKey();
                at.gridy = row++;
                at.gridx = 0;
                at.fill = GridBagConstraints.NONE;
                panel.add(new JLabel(entry.getValue()), at);
                JTextField input = new JTextField(18);
                input.putClientProperty("JTextField.placeholderText", Msg.SETTINGS_WINDOW_SHELL_HOME.text());
                input.addActionListener(e -> commit(id, input));
                input.addFocusListener(new FocusAdapter() {
                    @Override
                    public void focusLost(FocusEvent e) {
                        commit(id, input);
                    }
                });
                at.gridx = 1;
                at.fill = GridBagConstraints.HORIZONTAL;
                panel.add(input, at);
                cells.put(id, input);
            }
            if (rows.isEmpty()) {
                panel.add(Themed.foreground(new JLabel(Msg.SETTINGS_WINDOW_SHELLS_LOADING.text()), ColorToken.MUTED));
            }
            panel.revalidate();
        }

        private void commit(String id, JTextField input) {
            String typed = input.getText().strip();
            if (typed.equals(shownValues.getOrDefault(id, ""))) {
                return;
            }
            shownValues.put(id, typed);
            sink.submit(cell(id), typed.isEmpty() ? Optional.empty() : Optional.of(text(typed)));
        }

        @Override
        public JComponent component() {
            return panel;
        }

        @Override
        public void show(SettingsDraft draft) {
            rebuild(draft);
            for (Map.Entry<String, JTextField> entry : cells.entrySet()) {
                String value = draft.valueOf(cell(entry.getKey()))
                        .filter(JsonValue.Text.class::isInstance)
                        .map(v -> ((JsonValue.Text) v).value())
                        .orElse("");
                shownValues.put(entry.getKey(), value);
                if (!entry.getValue().getText().strip().equals(value)) {
                    entry.getValue().setText(value);
                }
            }
        }

        @Override
        public Optional<JsonValue> shown() {
            Map<String, JsonValue> rows = new LinkedHashMap<>();
            shownValues.forEach((id, value) -> {
                if (!value.isEmpty()) {
                    rows.put(id, new JsonValue.Obj(Map.of(property, text(value))));
                }
            });
            return rows.isEmpty() ? Optional.empty() : Optional.of(new JsonValue.Obj(rows));
        }
    }
}
