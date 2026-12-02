package tanager.ui.settings;

import java.awt.BorderLayout;
import java.awt.Component;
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
import java.util.function.Consumer;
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
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.in.SettingsRegistry.FieldMatch;
import tanager.application.port.in.SettingsRegistry.SectionMatch;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.TerminalScheme;
import tanager.domain.session.ShellProfile;
import tanager.ui.i18n.Msg;
import tanager.ui.i18n.NoticeText;
import tanager.ui.keys.Key;
import tanager.ui.keys.Keymap;
import tanager.ui.theme.ColorToken;
import tanager.ui.theme.Spacing;
import tanager.ui.theme.Themed;

/**
 * 설정 창 S1 의 내용(#274, ADR-0006 개정): 왼쪽 목록(폭 208 · 위 "설정 찾기" · 섹션 줄. 설정 파일 열기 버튼은 #302 에서 뺐다) + 오른쪽 폼(섹션 제목 · "↺ 기본값으로
 * 되돌리기" · 항목 줄) + 아래 줄(왼쪽 상태 문구 · 오른쪽 [저장] [취소] [적용]). 화면은 레지스트리({@link SettingsRegistry})만 보고 만든다 — 섹션을
 * 더하면 목록 · 찾기 · 폼에 저절로 나온다.
 *
 * <p>저장해야 반영(#310, 사용자 결정 2026-12-01): 값을 바꾸면 창 안 값({@link SettingsDraft})만 바뀐다. [저장](닫기) · [적용](열어 둠)을 누르면
 * 바뀐 키를 {@link Host#write} 로 한 번에 쓰고, 반영은 다른 길과 같이 {@code SettingsChanged} 로 온다. 변경이 있는 채 닫으면
 * {@link Host#confirmUnsaved} 로 묻는다. 설정이 다시 읽히면({@link #configChanged}) 변경이 없는 줄만 새 값을 보인다. 창(JFrame)은
 * {@link SettingsWindow} 가 갖고, 이 패널은 화면 없이도 만들 수 있다. EDT 에서만 쓴다.
 */
public final class SettingsPanel {
    private static final int LIST_WIDTH = 208;
    private static final int SEARCH_WIDTH = 184;
    private static final int ROW_HEIGHT = 32;
    private static final int FORM_PAD = 28;
    private static final int TITLE_SIZE = 18;
    private static final int FOOTER_HEIGHT = 52;
    private static final String CHECK = "✓";
    // 저장한 뒤 "✓ 저장됨" 을 보이는 시간
    private static final int SAVED_FLASH_MS = 2000;

    /** 저장하지 않은 변경이 있는 채 닫을 때 고른 것. */
    public enum Unsaved {
        /** 저장하고 닫는다. */
        SAVE,
        /** 버리고 닫는다. */
        DISCARD,
        /** 닫지 않는다. */
        KEEP
    }

    /** 패널이 밖에 맡기는 일. */
    public interface Host {
        /**
         * 바뀐 키들을 한 번에 config.json 에 쓴다(비면 지운다). 블로킹하지 않는다 — 결과는 {@link SettingsPanel#saved} ·
         * {@link SettingsPanel#failed} 로 온다.
         */
        void write(Map<ConfigPath, Optional<JsonValue>> changes);

        /** 저장하지 않은 변경 {@code count} 개가 있는 채 닫으려 한다 — 저장 · 버리기 · 취소를 묻는다. */
        Unsaved confirmUnsaved(Component parent, int count);

        /** 구성표 파일을 골라 가져온다. */
        void importScheme(Component parent);

        /** 그 구성표로 열린 터미널을 미리 본다(비면 끝). */
        void preview(Optional<String> schemeId);

        /** 섹션 되돌리기를 확인받는다. */
        boolean confirmReset(Component parent, String section, int count);

        /** 폴더를 고른다. */
        Optional<Path> chooseFolder(Component parent);

        /** 이름이 {@code fileName} 인 파일을 고른다. */
        Optional<Path> chooseFile(Component parent, String fileName);

        /** {@code path} 를 그 셸로 쓸 수 있는지 백그라운드에서 보고, 쓸 수 없을 때만 EDT 에서 이유를 준다(#328). */
        void checkExecutable(ShellTool tool, String path, Consumer<ExecutableProblem> rejected);

