package tanager.ui.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.Container;
import java.awt.FontMetrics;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tanager.application.port.out.AnimationMode;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.AppearanceConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.TerminalConfig;
import tanager.application.port.out.ThemeMode;
import tanager.application.port.out.UiLanguage;
import tanager.application.service.CoreSettings;
import tanager.application.service.SettingsCatalog;
import tanager.ui.keys.Key;
import tanager.ui.keys.KeySettings;
import tanager.ui.theme.SoftDarkLaf;

/** 설정 창 S1 의 내용(화면 없이, #274): 왼쪽 목록 · 찾기 · 오른쪽 폼 · 저장해야 반영(#310) · 되돌리기 · 키 충돌. */
class SettingsPanelTest {
    private static final ConfigPath LANGUAGE = ConfigPath.of("appearance", "language");
    private static final ConfigPath THEME = ConfigPath.of("appearance", "theme");
    private static final ConfigPath SIZE = ConfigPath.of("terminal", "size");
    private final List<Map<ConfigPath, Optional<JsonValue>>> writes = new ArrayList<>();
    private final List<String> confirmations = new ArrayList<>();
    private final List<Integer> unsavedAsked = new ArrayList<>();
    private final List<Optional<String>> previews = new ArrayList<>();
    private SettingsPanel.Unsaved unsavedAnswer = SettingsPanel.Unsaved.KEEP;
    private int closed;
    private LookAndFeel previous;
    private SettingsPanel panel;

    private final SettingsPanel.Host host = new SettingsPanel.Host() {
        @Override
        public void write(Map<ConfigPath, Optional<JsonValue>> changes) {
            writes.add(changes);
        }

        @Override
        public void importScheme(Component parent) {}

        @Override
        public void preview(Optional<String> schemeId) {
            previews.add(schemeId);
        }

        @Override
        public boolean confirmReset(Component parent, String section, int count) {
            confirmations.add(section + ":" + count);
            return true;
        }

        @Override
        public SettingsPanel.Unsaved confirmUnsaved(Component parent, int count) {
            unsavedAsked.add(count);
            return unsavedAnswer;
        }

        @Override
        public Optional<Path> chooseFolder(Component parent) {
            return Optional.empty();
        }

        @Override
        public Optional<Path> chooseFile(Component parent, String fileName) {
            return Optional.empty();
        }

        // D:\\ok\\ 아래만 있는 파일이다. 결과는 바로 온다
        @Override
        public void checkExecutable(ShellTool tool, String path, Consumer<ExecutableProblem> rejected) {
            if (!path.startsWith("D:\\ok\\")) {
                rejected.accept(ExecutableProblem.NOT_FOUND);
            }
        }

        // 시스템 언어로 시작했다
        @Override
        public Optional<JsonValue> startValue(ConfigPath key) {
            return key.equals(LANGUAGE) ? Optional.of(new JsonValue.Text("SYSTEM")) : Optional.empty();
        }
    };

    private static <T> T onEdt(Callable<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(action.call());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return result.get();
    }

    private static void run(Runnable action) {
        onEdt(() -> {
            action.run();
            return null;
        });
    }

    private static AppConfig language(UiLanguage language) {
        AppConfig base = AppConfig.defaults();
        return new AppConfig(
                base.defaultProfile(),
                base.profiles(),
                base.openPlacement(),
                new AppearanceConfig(ThemeMode.SYSTEM, AnimationMode.AUTO, language),
                base.terminal(),
                base.history(),
                base.monitor(),
                base.keys(),
                base.toolkit());
    }

    private static AppConfig appearance(ThemeMode theme, AnimationMode animations) {
        AppConfig base = AppConfig.defaults();
        return new AppConfig(
                base.defaultProfile(),
                base.profiles(),
                base.openPlacement(),
                new AppearanceConfig(theme, animations),
                base.terminal(),
                base.history(),
                base.monitor(),
                base.keys(),
                base.toolkit());
    }

