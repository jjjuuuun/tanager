package tanager.ui.settings;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileFilter;
import javax.swing.filechooser.FileNameExtensionFilter;
import tanager.application.port.in.ColorSchemesUseCase;
import tanager.application.port.in.ListProfilesUseCase;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.in.SettingsUseCase;
import tanager.application.port.in.SettingsUseCase.SettingsChange;
import tanager.application.port.in.ShellExecutablesUseCase;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.SchemeImportError;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.TerminalScheme;
import tanager.domain.session.ShellProfile;
import tanager.domain.shared.Result;
import tanager.ui.brand.AppIcon;
import tanager.ui.chrome.ConfirmDialog;
import tanager.ui.i18n.Msg;
import tanager.ui.i18n.NoticeText;

/**
 * 설정 창 S1(#274, ADR-0006 개정): 모달이 아닌 별도 창 900×640(최소 720×480). 한 번 만든 창을 닫으면 숨기기만 해서 앱이 도는 동안 마지막 크기 · 자리를
 * 기억하고, 이미 열려 있으면 앞으로 가져온다. [저장] · [적용]을 누르면 바뀐 키를 백그라운드에서 한 번에 config.json 에 쓴다({@link
 * SettingsUseCase#change}, #310) — 반영은 다른 길과 같이 {@code SettingsChanged} 로 온다. Enter = 저장, Esc · 창 닫기 = 취소(저장하지 않은
 * 변경이 있으면 묻는다). EDT 에서만 쓴다.
 */
public final class SettingsWindow {
    private static final System.Logger LOG = System.getLogger(SettingsWindow.class.getName());
    private static final int WIDTH = 900;
    private static final int HEIGHT = 640;
    private static final int MIN_WIDTH = 720;
    private static final int MIN_HEIGHT = 480;
    private static final String FIND = "tanager.settings.find";
    private static final String CANCEL = "tanager.settings.cancel";

    /** 창이 밖에서 받는 것들. {@code startValues}: 시작할 때만 읽는 키(화면 언어, #302)의 이번 실행 시작 값. */
    public record Services(
            SettingsRegistry registry,
            SettingsUseCase settings,
            ColorSchemesUseCase schemes,
            ListProfilesUseCase profiles,
            ShellExecutablesUseCase executables,
            Map<ConfigPath, JsonValue> startValues,
            Consumer<Optional<String>> preview,
            Consumer<List<TerminalScheme>> schemesLoaded,
            Executor background,
            Executor ui) {
        public Services {
            Objects.requireNonNull(registry, "registry");
            Objects.requireNonNull(settings, "settings");
            Objects.requireNonNull(schemes, "schemes");
            Objects.requireNonNull(profiles, "profiles");
            Objects.requireNonNull(executables, "executables");
            startValues = Map.copyOf(startValues);
            Objects.requireNonNull(preview, "preview");
            Objects.requireNonNull(schemesLoaded, "schemesLoaded");
            Objects.requireNonNull(background, "background");
            Objects.requireNonNull(ui, "ui");
        }
    }

    private final Services services;
    private final Component owner;
    private final SettingsText text = SettingsText.of(Locale.getDefault(Locale.Category.DISPLAY));
    private Optional<JFrame> frame = Optional.empty();
    private Optional<SettingsPanel> panel = Optional.empty();
    private AppConfig latest;
    private List<TerminalScheme> schemes = List.of();

    /** @param owner 처음 띄울 때 가운데에 둘 창(메인 창) */
    public SettingsWindow(Services services, Component owner) {
        this.services = Objects.requireNonNull(services, "services");
        this.owner = Objects.requireNonNull(owner, "owner");
        this.latest = services.settings().current();
    }

    /** 창을 띄운다. 이미 열려 있으면 앞으로 가져온다(같은 창 하나). */
    public void show() {
        show(Optional.empty());
    }

    /** 창을 띄우고 {@code section} 이 있으면 그 섹션을 보인다(설정 메뉴의 색 구성표 · 키, #302). */
    public void show(Optional<String> section) {
        JFrame window = frame.orElseGet(this::create);
        section.ifPresent(id -> panel.ifPresent(p -> p.select(id)));
        if (!window.isVisible()) {
            // 닫아 둔 사이 설치하거나 지운 셸 실행 파일을 다시 본다(#328)
            panel.ifPresent(this::loadShells);
            window.setVisible(true);
        }
        if ((window.getExtendedState() & JFrame.ICONIFIED) != 0) {
            window.setExtendedState(window.getExtendedState() & ~JFrame.ICONIFIED);
        }
        window.toFront();
        window.requestFocus();
    }

