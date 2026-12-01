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
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.ThemeMode;
import tanager.application.port.out.UiLanguage;
import tanager.application.service.CoreSettings;
import tanager.application.service.SettingsCatalog;
import tanager.ui.keys.Key;
import tanager.ui.keys.KeySettings;
import tanager.ui.theme.SoftDarkLaf;

/** 설정 창 S1 의 내용(화면 없이, #274): 왼쪽 목록 · 찾기 · 오른쪽 폼 · 바로 적용 · 되돌리기 · 키 충돌. */
class SettingsPanelTest {
    private static final ConfigPath LANGUAGE = ConfigPath.of("appearance", "language");
    private final List<Map<ConfigPath, Optional<JsonValue>>> writes = new ArrayList<>();
    private final List<String> confirmations = new ArrayList<>();
    private final List<Optional<String>> previews = new ArrayList<>();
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
        public Optional<Path> chooseFolder(Component parent) {
            return Optional.empty();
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
            SettingsCatalog registry =
                    new SettingsCatalog(List.of(new CoreSettings(), new KeySettings(), new TestSettingsContributor()));
            panel = new SettingsPanel(registry, SettingsText.of(Locale.KOREA), host, AppConfig.defaults());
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

    @Test
    @DisplayName("왼쪽 목록은 앱 섹션 여덟 개와 더한 섹션이고, 처음에는 일반이 열린다")
    void listsSections() {
        assertThat(onEdt(panel::listedSections))
                .containsExactly(
                        "general", "appearance", "terminal", "shell", "keys", "toolkit", "history", "status", "notify");
        assertThat(onEdt(panel::selected)).contains("general");
        assertThat(onEdt(panel::footerText)).contains("바로 적용").contains("config.json");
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
    @DisplayName("모양 › 테마를 다크로 고르면 appearance.theme 하나만 바로 쓴다")
    void choosingThemeWritesOneKey() {
        // given
        run(() -> panel.select("appearance"));

        // when
        run(() -> panel.choose("appearance.theme", "DARK"));

        // then
        assertThat(writes)
                .containsExactly(Map.of(ConfigPath.of("appearance", "theme"), Optional.of(new JsonValue.Text("DARK"))));
    }

    @Test
    @DisplayName("일반 › 언어는 시스템 따라가기 · English · 한국어 이고, 고르면 appearance.language 하나만 바로 쓴다(#302)")
    void choosingLanguageWritesOneKey() {
        // given
        run(() -> panel.select("general"));

        // when
        run(() -> panel.choose("appearance.language", "KO"));

        // then
        assertThat(onEdt(() -> panel.shownFields())).startsWith("appearance.language");
        assertThat(onEdt(() -> panel.labelText("appearance.language"))).contains("언어");
        assertThat(onEdt(() -> panel.optionLabels("appearance.language")))
                .containsExactly("시스템 따라가기", "English", "한국어");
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
    @DisplayName("기본값과 다른 항목에 '↺ 변경됨' 이 보이고, 누르면 그 키만 지운다")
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
        assertThat(writes).containsExactly(Map.of(ConfigPath.of("appearance", "theme"), Optional.empty()));
    }

    @Test
    @DisplayName("섹션 '기본값으로 되돌리기' 는 되돌릴 개수를 확인받고 그 섹션의 바뀐 키를 모두 지운다")
    void sectionResetClearsChangedKeys() {
        // given
        run(() -> panel.select("appearance"));
        run(() -> panel.configChanged(appearance(ThemeMode.DARK, AnimationMode.OFF)));

        // when
        run(panel::resetSection);

        // then
        assertThat(confirmations).containsExactly("모양:2");
        assertThat(writes)
                .containsExactly(Map.of(
                        ConfigPath.of("appearance", "animations"), Optional.empty(),
                        ConfigPath.of("appearance", "theme"), Optional.empty()));
    }

    @Test
    @DisplayName("바뀐 것이 없는 섹션은 되돌리기를 묻지도 쓰지도 않는다")
    void sectionResetWithoutChanges() {
        // given
        run(() -> panel.select("terminal"));

        // when
        run(panel::resetSection);

        // then
        assertThat(confirmations).isEmpty();
        assertThat(writes).isEmpty();
    }

    @Test
    @DisplayName("키 칸에 이미 쓰는 키를 누르면 저장하지 않고 그 칸에 충돌을 알린다")
    void conflictingKeyIsNotSaved() {
        // given
        run(() -> panel.select("keys"));

        // when
        run(() -> panel.pressKey(
                "keys.bindings.pane.splitRight",
                new Key(KeyEvent.VK_W, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)));

        // then
        assertThat(writes).isEmpty();
        assertThat(onEdt(() -> panel.warning("keys.bindings.pane.splitRight")))
                .hasValueSatisfying(
                        text -> assertThat(text).contains("Ctrl+Shift+W").contains("창 닫기"));
    }

    @Test
    @DisplayName("비어 있는 키를 누르면 그 동작의 바인딩 하나만 쓴다")
    void freeKeyIsSaved() {
        // given
        run(() -> panel.select("keys"));

        // when
        run(() -> panel.pressKey(
                "keys.bindings.pane.splitRight",
                new Key(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)));

        // then
        assertThat(writes)
                .containsExactly(Map.of(
                        ConfigPath.of("keys", "bindings", "pane.splitRight"),
                        Optional.of(new JsonValue.Text("ctrl shift D"))));
        assertThat(onEdt(() -> panel.warning("keys.bindings.pane.splitRight"))).isEmpty();
    }

    @Test
    @DisplayName("범위 밖 숫자는 쓰지 않고 그 칸에 알린다")
    void outOfRangeNumberIsNotSaved() {
        // given
        run(() -> panel.select("terminal"));

        // when
        run(() -> panel.enter("terminal.size", new JsonValue.Int(99)));

        // then
        assertThat(writes).isEmpty();
        assertThat(onEdt(() -> panel.warning("terminal.size"))).isPresent();
    }

    @Test
    @DisplayName("한글 글자가 없거나 없는 글꼴은 쓰지 않고 그 칸에 알린다")
    void missingFontIsNotSaved() {
        // given
        run(() -> panel.select("terminal"));

        // when
        run(() -> panel.enter("terminal.font", new JsonValue.Text("No Such Font 274")));

        // then
        assertThat(writes).isEmpty();
        assertThat(onEdt(() -> panel.warning("terminal.font"))).isPresent();
    }

    @Test
    @DisplayName("색 구성표 카드에 마우스를 올리면 미리 보고, 고르면 그 테마용 키를 쓴다")
    void schemeCards() {
        // given
        run(() -> panel.select("appearance"));

        // when
        run(() -> panel.hoverScheme("terminal.colorScheme.dark", Optional.of("soft-paper")));
        run(() -> panel.hoverScheme("terminal.colorScheme.dark", Optional.empty()));
        run(() -> panel.choose("terminal.colorScheme.dark", "soft-paper"));

        // then
        assertThat(previews).containsExactly(Optional.of("soft-paper"), Optional.empty());
        assertThat(writes)
                .containsExactly(Map.of(
                        ConfigPath.of("terminal", "colorScheme", "dark"),
                        Optional.of(new JsonValue.Text("soft-paper"))));
    }

    @Test
    @DisplayName("설정 창에는 '설정 파일 열기 (JSON)' 버튼이 없다 — 설정 창에서 전부 바꿀 수 있다(#302)")
    void noJsonButton() {
        // when
        List<String> buttons = onEdt(() -> buttonTexts(panel.component()));

        // then
        assertThat(buttons).isNotEmpty().noneMatch(text -> text.contains("JSON") || text.contains("{ }"));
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
}