        /** 시작할 때만 읽는 키(화면 언어, #302)면 이번 실행이 시작할 때의 값. 다르면 그 행에 "다시 시작하면 적용됩니다". */
        Optional<JsonValue> startValue(ConfigPath key);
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
    private final JLabel check = new JLabel(CHECK);
    private final JLabel status = new JLabel();
    private final JButton save = new JButton(Msg.SETTINGS_WINDOW_SAVE.text());
    private final JButton cancel = new JButton(Msg.SETTINGS_WINDOW_CANCEL.text());
    private final JButton apply = new JButton(Msg.SETTINGS_WINDOW_APPLY.text());
    private final Timer savedFlash = new Timer(SAVED_FLASH_MS, e -> endSavedFlash());
    private final Map<String, FieldRow> rows = new LinkedHashMap<>();
    private final FieldEditors.Context context;
    private SettingsDraft draft;
    private Keymap keymap;
    private Runnable closeAction = () -> {};
    // 쓰는 중인 변경(결과가 오면 빠진다)과 끝나면 닫을지
    private Optional<Map<ConfigPath, Optional<JsonValue>>> saving = Optional.empty();
    private boolean closeAfterSave;
    private Optional<String> failure = Optional.empty();
    private Optional<String> note = Optional.empty();
    private boolean savedShown;
    private List<ShellProfile> shells = List.of();
    private List<ShellExecutable> executables = List.of();
    private List<TerminalScheme> schemes = List.of();
    private List<SectionMatch> matches = List.of();
    private Optional<SectionMatch> shown = Optional.empty();
    private boolean listing;

    public SettingsPanel(SettingsRegistry registry, SettingsText text, Host host, AppConfig initial) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.text = Objects.requireNonNull(text, "text");
        this.host = Objects.requireNonNull(host, "host");
        this.draft = SettingsDraft.of(Objects.requireNonNull(initial, "initial"));
        this.keymap = Keymap.resolve(Keymap.defaults(), draft.keys()).keymap();
        this.context = new PanelContext();
        savedFlash.setRepeats(false);
        save.addActionListener(e -> save());
        cancel.addActionListener(e -> cancel());
        apply.addActionListener(e -> apply());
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
        renderFooter();
    }

    /** 창에 놓을 내용. */
    public JComponent component() {
        return root;
    }

    /** 창을 닫아도 될 때 부른다(변경이 없거나 · 버렸거나 · 저장이 끝났을 때). */
    public void onClose(Runnable action) {
        this.closeAction = Objects.requireNonNull(action, "action");
    }

    /** 기본 버튼(Enter) — [저장]. */
    public JButton defaultButton() {
        return save;
    }

    /** [저장]: 바뀐 키를 한 번에 쓰고, 끝나면 창을 닫는다. 쓸 수 없는 값이 있거나 바뀐 것이 없으면 쓰지 않는다. */
    public void save() {
        store(true);
    }

    /** [적용]: 바뀐 키를 한 번에 쓰고 창은 열어 둔다. */
    public void apply() {
        store(false);
    }

    /** [취소] · Esc · 창 닫기: 저장하지 않은 변경이 있으면 저장 · 버리기 · 취소를 묻는다. */
    public void cancel() {
        if (saving.isPresent()) {
            closeAfterSave = true;
            return;
        }
        if (draft.isEmpty()) {
            discard();
            closeAction.run();
            return;
        }
        switch (host.confirmUnsaved(root, draft.count())) {
            case SAVE -> save();
            case DISCARD -> {
                discard();
                closeAction.run();
            }
            case KEEP -> {}
        }
    }

    /** 설정 찾기 칸으로 간다(Ctrl+F). */
    public void focusSearch() {
        search.requestFocusInWindow();
        search.selectAll();
    }

    /** 설정을 (다시) 읽었다(JSON 을 고쳤거나 창 밖에서 바꿨다) — 저장하지 않은 변경이 없는 줄만 새 값을 보인다. */
    public void configChanged(AppConfig next) {
        draft = draft.rebase(Objects.requireNonNull(next, "next"));
        refresh();
    }

    /** 찾은 셸들(기본 셸 · 셸별 표). */
    public void shellsChanged(List<ShellProfile> found) {
        this.shells = List.copyOf(found);
        refresh();
    }

    /** 셸마다 지금 연결된 실행 파일(#328). */
    public void executablesChanged(List<ShellExecutable> found) {
        this.executables = List.copyOf(found);
        refresh();
    }

    /** 사용자 구성표 목록(카드). */
    public void schemesChanged(List<TerminalScheme> found) {
        this.schemes = List.copyOf(found);
        refresh();
    }