    @BeforeEach
    void setUp() {
        run(() -> {
            previous = UIManager.getLookAndFeel();
            try {
                UIManager.setLookAndFeel(new SoftDarkLaf());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            SettingsCatalog registry = new SettingsCatalog(List.of(
                    new CoreSettings(List.of(ShellTool.values())), new KeySettings(), new TestSettingsContributor()));
            panel = new SettingsPanel(registry, SettingsText.of(Locale.KOREA), host, AppConfig.defaults());
            panel.onClose(() -> closed++);
        });
    }

    @AfterEach
    void tearDown() {
        run(() -> {
            try {
                UIManager.setLookAndFeel(previous);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static AppConfig terminalSize(int size) {
        AppConfig base = AppConfig.defaults();
        return new AppConfig(
                base.defaultProfile(),
                base.profiles(),
                base.openPlacement(),
                base.appearance(),
                new TerminalConfig(
                        base.terminal().font(),
                        size,
                        base.terminal().lineHeight(),
                        base.terminal().scrollback(),
                        base.terminal().colorScheme(),
                        base.terminal().copyOnSelect()),
                base.history(),
                base.monitor(),
                base.keys(),
                base.toolkit());
    }

    @Test
    @DisplayName("왼쪽 목록은 앱 섹션 여덟 개와 더한 섹션이고, 처음에는 일반이 열린다 — 변경이 없으면 아래 줄 문구가 없고 저장 · 적용은 꺼져 있다")
    void listsSections() {
        assertThat(onEdt(panel::listedSections))
                .containsExactly(
                        "general", "appearance", "terminal", "shell", "keys", "toolkit", "history", "status", "notify");
        assertThat(onEdt(panel::selected)).contains("general");
        assertThat(onEdt(panel::footerText)).isEmpty();
        assertThat(onEdt(panel::canSave)).isFalse();
        assertThat(onEdt(panel::canApply)).isFalse();
    }

    @Test
    @DisplayName("설정 찾기 '글꼴' 은 터미널 섹션만 남기고 걸린 글자에 밑줄을 긋는다")
    void searchFiltersAndHighlights() {
        // when
        run(() -> panel.search("글꼴"));

        // then
        assertThat(onEdt(panel::listedSections)).containsExactly("terminal");
        assertThat(onEdt(panel::selected)).contains("terminal");
        assertThat(onEdt(panel::shownFields)).containsExactly("terminal.font");
        assertThat(onEdt(() -> panel.labelText("terminal.font"))).contains("<u>글꼴</u>");
    }

    @Test
    @DisplayName("더한 섹션(테스트 기여자)도 목록과 찾기에 나온다")
    void contributedSectionIsSearchable() {
        // when
        run(() -> panel.search("소리"));

        // then
        assertThat(onEdt(panel::listedSections)).containsExactly("notify");
        assertThat(onEdt(panel::shownFields)).containsExactly("notify.sound");
    }

    @Test
    @DisplayName("모양 › 테마를 다크로 고르면 쓰지 않고 창 안 값만 바뀐다 — 그 행에 점, 아래에 '저장하지 않은 변경 1개'(#310)")
    void choosingThemeOnlyChangesTheWindow() {
        // given
        run(() -> panel.select("appearance"));

        // when
        run(() -> panel.choose("appearance.theme", "DARK"));

        // then
        assertThat(writes).isEmpty();
        assertThat(onEdt(() -> panel.shownValue("appearance.theme"))).contains(new JsonValue.Text("DARK"));
        assertThat(onEdt(() -> panel.unsavedMark("appearance.theme"))).isTrue();
        assertThat(onEdt(() -> panel.unsavedMark("appearance.animations"))).isFalse();
        assertThat(onEdt(panel::footerText)).isEqualTo("저장하지 않은 변경 1개");
        assertThat(onEdt(panel::canSave)).isTrue();
        assertThat(onEdt(panel::canApply)).isTrue();
    }

    @Test
    @DisplayName("테마 · 글꼴 크기를 바꾸고 [적용] 을 누르면 두 키를 한 번에 쓰고 창은 열려 있다 — 끝나면 '✓ 저장됨' 이 잠깐 보인다(#310)")
    void applyWritesAllChangesAtOnce() {
        // given
        run(() -> panel.select("appearance"));
        run(() -> panel.choose("appearance.theme", "DARK"));
        run(() -> panel.select("terminal"));
        run(() -> panel.enter("terminal.size", new JsonValue.Int(16)));
        assertThat(onEdt(panel::footerText)).isEqualTo("저장하지 않은 변경 2개");

        // when
        run(panel::apply);

        // then 한 번에 쓴다
        assertThat(writes)
                .containsExactly(Map.of(
                        THEME, Optional.of(new JsonValue.Text("DARK")),
                        SIZE, Optional.of(new JsonValue.Int(16))));
        assertThat(onEdt(panel::canSave)).isFalse();

        // when 쓴 뒤 다시 읽은 설정이 돌아왔다
        run(() -> panel.saved(terminalSize(16), List.of()));

        // then
        assertThat(closed).isZero();
        assertThat(onEdt(panel::pendingCount)).isZero();
        assertThat(onEdt(panel::footerText)).isEqualTo("✓ 저장됨");
        assertThat(onEdt(() -> panel.unsavedMark("terminal.size"))).isFalse();
        assertThat(onEdt(panel::canSave)).isFalse();
        assertThat(onEdt(panel::savedFlashMillis)).isEqualTo(2000);

        // when 2초가 지났다
        run(panel::endSavedFlash);

        // then
        assertThat(onEdt(panel::footerText)).isEmpty();
    }

    @Test
    @DisplayName("[저장] 은 쓰기가 끝나야 창을 닫는다(#310)")
    void saveClosesAfterWriting() {
        // given
        run(() -> panel.select("appearance"));
        run(() -> panel.choose("appearance.theme", "DARK"));

        // when
        run(panel::save);

        // then
        assertThat(writes).containsExactly(Map.of(THEME, Optional.of(new JsonValue.Text("DARK"))));
        assertThat(closed).isZero();

        // when
        run(() -> panel.saved(appearance(ThemeMode.DARK, AnimationMode.AUTO), List.of()));

        // then
        assertThat(closed).isOne();
    }

    @Test
    @DisplayName("쓰지 못하면 경고를 계속 보이고 변경을 남긴 채 창도 닫지 않는다(#310)")
    void failedSaveKeepsChanges() {
        // given
        run(() -> panel.select("appearance"));
        run(() -> panel.choose("appearance.theme", "DARK"));
        run(panel::save);

        // when
        run(() -> panel.failed("디스크가 꽉 찼다"));

        // then
        assertThat(closed).isZero();
        assertThat(onEdt(panel::pendingCount)).isOne();
        assertThat(onEdt(panel::footerText)).contains("저장하지 못했습니다").contains("디스크가 꽉 찼다");
        assertThat(onEdt(panel::canSave)).isTrue();
        assertThat(onEdt(() -> panel.shownValue("appearance.theme"))).contains(new JsonValue.Text("DARK"));
    }

    @Test
    @DisplayName("일반 › 언어는 시스템 · English · 한국어 이고, 고르면 저장할 때 appearance.language 하나만 쓴다(#302)")
    void choosingLanguageWritesOneKey() {
        // given
        run(() -> panel.select("general"));

        // when
        run(() -> panel.choose("appearance.language", "KO"));
        run(panel::apply);

        // then
        assertThat(onEdt(() -> panel.shownFields())).startsWith("appearance.language");
        assertThat(onEdt(() -> panel.labelText("appearance.language"))).contains("언어");
        assertThat(onEdt(() -> panel.optionLabels("appearance.language"))).containsExactly("시스템", "English", "한국어");
        assertThat(writes).containsExactly(Map.of(LANGUAGE, Optional.of(new JsonValue.Text("KO"))));
    }

    @Test
    @DisplayName("시작한 언어와 다른 언어가 설정되면 언어 행 아래에 '다시 시작하면 적용됩니다' 가 보이고, 되돌리면 사라진다(#302)")
    void languageNeedsRestart() {
        // given
        run(() -> panel.select("general"));
        assertThat(onEdt(() -> panel.restartNotice("appearance.language"))).isEmpty();

        // when
        run(() -> panel.configChanged(language(UiLanguage.KO)));

        // then
        assertThat(onEdt(() -> panel.restartNotice("appearance.language"))).contains("다시 시작하면 적용됩니다");
        assertThat(onEdt(() -> panel.restartNotice("openPlacement"))).isEmpty();

        // when 시작한 값으로 돌아오면
        run(() -> panel.configChanged(language(UiLanguage.SYSTEM)));

        // then
        assertThat(onEdt(() -> panel.restartNotice("appearance.language"))).isEmpty();
    }

    @Test
    @DisplayName("언어를 골라도 저장하기 전에는 '다시 시작하면 적용됩니다' 가 없고, 저장한 뒤에 보인다(#310)")
    void restartNoticeAfterSave() {
        // given
        run(() -> panel.select("general"));

        // when
        run(() -> panel.choose("appearance.language", "KO"));

        // then
        assertThat(onEdt(() -> panel.restartNotice("appearance.language"))).isEmpty();

        // when
        run(panel::apply);
        run(() -> panel.saved(language(UiLanguage.KO), List.of()));

        // then
        assertThat(onEdt(() -> panel.restartNotice("appearance.language"))).contains("다시 시작하면 적용됩니다");
    }

    @Test
    @DisplayName("기본값과 다른 항목에 '↺ 변경됨' 이 보이고, 누르면 창 안 값만 기본값으로 — 저장할 때 그 키만 지운다")
    void changedMarkResetsOneField() {
        // given
        run(() -> panel.select("appearance"));
        run(() -> panel.configChanged(appearance(ThemeMode.DARK, AnimationMode.AUTO)));

        // when
        boolean marked = onEdt(() -> panel.changedMark("appearance.theme"));
        boolean other = onEdt(() -> panel.changedMark("appearance.animations"));
        run(() -> panel.resetField("appearance.theme"));

        // then
        assertThat(marked).isTrue();
        assertThat(other).isFalse();
        assertThat(writes).isEmpty();
        assertThat(onEdt(() -> panel.shownValue("appearance.theme"))).contains(new JsonValue.Text("SYSTEM"));
        assertThat(onEdt(() -> panel.changedMark("appearance.theme"))).isFalse();
        assertThat(onEdt(() -> panel.unsavedMark("appearance.theme"))).isTrue();

        // when
        run(panel::apply);

        // then
        assertThat(writes).containsExactly(Map.of(THEME, Optional.empty()));
    }

    @Test
    @DisplayName("섹션 '기본값으로 되돌리기' 는 되돌릴 개수를 확인받고 창 안 값만 되돌린다 — 저장할 때 바뀐 키를 모두 지운다")
    void sectionResetClearsChangedKeys() {
        // given
        run(() -> panel.select("appearance"));
        run(() -> panel.configChanged(appearance(ThemeMode.DARK, AnimationMode.OFF)));

        // when
        run(panel::resetSection);

        // then
        assertThat(confirmations).containsExactly("모양:2");
        assertThat(writes).isEmpty();
        assertThat(onEdt(panel::pendingCount)).isEqualTo(2);

        // when
        run(panel::apply);

        // then
        assertThat(writes)
                .containsExactly(Map.of(
                        ConfigPath.of("appearance", "animations"), Optional.empty(),
                        ConfigPath.of("appearance", "theme"), Optional.empty()));
    }

    @Test
    @DisplayName("바뀐 것이 없는 섹션은 되돌리기를 묻지도 바꾸지도 않는다")
    void sectionResetWithoutChanges() {
        // given
        run(() -> panel.select("terminal"));

        // when
        run(panel::resetSection);

        // then
        assertThat(confirmations).isEmpty();
        assertThat(onEdt(panel::pendingCount)).isZero();
    }

    @Test
    @DisplayName("키 칸에 이미 쓰는 키를 누르면 받지 않고 그 칸에 충돌을 알린다")
    void conflictingKeyIsNotSaved() {
        // given
        run(() -> panel.select("keys"));

        // when
        run(() -> panel.pressKey(
                "keys.bindings.pane.splitRight",
                new Key(KeyEvent.VK_W, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)));

        // then
        assertThat(onEdt(panel::pendingCount)).isZero();
        assertThat(onEdt(() -> panel.warning("keys.bindings.pane.splitRight")))
                .hasValueSatisfying(
                        text -> assertThat(text).contains("Ctrl+Shift+W").contains("창 닫기"));
    }

    @Test
    @DisplayName("셸 · Claude Code 가 쓰는 키는 받아 두고 그 칸에 알린다(#329)")
    void shellKeyIsAcceptedWithWarning() {
        // given
        run(() -> panel.select("keys"));

        // when
        run(() -> panel.pressKey("keys.prefix", new Key(KeyEvent.VK_B, InputEvent.CTRL_DOWN_MASK)));

        // then
        assertThat(onEdt(panel::pendingCount)).isEqualTo(1);
        assertThat(onEdt(() -> panel.warning("keys.prefix")))
                .hasValueSatisfying(text -> assertThat(text).contains("Ctrl+B").contains("Claude Code"));
    }

    @Test
    @DisplayName("비어 있는 키를 누르면 저장할 때 그 동작의 바인딩 하나만 쓴다")
    void freeKeyIsSaved() {
        // given
        run(() -> panel.select("keys"));

        // when
        run(() -> panel.pressKey(
                "keys.bindings.pane.splitRight",
                new Key(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)));
        run(panel::apply);

        // then
        assertThat(writes)
                .containsExactly(Map.of(
                        ConfigPath.of("keys", "bindings", "pane.splitRight"),
                        Optional.of(new JsonValue.Text("ctrl shift D"))));
        assertThat(onEdt(() -> panel.warning("keys.bindings.pane.splitRight"))).isEmpty();
    }

    @Test
    @DisplayName("저장하지 않은 바인딩과도 충돌을 검사한다(#310)")
    void unsavedBindingTakesTheKey() {
        // given
        run(() -> panel.select("keys"));
        Key key = new Key(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
        run(() -> panel.pressKey("keys.bindings.pane.splitRight", key));

        // when
        run(() -> panel.pressKey("keys.bindings.pane.splitDown", key));

        // then
        assertThat(onEdt(panel::pendingCount)).isOne();
        assertThat(onEdt(() -> panel.warning("keys.bindings.pane.splitDown"))).isPresent();
    }

    @Test
    @DisplayName("범위 밖 숫자는 받지 않고 그 칸에 알린다 — 그런 칸이 있으면 다른 변경이 있어도 저장 · 적용이 꺼진다(#310)")
    void outOfRangeNumberBlocksSaving() {
        // given
        run(() -> panel.select("terminal"));
        run(() -> panel.enter("terminal.scrollback", new JsonValue.Int(20000)));

        // when
        run(() -> panel.enter("terminal.size", new JsonValue.Int(99)));

        // then
        assertThat(onEdt(() -> panel.warning("terminal.size"))).isPresent();
        assertThat(onEdt(panel::pendingCount)).isOne();
        assertThat(onEdt(panel::canSave)).isFalse();
        assertThat(onEdt(panel::canApply)).isFalse();
        assertThat(onEdt(panel::footerText)).contains("쓸 수 없는 값");

        // when 저장을 눌러도
        run(panel::save);

        // then
        assertThat(writes).isEmpty();

        // when 고치면
        run(() -> panel.enter("terminal.size", new JsonValue.Int(15)));

        // then
        assertThat(onEdt(() -> panel.warning("terminal.size"))).isEmpty();
        assertThat(onEdt(panel::canSave)).isTrue();
    }

    @Test
    @DisplayName("한글 글자가 없거나 없는 글꼴은 받지 않고 그 칸에 알린다")
    void missingFontIsNotSaved() {
        // given
        run(() -> panel.select("terminal"));

        // when
        run(() -> panel.enter("terminal.font", new JsonValue.Text("No Such Font 274")));

        // then
        assertThat(onEdt(panel::pendingCount)).isZero();
        assertThat(onEdt(() -> panel.warning("terminal.font"))).isPresent();
        assertThat(onEdt(panel::canSave)).isFalse();
    }

    @Test
    @DisplayName("색 구성표 카드에 마우스를 올리면 미리 보고, 고르면 저장할 때 그 테마용 키를 쓴다")
    void schemeCards() {
        // given
        run(() -> panel.select("appearance"));

        // when
        run(() -> panel.hoverScheme("terminal.colorScheme.dark", Optional.of("soft-paper")));
        run(() -> panel.hoverScheme("terminal.colorScheme.dark", Optional.empty()));
        run(() -> panel.choose("terminal.colorScheme.dark", "soft-paper"));
        run(panel::apply);

        // then
        assertThat(previews).containsExactly(Optional.of("soft-paper"), Optional.empty());
        assertThat(writes)
                .containsExactly(Map.of(
                        ConfigPath.of("terminal", "colorScheme", "dark"),
                        Optional.of(new JsonValue.Text("soft-paper"))));
    }

    @Test
    @DisplayName("설정 창 아래 버튼은 저장 · 취소 · 적용이고 '설정 파일 열기 (JSON)' · '바로 적용' 문구는 없다(#302 · #310)")
    void footerButtons() {
        // when
        List<String> buttons = onEdt(() -> buttonTexts(panel.component()));

        // then
        assertThat(buttons).noneMatch(text -> text.contains("JSON") || text.contains("{ }"));
        assertThat(buttons).containsSubsequence("저장", "취소", "적용");
        assertThat(onEdt(() -> labelTexts(panel.component()))).noneMatch(text -> text.contains("바로 적용"));
    }

    @Test
    @DisplayName("변경이 없으면 닫기는 묻지 않고 닫는다")
    void closeWithoutChanges() {
        // when
        run(panel::cancel);

        // then
        assertThat(unsavedAsked).isEmpty();
        assertThat(closed).isOne();
    }

    @Test
    @DisplayName("저장하지 않은 변경이 있으면 닫기 전에 묻는다 — 취소면 그대로, 버리기면 저장한 값으로 돌아가 닫힌다(#310)")
    void closeWithChangesAsks() {
        // given
        run(() -> panel.select("appearance"));
        run(() -> panel.choose("appearance.theme", "DARK"));

        // when 취소
        unsavedAnswer = SettingsPanel.Unsaved.KEEP;
        run(panel::cancel);

        // then
        assertThat(unsavedAsked).containsExactly(1);
        assertThat(closed).isZero();
        assertThat(onEdt(panel::pendingCount)).isOne();

        // when 버리기
        unsavedAnswer = SettingsPanel.Unsaved.DISCARD;
        run(panel::cancel);

        // then
        assertThat(closed).isOne();
        assertThat(writes).isEmpty();
        assertThat(onEdt(panel::pendingCount)).isZero();
        assertThat(onEdt(() -> panel.shownValue("appearance.theme"))).contains(new JsonValue.Text("SYSTEM"));
    }

    @Test
    @DisplayName("닫을 때 묻는 창에서 저장을 고르면 쓰고, 쓰기가 끝나면 닫힌다(#310)")
    void closeWithChangesSaves() {
        // given
        run(() -> panel.select("appearance"));
        run(() -> panel.choose("appearance.theme", "DARK"));
        unsavedAnswer = SettingsPanel.Unsaved.SAVE;

        // when
        run(panel::cancel);
        run(() -> panel.saved(appearance(ThemeMode.DARK, AnimationMode.AUTO), List.of()));

        // then
        assertThat(writes).containsExactly(Map.of(THEME, Optional.of(new JsonValue.Text("DARK"))));
        assertThat(closed).isOne();
    }

    @Test
    @DisplayName("JSON 을 고쳐 설정이 바뀌면 열린 폼의 값도 따라간다")
    void followsExternalChanges() {
        // given
        run(() -> panel.select("appearance"));

        // when
        run(() -> panel.configChanged(appearance(ThemeMode.LIGHT, AnimationMode.AUTO)));

        // then
        assertThat(onEdt(() -> panel.shownValue("appearance.theme"))).contains(new JsonValue.Text("LIGHT"));
    }

    @Test
    @DisplayName("밖에서 설정이 바뀌어도 저장하지 않은 변경이 있는 행은 사용자 값을 유지하고, 없는 행은 새 값을 보인다(#310)")
    void externalChangeKeepsUnsavedRows() {
        // given 테마만 다크로 바꿨다
        run(() -> panel.select("appearance"));
        run(() -> panel.choose("appearance.theme", "DARK"));

        // when 밖에서 테마 라이트 · 애니메이션 끔
        run(() -> panel.configChanged(appearance(ThemeMode.LIGHT, AnimationMode.OFF)));

        // then
        assertThat(onEdt(() -> panel.shownValue("appearance.theme"))).contains(new JsonValue.Text("DARK"));
        assertThat(onEdt(() -> panel.shownValue("appearance.animations"))).contains(new JsonValue.Text("OFF"));
        assertThat(onEdt(panel::pendingCount)).isOne();

        // when 저장하면 사용자 값으로 덮어쓴다
        run(panel::apply);

        // then
        assertThat(writes).containsExactly(Map.of(THEME, Optional.of(new JsonValue.Text("DARK"))));
    }

    private static List<String> labelTexts(Component component) {
        List<String> texts = new ArrayList<>();
        if (component instanceof JLabel label && label.isVisible()) {
            texts.add(String.valueOf(label.getText()));
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                texts.addAll(labelTexts(child));
            }
        }
        return texts;
    }

    private static List<String> buttonTexts(Component component) {
        List<String> texts = new ArrayList<>();
        if (component instanceof AbstractButton button) {
            texts.add(String.valueOf(button.getText()));
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                texts.addAll(buttonTexts(child));
            }
        }
        return texts;
    }

    // 화면 없이 validate() 가 돌지 않으므로 위에서부터 레이아웃을 직접 돌린다. 줄 높이가 폭을 따르므로 두 번
    private static void layOut(Component component) {
        for (int pass = 0; pass < 3; pass++) {
            layOutOnce(component);
        }
    }

    private static void layOutOnce(Component component) {
        if (component instanceof Container container) {
            container.invalidate();
            container.doLayout();
            for (Component child : container.getComponents()) {
                layOutOnce(child);
            }
        }
    }

    private static Rectangle in(JComponent row, Component part) {
        return SwingUtilities.convertRectangle(part.getParent(), part.getBounds(), row);
    }

    private static int longestWord(JLabel label, String text) {
        FontMetrics metrics = label.getFontMetrics(label.getFont());
        int longest = 0;
        for (String word : text.split("\\s+")) {
            longest = Math.max(longest, metrics.stringWidth(word));
        }
        return longest;
    }

    @ParameterizedTest(name = "{0} · 창 폭 {1}")
    @CsvSource({"ko, 720", "ko, 900", "en, 720", "en, 900"})
    @DisplayName("모든 섹션의 이름표는 가장 긴 낱말보다 넓고, 잘리지 않으며, 값 칸과 겹치지 않는다 — 값 칸(구성표 카드)은 줄 안에 다 들어간다(#296)")
    void labelsKeepTheirWidth(String language, int width) {
        // given
        SettingsPanel shown = onEdt(() -> {
            SettingsCatalog registry =
                    new SettingsCatalog(List.of(new CoreSettings(), new KeySettings(), new TestSettingsContributor()));
            SettingsPanel made = new SettingsPanel(
                    registry, SettingsText.of(Locale.forLanguageTag(language)), host, AppConfig.defaults());
            made.component().setSize(width, 640);
            return made;
        });
        List<String> problems = new ArrayList<>();

        for (String section : onEdt(shown::listedSections)) {
            run(() -> {
                // when
                shown.select(section);
                layOut(shown.component());

                // then
                for (FieldRow row : shown.shownRows()) {
                    JComponent panel = (JComponent) row.component();
                    JLabel label = row.label();
                    String name = section + "/" + row.field().id() + " '" + row.plainLabel() + "'";
                    Rectangle text = in(panel, label);
                    Rectangle editor = in(panel, row.editor().component());
                    if (label.getWidth() < longestWord(label, row.plainLabel())) {
                        problems.add(name + ": 이름표 폭 " + label.getWidth() + " < 가장 긴 낱말");
                    }
                    if (label.getPreferredSize().width > label.getWidth()) {
                        problems.add(name + ": 이름표가 잘린다 " + label.getPreferredSize().width + " > " + label.getWidth());
                    }
                    // 안내 문구(#306): 칸 폭 안에서 낱말 사이로만 줄을 바꾼다 — 전에는 1.3 배로 그려져 칸 오른쪽 끝을 넘었다
                    JLabel help = row.help();
                    if (help.isVisible() && help.getWidth() > 0 && help.getPreferredSize().width > help.getWidth()) {
                        problems.add(name + ": 안내 문구가 잘린다 " + help.getPreferredSize().width + " > " + help.getWidth());
                    }
                    if (text.intersects(editor)) {
                        problems.add(name + ": 이름표 " + text + " 가 값 칸 " + editor + " 과 겹친다");
                    }
                    if (editor.x < 0
                            || editor.x + editor.width > panel.getWidth()
                            || editor.y + editor.height > panel.getHeight()) {
                        problems.add(name + ": 값 칸 " + editor + " 이 줄 " + panel.getSize() + " 밖으로 나간다");
                    }
                    JComponent control = row.editor().component();
                    for (Component part : control.getComponents()) {
                        Rectangle r = part.getBounds();
                        if (r.x < 0 || r.x + r.width > control.getWidth() || r.y + r.height > control.getHeight()) {
                            problems.add(name + ": 값 칸 안의 " + part.getClass().getSimpleName() + " " + r + " 이 잘린다(값 칸 "
                                    + control.getSize() + ")");
                        }
                    }
                }
            });
        }

        assertThat(problems).isEmpty();
    }

    // ---- 셸 실행 파일(#328) ----

    private static final String CMD_KEY = "shells.executables.cmd";
    private static final String AUTO_CMD = "C:\\Windows\\System32\\cmd.exe";

    private void showShells(Optional<String> chosen) {
        Optional<String> automatic = Optional.of(AUTO_CMD);
        run(() -> {
            panel.select("shell");
            panel.executablesChanged(List.of(new ShellExecutable(
                    ShellTool.CMD, chosen.or(() -> automatic), automatic, Optional.empty(), Optional.empty())));
        });
    }

    private void typeCmd(String path) {
        run(() -> {
            panel.executable(CMD_KEY).type(path);
            panel.executable(CMD_KEY).commit();
        });
    }

    @Test
    @DisplayName("셸 실행 파일 칸은 자동으로 찾은 경로와 ✓ 를 보이고, 그대로 두면 저장할 변경이 없다")
    void showsConnectedExecutable() {
        // when
        showShells(Optional.empty());
        typeCmd(AUTO_CMD);

        // then
        assertThat(onEdt(() -> panel.executable(CMD_KEY).text())).isEqualTo(AUTO_CMD);
        assertThat(onEdt(() -> panel.executable(CMD_KEY).markText())).isEqualTo("✓");
        assertThat(onEdt(() -> panel.changedMark(CMD_KEY))).isFalse();
        assertThat(onEdt(panel::pendingCount)).isZero();
    }

    @Test
    @DisplayName("경로를 적고 저장하면 그 키만 쓴다 — 저장 전에는 ✓ 가 없고 ↺ 가 보이며, '경로로 복사' 의 큰따옴표는 뗀다")
    void writesChosenExecutable() {
        // given
        showShells(Optional.empty());

        // when
        typeCmd("\"D:\\ok\\cmd.exe\"");

        // then
        assertThat(onEdt(() -> panel.executable(CMD_KEY).markText())).isEmpty();
        assertThat(onEdt(() -> panel.changedMark(CMD_KEY))).isTrue();
        run(panel::apply);
        assertThat(writes)
                .containsExactly(
                        Map.of(ShellTool.CMD.configPath(), Optional.of(new JsonValue.Text("D:\\ok\\cmd.exe"))));
    }

    @Test
    @DisplayName("없는 파일을 적으면 칸에 경고가 나오고 저장할 수 없다. ↺ 로 자동 경로로 돌아간다")
    void rejectsMissingExecutable() {
        // given
        showShells(Optional.empty());

        // when
        typeCmd("E:\\old\\cmd.exe");

        // then
        assertThat(onEdt(() -> panel.warning(CMD_KEY))).isPresent();
        assertThat(onEdt(panel::canSave)).isFalse();
        run(() -> panel.resetField(CMD_KEY));
        assertThat(onEdt(() -> panel.executable(CMD_KEY).text())).isEqualTo(AUTO_CMD);
        assertThat(onEdt(() -> panel.warning(CMD_KEY))).isEmpty();
        assertThat(onEdt(panel::pendingCount)).isZero();
    }

    @Test
    @DisplayName("저장 직전 검사에 걸리면 쓰지 않았다고 알리고 변경을 남기며 창을 닫지 않는다")
    void rejectedAtWriteKeepsTheWindow() {
        // given
        showShells(Optional.empty());
        typeCmd("D:\\ok\\cmd.exe");
        run(panel::save);

        // when
        run(() -> panel.rejected(Map.of(ShellTool.CMD.configPath(), "파일이 없습니다")));

        // then
        assertThat(closed).isZero();
        assertThat(onEdt(panel::pendingCount)).isEqualTo(1);
        assertThat(onEdt(() -> panel.warning(CMD_KEY))).contains("파일이 없습니다");
        assertThat(onEdt(panel::canSave)).isFalse();
    }
}