    /** 설정이 (다시) 읽혔다. 창이 아직 없으면 값만 들고 있다. */
    public void settingsChanged(AppConfig config) {
        boolean executablesMoved = !latest.shells().equals(config.shells());
        latest = Objects.requireNonNull(config, "config");
        panel.ifPresent(p -> p.configChanged(config));
        if (executablesMoved) {
            panel.ifPresent(this::loadShells);
        }
    }

    /** 사용자 구성표를 백그라운드에서 읽어 터미널 색 · 카드에 넣는다. 시작할 때 한 번, 가져온 뒤 다시 부른다. */
    public void loadSchemes() {
        services.background().execute(() -> {
            List<TerminalScheme> found;
            try {
                found = services.schemes().userSchemes();
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "사용자 색 구성표를 읽지 못했다", e);
                found = List.of();
            }
            List<TerminalScheme> loaded = found;
            services.ui().execute(() -> {
                schemes = loaded;
                services.schemesLoaded().accept(loaded);
                panel.ifPresent(p -> p.schemesChanged(loaded));
            });
        });
    }

    private JFrame create() {
        SettingsPanel content = new SettingsPanel(services.registry(), text, new WindowHost(), latest);
        content.schemesChanged(schemes);
        JFrame window = new JFrame(Msg.SETTINGS_WINDOW_TITLE.text());
        window.setIconImages(AppIcon.images());
        // 닫기는 패널이 정한다 — 저장하지 않은 변경이 있으면 묻는다(#310)
        window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                content.cancel();
            }
        });
        window.setContentPane(content.component());
        window.setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        window.setSize(WIDTH, HEIGHT);
        window.setLocationRelativeTo(owner);
        content.onClose(() -> window.setVisible(false));
        JComponent root = window.getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK), FIND);
        root.getActionMap().put(FIND, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                content.focusSearch();
            }
        });
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), CANCEL);
        root.getActionMap().put(CANCEL, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                content.cancel();
            }
        });
        window.getRootPane().setDefaultButton(content.defaultButton());
        frame = Optional.of(window);
        panel = Optional.of(content);
        return window;
    }

    private void loadShells(SettingsPanel content) {
        services.background().execute(() -> {
            List<ShellExecutable> executables;
            try {
                executables = services.executables().executables();
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "셸 실행 파일 상태를 읽지 못했다", e);
                executables = List.of();
            }
            List<ShellExecutable> connected = executables;
            services.ui().execute(() -> content.executablesChanged(connected));
            List<ShellProfile> shells;
            try {
                shells = services.profiles().list();
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "셸 목록을 읽지 못했다 — 설정 창의 셸 칸이 비어 보인다", e);
                shells = List.of();
            }
            List<ShellProfile> found = shells;
            services.ui().execute(() -> content.shellsChanged(found));
        });
    }

    private static String reason(SchemeImportError error) {
        return switch (error) {
            case SchemeImportError.Unreadable unreadable -> Msg.SETTINGS_WINDOW_SCHEME_UNREADABLE.text();
            case SchemeImportError.TooLarge large -> Msg.SETTINGS_WINDOW_SCHEME_TOO_LARGE.text();
            case SchemeImportError.Invalid(SchemeImportError.Problem problem, String detail) ->
                Msg.SETTINGS_WINDOW_SCHEME_FORMAT.text(detail);
            case SchemeImportError.Reserved(String id) -> Msg.SETTINGS_WINDOW_SCHEME_RESERVED.text(id);
            case SchemeImportError.WriteFailed failed -> Msg.SETTINGS_WINDOW_SCHEME_WRITE.text();
        };
    }

    // 저장 직전에 한 번 더 본다 — 칸의 확인이 끝나기 전에 [저장]을 눌렀을 수 있다(#328)
    private Map<ConfigPath, String> unusableExecutables(Map<ConfigPath, Optional<JsonValue>> changes) {
        Map<ConfigPath, String> unusable = new LinkedHashMap<>();
        for (ShellTool tool : ShellTool.values()) {
            if (changes.getOrDefault(tool.configPath(), Optional.empty()).orElse(null)
                    instanceof JsonValue.Text(String path)) {
                services.executables()
                        .check(tool, path)
                        .ifPresent(problem ->
                                unusable.put(tool.configPath(), ShellExecutableView.problem(problem, tool, path)));
            }
        }
        return unusable;
    }

    private final class WindowHost implements SettingsPanel.Host {
        @Override
        public void checkExecutable(ShellTool tool, String path, Consumer<ExecutableProblem> rejected) {
            services.background()
                    .execute(() -> services.executables()
                            .check(tool, path)
                            .ifPresent(problem -> services.ui().execute(() -> rejected.accept(problem))));
        }

        @Override
        public Optional<Path> chooseFile(Component parent, String fileName) {
            JFileChooser chooser = new JFileChooser();
            chooser.setAcceptAllFileFilterUsed(false);
            chooser.setFileFilter(new FileFilter() {
                @Override
                public boolean accept(File file) {
                    return file.isDirectory() || file.getName().equalsIgnoreCase(fileName);
                }

                @Override
                public String getDescription() {
                    return fileName;
                }
            });
            return chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION
                    ? Optional.of(chooser.getSelectedFile().toPath())
                    : Optional.empty();
        }

        @Override
        public void write(Map<ConfigPath, Optional<JsonValue>> changes) {
            Map<ConfigPath, Optional<JsonValue>> wanted = Map.copyOf(changes);
            services.background().execute(() -> {
                Map<ConfigPath, String> unusable = unusableExecutables(wanted);
                if (!unusable.isEmpty()) {
                    services.ui().execute(() -> panel.ifPresent(p -> p.rejected(unusable)));
                    return;
                }
                Result<SettingsChange, ConfigError> result;
                try {
                    result = services.settings().change(wanted);
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.ERROR, "설정을 쓰다 예외가 났다", e);
                    result = Result.err(new ConfigError.WriteFailed(e.toString()));
                }
                Result<SettingsChange, ConfigError> done = result;
                services.ui()
                        .execute(() -> panel.ifPresent(p -> done.fold(
                                change -> {
                                    p.saved(change.config(), change.warnings());
                                    return true;
                                },
                                error -> {
                                    p.failed(NoticeText.DEFAULT.of(error));
                                    return false;
                                })));
            });
        }

        @Override
        public void importScheme(Component parent) {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter(Msg.SETTINGS_WINDOW_SCHEME_FILES.text(), "json"));
            if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            Path file = chooser.getSelectedFile().toPath();
            services.background().execute(() -> {
                Result<TerminalScheme, SchemeImportError> result =
                        services.schemes().importScheme(file);
                services.ui()
                        .execute(() -> panel.ifPresent(p -> result.fold(
                                scheme -> {
                                    p.notice(Msg.SETTINGS_WINDOW_SCHEME_IMPORTED.text(scheme.name()));
                                    loadSchemes();
                                    return true;
                                },
                                error -> {
                                    LOG.log(System.Logger.Level.INFO, "구성표를 가져오지 못했다: {0}", error.describe());
                                    p.notice(Msg.SETTINGS_WINDOW_SCHEME_FAILED.text(reason(error)));
                                    return false;
                                })));
            });
        }

        @Override
        public void preview(Optional<String> schemeId) {
            services.preview().accept(schemeId);
        }

        @Override
        public Optional<JsonValue> startValue(ConfigPath key) {
            return Optional.ofNullable(services.startValues().get(key));
        }

        @Override
        public boolean confirmReset(Component parent, String section, int count) {
            return ConfirmDialog.ask(
                    parent,
                    Msg.SETTINGS_WINDOW_RESET_TITLE.text(),
                    Msg.SETTINGS_WINDOW_RESET_CONFIRM.text(section, count),
                    ConfirmDialog.Kind.QUESTION);
        }

        @Override
        public SettingsPanel.Unsaved confirmUnsaved(Component parent, int count) {
            OptionalInt chosen = ConfirmDialog.choose(
                    parent,
                    Msg.SETTINGS_WINDOW_UNSAVED_TITLE.text(),
                    Msg.SETTINGS_WINDOW_UNSAVED_CONFIRM.text(count),
                    ConfirmDialog.Kind.QUESTION,
                    List.of(
                            Msg.SETTINGS_WINDOW_SAVE.text(),
                            Msg.SETTINGS_WINDOW_DISCARD.text(),
                            Msg.SETTINGS_WINDOW_CANCEL.text()));
            return switch (chosen.orElse(-1)) {
                case 0 -> SettingsPanel.Unsaved.SAVE;
                case 1 -> SettingsPanel.Unsaved.DISCARD;
                default -> SettingsPanel.Unsaved.KEEP;
            };
        }

        @Override
        public Optional<Path> chooseFolder(Component parent) {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            return chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION
                    ? Optional.of(chooser.getSelectedFile().toPath())
                    : Optional.empty();
        }
    }
}