    /**
     * 쓰기가 끝났다: 보낸 변경을 빼고 "✓ 저장됨" 을 잠깐 보인다. 다시 읽을 때 그 키에서 난 경고는 그 칸에 보이고, 경고가 있으면 [저장] 이어도 창을
     * 닫지 않는다.
     */
    public void saved(AppConfig next, List<ConfigWarning> warnings) {
        Map<ConfigPath, Optional<JsonValue>> sent = saving.orElse(Map.of());
        boolean close = closeAfterSave && warnings.isEmpty();
        saving = Optional.empty();
        closeAfterSave = false;
        failure = Optional.empty();
        note = Optional.empty();
        draft = draft.afterSave(sent, Objects.requireNonNull(next, "next"));
        refresh();
        for (ConfigWarning warning : warnings) {
            String message = Msg.SETTINGS_WINDOW_NOT_USED.text(NoticeText.DEFAULT.of(warning));
            rowOf(warning).ifPresent(row -> row.warn(message));
        }
        savedShown = true;
        savedFlash.restart();
        renderFooter();
        if (close) {
            closeAction.run();
        }
    }

    /** 쓰지 못했다(파일이 손상됐거나 새 버전이 쓴 파일 등) — 변경을 남기고 아래 줄에 경고를 보인다. 창은 닫지 않는다. */
    public void failed(String message) {
        saving = Optional.empty();
        closeAfterSave = false;
        failure = Optional.of(Msg.SETTINGS_WINDOW_SAVE_FAILED.text(message));
        renderFooter();
    }

    /** 쓰기 전 검사에 걸려 아무것도 쓰지 않았다(없는 셸 실행 파일, #328) — 그 칸에 알리고 변경을 남긴다. 창은 닫지 않는다. */
    public void rejected(Map<ConfigPath, String> reasons) {
        failed(String.join(" · ", reasons.values()));
        for (FieldRow row : rows.values()) {
            Optional.ofNullable(reasons.get(row.field().key())).ifPresent(row::reject);
        }
    }

