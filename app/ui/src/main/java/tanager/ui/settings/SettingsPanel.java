package tanager.ui.settings;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.in.SettingsRegistry.FieldMatch;
import tanager.application.port.in.SettingsRegistry.SectionMatch;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.SettingsValues;
import tanager.application.port.out.TerminalScheme;
import tanager.domain.session.ShellProfile;
import tanager.ui.i18n.Msg;
import tanager.ui.i18n.NoticeText;
import tanager.ui.keys.Key;
import tanager.ui.keys.Keymap;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Themed;

/**
 * 설정 창 S1 의 내용(#274, ADR-0006 개정): 왼쪽 목록(폭 208 · 위 "설정 찾기" · 섹션 줄 · 아래 "설정 파일 열기 (JSON)") + 오른쪽 폼(섹션 제목 · "↺ 기본값으로
 * 되돌리기" · 항목 줄) + 아래 줄("✓ 바로 적용 · config.json 에 저장됨" · 닫기). 화면은 레지스트리({@link SettingsRegistry})만 보고 만든다 — 섹션을
 * 더하면 목록 · 찾기 · 폼에 저절로 나온다.
 *
 * <p>바로 적용: 값을 바꾸면 {@link Host#write} 로 그 키만 쓴다. 설정이 다시 읽히면({@code SettingsChanged}) {@link #configChanged} 로 값을 맞춘다 —
 * JSON 을 직접 고쳐도 같다. 창(JFrame)은 {@link SettingsWindow} 가 갖고, 이 패널은 화면 없이도 만들 수 있다. EDT 에서만 쓴다.
 */
public final class SettingsPanel {
    private static final int LIST_WIDTH = 208;
    private static final int SEARCH_WIDTH = 184;
    private static final int ROW_HEIGHT = 32;
    private static final int FORM_PAD = 28;
    private static final int TITLE_SIZE = 18;
    private static final int HINT_SIZE = 12;
    private static final int FOOTER_HEIGHT = 52;
    private static final String CHECK = "✓";
    private static final String BRACES = "{ }";

    /** 패널이 밖에 맡기는 일. */
    public interface Host {
        /** 키마다 값을 config.json 에 쓴다(비면 지운다). 블로킹하지 않는다 — 결과는 {@link #written} · {@link #failed} 로 온다. */
        void write(Map<ConfigPath, Optional<JsonValue>> changes);

        /** 설정 파일을 OS 편집기로 연다. */
        void openJson();

        /** 구성표 파일을 골라 가져온다. */
        void importScheme(Component parent);

        /** 그 구성표로 열린 터미널을 미리 본다(비면 끝). */
        void preview(Optional<String> schemeId);

        /** 섹션 되돌리기를 확인받는다. */
        boolean confirmReset(Component parent, String section, int count);

        /** 폴더를 고른다. */
        Optional<Path> chooseFolder(Component parent);
    }

    private final SettingsRegistry registry;
    private final SettingsText text;
    private final Host host;
    private final JPanel root = new JPanel(new BorderLayout());
    private final JTextField search = new JTextField();
    private final DefaultListModel<SectionMatch> listModel = new DefaultListModel<>();
    private final JList<SectionMatch> list = new JList<>(listModel);
    private final FormPanel form = new FormPanel();
    private final JScrollPane formScroll = new JScrollPane(form);
    private final JLabel status = new JLabel();
    private final JButton close = new JButton(Msg.SETTINGS_WINDOW_CLOSE.text());
    private final Map<String, FieldRow> rows = new LinkedHashMap<>();
    private final FieldEditors.Context context;
    private AppConfig config;
    private Keymap keymap;
    private List<ShellProfile> shells = List.of();
    private List<TerminalScheme> schemes = List.of();
    private List<SectionMatch> matches = List.of();
    private Optional<SectionMatch> shown = Optional.empty();
    private boolean listing;

