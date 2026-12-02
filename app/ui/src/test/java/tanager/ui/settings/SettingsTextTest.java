package tanager.ui.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.SettingsRegistry;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.ShellTool;
import tanager.application.service.CoreSettings;
import tanager.application.service.SettingsCatalog;
import tanager.ui.keys.KeySettings;

/** 설정 창의 글자(#274): 앱 섹션 · 키 섹션의 모든 글자 키가 두 언어 모음에 있고, 다른 모듈 섹션은 제 모음에서 찾는다. */
class SettingsTextTest {
    private static final String DIR = "/tanager/ui/i18n/";
    private static final SettingsRegistry REGISTRY =
            new SettingsCatalog(List.of(new CoreSettings(List.of(ShellTool.values())), new KeySettings()));

    private static Properties load(String file) throws IOException {
        try (InputStream in = SettingsTextTest.class.getResourceAsStream(DIR + file)) {
            assertThat(in).as(file).isNotNull();
            Properties properties = new Properties();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return properties;
        }
    }

    // 섹션 제목 · 항목 이름 · 설명 · 고를 값 · 단위
    private static List<String> keysOf(SettingsRegistry registry) {
        List<String> keys = new ArrayList<>();
        for (SettingsSection section : registry.sections()) {
            keys.add(section.titleKey());
            for (SettingField field : section.fields()) {
                keys.add(field.labelKey());
                keys.add(field.helpKey());
                switch (field.type()) {
                    case FieldType.Choice(List<FieldType.Option> options) ->
                        options.forEach(o -> keys.add(o.labelKey()));
                    case FieldType.Flags(List<FieldType.Option> options) ->
                        options.forEach(o -> keys.add(o.labelKey()));
                    case FieldType.Int(long min, long max, Optional<String> unit) -> unit.ifPresent(keys::add);
                    case FieldType.Decimal(double min, double max, double step, Optional<String> unit) ->
                        unit.ifPresent(keys::add);
                    default -> {}
                }
            }
        }
        return keys;
    }

    @Test
    @DisplayName("두 언어 모음의 키가 같고, 앱 · 키 섹션의 글자 키가 모두 있다")
    void bundlesHaveEveryKey() throws IOException {
        // given
        Properties english = load("settings.properties");
        Properties korean = load("settings_ko.properties");

        // then
        assertThat(english.stringPropertyNames()).containsExactlyInAnyOrderElementsOf(korean.stringPropertyNames());
        assertThat(english.stringPropertyNames()).containsAll(keysOf(REGISTRY));
    }

    @Test
    @DisplayName("같은 키는 두 언어에서 인자 개수가 같고 MessageFormat 으로 읽힌다")
    void argumentsMatch() throws IOException {
        // given
        Properties english = load("settings.properties");
        Properties korean = load("settings_ko.properties");

        // then
        for (String key : english.stringPropertyNames()) {
            int en = new MessageFormat(english.getProperty(key)).getFormats().length;
            int ko = new MessageFormat(korean.getProperty(key)).getFormats().length;
            assertThat(ko).as(key).isEqualTo(en);
        }
    }

    @Test
    @DisplayName("한국어 화면 언어면 한국어 글자, 다른 언어면 영어 글자다")
    void localeChoosesBundle() {
        // given
        SettingsSection appearance = REGISTRY.sections().get(1);

        // then
        assertThat(SettingsText.of(Locale.KOREA).text(appearance, appearance.titleKey()))
                .isEqualTo("모양");
        assertThat(SettingsText.of(Locale.GERMANY).text(appearance, appearance.titleKey()))
                .isEqualTo("Appearance");
    }

    @Test
    @DisplayName("다른 모듈 섹션은 그 섹션의 글자 모음에서 찾고, 없는 키는 키 글자를 그대로 보인다")
    void contributedBundles() {
        // given
        SettingsSection contributed = new SettingsSection(
                "notify",
                "settings.section.notify",
                "notify",
                90,
                "test",
                Optional.of(TestSettingsContributor.TEXTS),
                List.of(new SettingField(
                        ConfigPath.of("notify", "sound"),
                        new FieldType.Bool(),
                        Optional.empty(),
                        "settings.notify.sound",
                        "settings.notify.sound.help",
                        List.of())));
        SettingsText text = SettingsText.of(Locale.KOREA);

        // then
        assertThat(text.text(contributed, "settings.section.notify")).isEqualTo("알림");
        assertThat(text.text(contributed, "settings.notify.none")).isEqualTo("settings.notify.none");
    }

    @Test
    @DisplayName("설정 찾기 '글꼴' 은 터미널 섹션만 남긴다(실제 한국어 글자로)")
    void searchFontInKorean() {
        // when
        List<SettingsRegistry.SectionMatch> matches = REGISTRY.search("글꼴", SettingsText.of(Locale.KOREA));

        // then
        assertThat(matches).extracting(m -> m.section().id()).containsExactly("terminal");
        assertThat(matches.getFirst().fields().getFirst().field().id()).isEqualTo("terminal.font");
        assertThat(matches.getFirst().fields().getFirst().labelHits()).isNotEmpty();
    }

    @Test
    @DisplayName("별칭 theme 으로 찾으면 모양 섹션의 테마 항목이 걸린다")
    void searchAlias() {
        // when
        List<SettingsRegistry.SectionMatch> matches = REGISTRY.search("theme", SettingsText.of(Locale.KOREA));

        // then
        assertThat(matches).extracting(m -> m.section().id()).contains("appearance");
    }
}