    /** 아래 줄에 한 줄 알린다(구성표 가져오기 결과 등). */
    public void notice(String message) {
        note = Optional.of(message);
        savedShown = false;
        renderFooter();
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
            FieldRow row =
                    new FieldRow(match.section(), field.field(), field.labelHits(), context, this::edit, host::preview);
            row.update(draft);
            rows.put(field.field().id(), row);
            JComponent component = row.component();
            component.setAlignmentX(Component.LEFT_ALIGNMENT);
            form.add(component);
        }
        form.add(Box.createVerticalGlue());
        form.revalidate();
        form.repaint();
        formScroll.getVerticalScrollBar().setValue(0);
        renderFooter();
    }

    private void showNothing() {
        shown = Optional.empty();
        rows.clear();
        form.removeAll();
        JLabel none = Themed.foreground(new JLabel(Msg.SETTINGS_WINDOW_NO_MATCH.text()), ColorToken.MUTED);
        form.add(none);
        form.revalidate();
        form.repaint();
        renderFooter();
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
        // 저장 · 취소 · 적용(IDE 의 확인 · 취소 · 적용 차례), 폭을 맞춘다. FlowLayout 은 끝에도 간격을 두므로 오른쪽 여백에서 뺀다
        int gap = Spacing.BUTTON_GAP.px();
        footer.setBorder(new javax.swing.border.CompoundBorder(
                Themed.line(1, 0, 0, 0, ColorToken.BORDER), new EmptyBorder(0, FORM_PAD, 0, Math.max(0, 16 - gap))));
        JPanel state = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 16));
        state.setOpaque(false);
        Themed.foreground(check, ColorToken.OK);
        state.add(check);
        state.add(status);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, gap, 12));
        buttons.setOpaque(false);
        int width = 0;
        for (JButton button : List.of(save, cancel, apply)) {
            width = Math.max(width, button.getPreferredSize().width);
        }
        for (JButton button : List.of(save, cancel, apply)) {
            button.setPreferredSize(new Dimension(width, button.getPreferredSize().height));
            buttons.add(button);
        }
        footer.add(state, BorderLayout.CENTER);
        footer.add(buttons, BorderLayout.EAST);
        return footer;
    }

    // 아래 줄: 왼쪽 문구(쓸 수 없는 값 > 저장 실패 > 저장하지 않은 변경 N개 > ✓ 저장됨 > 알림 > 없음)와 [저장] · [적용] 켜기
    private void renderFooter() {
        boolean ready = ready();
        save.setEnabled(ready);
        apply.setEnabled(ready);
        boolean flash = false;
        String message = "";
        ColorToken color = ColorToken.MUTED;
        if (invalidCount() > 0) {
            message = Msg.SETTINGS_WINDOW_CANNOT_SAVE.text();
            color = ColorToken.WARN;
        } else if (failure.isPresent()) {
            message = failure.get();
            color = ColorToken.WARN;
        } else if (!draft.isEmpty()) {
            message = Msg.SETTINGS_WINDOW_PENDING.text(draft.count());
            color = ColorToken.ACCENT;
        } else if (savedShown) {
            message = Msg.SETTINGS_WINDOW_SAVED.text();
            flash = true;
        } else if (note.isPresent()) {
            message = note.get();
        }
        check.setVisible(flash);
        status.setText(message);
        Themed.foreground(status, color);
    }

    private boolean ready() {
        return !draft.isEmpty() && invalidCount() == 0 && saving.isEmpty();
    }

    private int invalidCount() {
        int count = 0;
        for (FieldRow row : rows.values()) {
            count += row.invalid() ? 1 : 0;
        }
        return count;
    }

    private void store(boolean close) {
        if (!ready()) {
            renderFooter();
            return;
        }
        Map<ConfigPath, Optional<JsonValue>> changes = draft.pending();
        saving = Optional.of(changes);
        closeAfterSave = close;
        failure = Optional.empty();
        savedShown = false;
        renderFooter();
        host.write(changes);
    }

    // 줄이 창 안 값을 바꿨다(빈 변경 = 받지 않은 값을 알렸다)
    private void edit(Map<ConfigPath, Optional<JsonValue>> changes) {
        if (!changes.isEmpty()) {
            draft = draft.edit(changes);
            savedShown = false;
            note = Optional.empty();
        }
        refresh();
    }

    private void discard() {
        draft = draft.discard();
        failure = Optional.empty();
        for (FieldRow row : rows.values()) {
            row.discard();
        }
        refresh();
    }

    private void refresh() {
        keymap = Keymap.resolve(Keymap.defaults(), draft.keys()).keymap();
        for (FieldRow row : rows.values()) {
            row.update(draft);
        }
        renderFooter();
    }

    void endSavedFlash() {
        savedFlash.stop();
        savedShown = false;
        renderFooter();
    }

    /** 섹션 "↺ 기본값으로 되돌리기": 되돌릴 항목 수를 보이고 확인받은 뒤 창 안에서 바뀐 키를 모두 지운다(저장할 때 쓴다). */
    void resetSection() {
        if (shown.isEmpty()) {
            return;
        }
        SettingsSection section = shown.get().section();
        Map<ConfigPath, Optional<JsonValue>> changes = draft.resetChanges(section);
        if (changes.isEmpty()) {
            return;
        }
        int count = 0;
        for (SettingField field : section.fields()) {
            count += draft.changed(field) ? 1 : 0;
        }
        if (host.confirmReset(root, text.text(section, section.titleKey()), count)) {
            for (FieldRow row : rows.values()) {
                row.discard();
            }
            edit(changes);
        }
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
        return (check.isVisible() ? CHECK + " " : "") + status.getText();
    }

    int pendingCount() {
        return draft.count();
    }

    boolean unsavedMark(String key) {
        return row(key).unsavedShown();
    }

    boolean canSave() {
        return save.isEnabled();
    }

    boolean canApply() {
        return apply.isEnabled();
    }

    int savedFlashMillis() {
        return savedFlash.getInitialDelay();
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

    Optional<String> restartNotice(String key) {
        return row(key).noticeText();
    }

    List<String> optionLabels(String key) {
        if (!(row(key).editor() instanceof FieldEditors.ChoiceEditor choice)) {
            throw new IllegalArgumentException("고르기 항목이 아니다: " + key);
        }
        return choice.labels();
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

    ShellExecutableEditor executable(String key) {
        if (!(row(key).editor() instanceof ShellExecutableEditor editor)) {
            throw new IllegalArgumentException("셸 실행 파일 항목이 아니다: " + key);
        }
        return editor;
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
        public Optional<Path> chooseFile(Component parent, String fileName) {
            return host.chooseFile(parent, fileName);
        }

        @Override
        public Optional<ShellExecutable> executable(ShellTool tool) {
            for (ShellExecutable executable : executables) {
                if (executable.tool() == tool) {
                    return Optional.of(executable);
                }
            }
            return Optional.empty();
        }

        @Override
        public void checkExecutable(ShellTool tool, String path, Consumer<ExecutableProblem> rejected) {
            host.checkExecutable(tool, path, rejected);
        }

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

        @Override
        public Optional<JsonValue> startValue(ConfigPath key) {
            return host.startValue(key);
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