    public SettingsPanel(SettingsRegistry registry, SettingsText text, Host host, AppConfig initial) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.text = Objects.requireNonNull(text, "text");
        this.host = Objects.requireNonNull(host, "host");
        this.config = Objects.requireNonNull(initial, "initial");
        this.keymap = Keymap.resolve(Keymap.defaults(), initial.keys()).keymap();
        this.context = new PanelContext();
        root.add(left(), BorderLayout.WEST);
        JPanel right = new JPanel(new BorderLayout());
        Themed.background(right, ColorToken.WINDOW);
        formScroll.setBorder(BorderFactory.createEmptyBorder());
        formScroll.getVerticalScrollBar().setUnitIncrement(ROW_HEIGHT);
        Themed.background(formScroll.getViewport(), ColorToken.WINDOW);
        right.add(formScroll, BorderLayout.CENTER);
        right.add(footer(), BorderLayout.SOUTH);
        root.add(right, BorderLayout.CENTER);
        relist();
    }

    /** 창에 놓을 내용. */
    public JComponent component() {
        return root;
    }

    /** "닫기" 를 누르면 부른다. */
    public void onClose(Runnable action) {
        Objects.requireNonNull(action, "action");
        close.addActionListener(e -> action.run());
    }

    /** 설정 찾기 칸으로 간다(Ctrl+F). */
    public void focusSearch() {
        search.requestFocusInWindow();
        search.selectAll();
    }

    /** 설정을 (다시) 읽었다 — 열린 폼의 값 · "↺ 변경됨" 을 맞춘다. */
    public void configChanged(AppConfig next) {
        this.config = Objects.requireNonNull(next, "next");
        this.keymap = Keymap.resolve(Keymap.defaults(), next.keys()).keymap();
        for (FieldRow row : rows.values()) {
            row.update(next);
        }
    }

    /** 찾은 셸들(기본 셸 · 셸별 표). */
    public void shellsChanged(List<ShellProfile> found) {
        this.shells = List.copyOf(found);
        configChanged(config);
    }

    /** 사용자 구성표 목록(카드). */
    public void schemesChanged(List<TerminalScheme> found) {
        this.schemes = List.copyOf(found);
        configChanged(config);
    }

    /** 쓴 뒤 다시 읽을 때 그 키에서 난 경고 — 그 칸에 보인다. */
    public void written(List<ConfigWarning> warnings) {
        status.setText(Msg.SETTINGS_WINDOW_APPLIED.text());
        Themed.foreground(status, ColorToken.MUTED);
        for (ConfigWarning warning : warnings) {
            String message = Msg.SETTINGS_WINDOW_NOT_USED.text(NoticeText.DEFAULT.of(warning));
            rowOf(warning).ifPresent(row -> row.warn(message));
        }
    }

    /** 쓰지 못했다(파일이 손상됐거나 새 버전이 쓴 파일 등) — 아래 줄에 보인다. */
    public void failed(String message) {
        status.setText(Msg.SETTINGS_WINDOW_SAVE_FAILED.text(message));
        Themed.foreground(status, ColorToken.WARN);
    }

    /** 아래 줄에 한 줄 알린다(구성표 가져오기 결과 등). */
    public void notice(String message) {
        status.setText(message);
        Themed.foreground(status, ColorToken.MUTED);
    }

    // ---- 왼쪽 목록 ----

    private JComponent left() {
        JPanel left = new JPanel(new BorderLayout());
        left.setPreferredSize(new Dimension(LIST_WIDTH, 0));
        Themed.background(left, ColorToken.SIDEBAR);
        left.setBorder(Themed.line(0, 0, 0, 1, ColorToken.BORDER));
        search.putClientProperty("JTextField.placeholderText", Msg.SETTINGS_WINDOW_SEARCH.text());
        search.putClientProperty("JTextField.showClearButton", true);
        search.setPreferredSize(new Dimension(SEARCH_WIDTH, 28));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                relist();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                relist();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                relist();
            }
        });
        JPanel top = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 12));
        top.setOpaque(false);
        top.add(search);
        left.add(top, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(ROW_HEIGHT);
        list.setOpaque(false);
        list.setCellRenderer(new SectionRenderer());
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !listing) {
                Optional.ofNullable(list.getSelectedValue()).ifPresent(this::showSection);
            }
        });
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        left.add(scroll, BorderLayout.CENTER);

        JPanel bottom = new JPanel();
        bottom.setOpaque(false);
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        bottom.setBorder(new EmptyBorder(8, 12, 12, 12));
        JButton json = new JButton(BRACES + "  " + Msg.SETTINGS_WINDOW_OPEN_JSON.text());
        json.setContentAreaFilled(false);
        json.setBorderPainted(false);
        json.setFocusable(false);
        json.setHorizontalAlignment(SwingConstants.LEFT);
        json.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        json.setBorder(new EmptyBorder(0, 0, 0, 0));
        Themed.foreground(json, ColorToken.ACCENT);
        json.addActionListener(e -> openJson());
        JLabel hint = new JLabel(Msg.SETTINGS_WINDOW_OPEN_JSON_HINT.text());
        hint.setFont(hint.getFont().deriveFont((float) HINT_SIZE));
        Themed.foreground(hint, ColorToken.MUTED);
        bottom.add(json);
        bottom.add(Box.createVerticalStrut(4));
        bottom.add(hint);
        left.add(bottom, BorderLayout.SOUTH);
        return left;
    }

    private void relist() {
        List<SectionMatch> found = registry.search(search.getText(), text);
        String keep = shown.map(m -> m.section().id()).orElse("");
        matches = found;
        listing = true;
        listModel.clear();
        for (SectionMatch match : found) {
            listModel.addElement(match);
        }
        listing = false;
        Optional<SectionMatch> next = found.stream()
                .filter(m -> m.section().id().equals(keep))
                .findFirst()
                .or(() -> found.stream().findFirst());
        if (next.isPresent()) {
            list.setSelectedValue(next.get(), true);
            showSection(next.get());
        } else {
            showNothing();
        }
    }

    // ---- 오른쪽 폼 ----

    private void showSection(SectionMatch match) {
        shown = Optional.of(match);
        rows.clear();
        form.removeAll();
        form.add(header(match.section()));
        for (FieldMatch field : match.fields()) {
            FieldRow row = new FieldRow(
                    match.section(), field.field(), field.labelHits(), context, host::write, host::preview);
            row.update(config);
            rows.put(field.field().id(), row);
            JComponent component = row.component();
            component.setAlignmentX(Component.LEFT_ALIGNMENT);
            form.add(component);
        }
        form.add(Box.createVerticalGlue());
        form.revalidate();
        form.repaint();
        formScroll.getVerticalScrollBar().setValue(0);
    }

    private void showNothing() {
        shown = Optional.empty();
        rows.clear();
        form.removeAll();
        JLabel none = Themed.foreground(new JLabel(Msg.SETTINGS_WINDOW_NO_MATCH.text()), ColorToken.MUTED);
        form.add(none);
        form.revalidate();
        form.repaint();
    }

    private JComponent header(SettingsSection section) {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.setBorder(new EmptyBorder(0, 0, 12, 0));
        JLabel title = new JLabel(text.text(section, section.titleKey()));
        title.setFont(title.getFont().deriveFont(Font.BOLD, (float) TITLE_SIZE));
        Themed.foreground(title, ColorToken.TEXT);
        JButton reset = new JButton(Msg.SETTINGS_WINDOW_RESET_SECTION.text());
        reset.setFocusable(false);
        reset.setContentAreaFilled(false);
        reset.setBorderPainted(false);
        Themed.foreground(reset, ColorToken.ACCENT);
        reset.addActionListener(e -> resetSection());
        header.add(title, BorderLayout.WEST);
        header.add(reset, BorderLayout.EAST);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, header.getPreferredSize().height));
        return header;
    }

    private JComponent footer() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setPreferredSize(new Dimension(0, FOOTER_HEIGHT));
        Themed.background(footer, ColorToken.SIDEBAR);
        footer.setBorder(new javax.swing.border.CompoundBorder(
                Themed.line(1, 0, 0, 0, ColorToken.BORDER), new EmptyBorder(0, FORM_PAD, 0, 16)));
        JPanel applied = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 16));
        applied.setOpaque(false);
        JLabel check = Themed.foreground(new JLabel(CHECK), ColorToken.OK);
        status.setText(Msg.SETTINGS_WINDOW_APPLIED.text());
        Themed.foreground(status, ColorToken.MUTED);
        applied.add(check);
        applied.add(status);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 12));
        buttons.setOpaque(false);
        buttons.add(close);
        footer.add(applied, BorderLayout.CENTER);
        footer.add(buttons, BorderLayout.EAST);
        return footer;
    }

    /** 섹션 "↺ 기본값으로 되돌리기": 되돌릴 항목 수를 보이고 확인받은 뒤 바뀐 키를 모두 지운다. */
    void resetSection() {
        if (shown.isEmpty()) {
            return;
        }
        SettingsSection section = shown.get().section();
        Map<ConfigPath, Optional<JsonValue>> changes = SettingsValues.resetChanges(section, config);
        if (changes.isEmpty()) {
            return;
        }
        int count = 0;
        for (SettingField field : section.fields()) {
            count += SettingsValues.changed(field, config) ? 1 : 0;
        }
        if (host.confirmReset(root, text.text(section, section.titleKey()), count)) {
            host.write(changes);
        }
    }

    void openJson() {
        host.openJson();
    }

    // 경고 키(점으로 이은 글자 · 배열 원소 [i])가 그 항목 아래인 줄
    private Optional<FieldRow> rowOf(ConfigWarning warning) {
        String key = switch (warning) {
            case ConfigWarning.IgnoredValue(String k, ConfigWarning.IgnoredReason reason) -> k;
            case ConfigWarning.OutOfRange(String k, String found, String used) -> k;
            case ConfigWarning.NewerVersion newer -> "";
        };
        for (FieldRow row : rows.values()) {
            String id = row.field().id();
            if (key.equals(id) || key.startsWith(id + ".") || key.startsWith(id + "[")) {
                return Optional.of(row);
            }
        }
        return Optional.empty();
    }

    // ---- 테스트 · 진단 ----

    void search(String query) {
        search.setText(query);
    }

    List<String> listedSections() {
        List<String> ids = new ArrayList<>();
        for (SectionMatch match : matches) {
            ids.add(match.section().id());
        }
        return ids;
    }

    Optional<String> selected() {
        return shown.map(m -> m.section().id());
    }

    void select(String sectionId) {
        for (SectionMatch match : matches) {
            if (match.section().id().equals(sectionId)) {
                list.setSelectedValue(match, true);
                showSection(match);
            }
        }
    }

    List<String> shownFields() {
        return List.copyOf(rows.keySet());
    }

    List<FieldRow> shownRows() {
        return List.copyOf(rows.values());
    }

    String footerText() {
        return CHECK + " " + status.getText();
    }

    String labelText(String key) {
        return row(key).labelText();
    }

    boolean changedMark(String key) {
        return row(key).changedShown();
    }

    void resetField(String key) {
        row(key).reset();
    }

    Optional<String> warning(String key) {
        return row(key).warningText();
    }

    Optional<JsonValue> shownValue(String key) {
        return row(key).editor().shown();
    }

    void choose(String key, String value) {
        switch (row(key).editor()) {
            case FieldEditors.ChoiceEditor choice -> choice.choose(value);
            case FieldEditors.SchemeEditor scheme -> scheme.choose(value);
            default -> throw new IllegalArgumentException("고르기 항목이 아니다: " + key);
        }
    }

    void enter(String key, JsonValue value) {
        FieldRow row = row(key);
        row.submit(row.field().key(), Optional.of(value));
    }

    void pressKey(String key, Key pressed) {
        if (!(row(key).editor() instanceof FieldEditors.KeyEditor editor)) {
            throw new IllegalArgumentException("키 항목이 아니다: " + key);
        }
        editor.press(pressed);
    }

    void hoverScheme(String key, Optional<String> schemeId) {
        row(key).preview(schemeId);
    }

    private FieldRow row(String key) {
        FieldRow row = rows.get(key);
        if (row == null) {
            throw new IllegalArgumentException("보이는 항목이 아니다: " + key);
        }
        return row;
    }

    private final class PanelContext implements FieldEditors.Context {
        @Override
        public SettingsText text() {
            return text;
        }

        @Override
        public Keymap keymap() {
            return keymap;
        }

        @Override
        public List<ShellProfile> shells() {
            return shells;
        }

        @Override
        public List<TerminalScheme> userSchemes() {
            return schemes;
        }

        @Override
        public Optional<Path> chooseFolder(Component parent) {
            return host.chooseFolder(parent);
        }

        @Override
        public void importScheme(Component parent) {
            host.importScheme(parent);
        }
    }

    // 폭은 창을 따르고 세로로만 스크롤한다
    private static final class FormPanel extends JPanel implements Scrollable {
        FormPanel() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(new EmptyBorder(FORM_PAD, FORM_PAD, FORM_PAD, FORM_PAD));
            Themed.background(this, ColorToken.WINDOW);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return ROW_HEIGHT;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction) {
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

    // 섹션 줄 32: 선택 = select 바탕 + 왼쪽 2px accent. 찾기에 걸린 제목 글자는 밑줄
    private final class SectionRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> owner, Object value, int index, boolean selected, boolean focused) {
            super.getListCellRendererComponent(owner, value, index, selected, false);
            if (value instanceof SectionMatch match) {
                SettingsSection section = match.section();
                setText(Highlight.html(text.text(section, section.titleKey()), match.titleHits()));
            }
            setOpaque(selected);
            if (selected) {
                Themed.background(this, ColorToken.SELECT);
                setBorder(new javax.swing.border.CompoundBorder(
                        Themed.line(0, 2, 0, 0, ColorToken.ACCENT), new EmptyBorder(0, 14, 0, 8)));
            } else {
                setBorder(new EmptyBorder(0, 16, 0, 8));
            }
            Themed.foreground(this, ColorToken.TEXT);
            return this;
        }
    }
}
