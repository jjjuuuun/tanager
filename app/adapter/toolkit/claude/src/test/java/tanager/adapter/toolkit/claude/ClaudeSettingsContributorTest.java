package tanager.adapter.toolkit.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.ServiceLoader;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;

/** Claude Code 위치 지정 키(pathKeys, #251)로 설정 창 섹션을 더한다(#274 확장 모델). 섹션의 글자는 이 모듈의 글자 모음에 있다. */
class ClaudeSettingsContributorTest {
    private final List<SettingsSection> sections = new ClaudeSettingsContributor().sections();

    private SettingsSection section() {
        assertThat(sections).hasSize(1);
        return sections.getFirst();
    }

    @Test
    @DisplayName("섹션 하나 toolkit.claude-code 를 도구함(60) 바로 뒤에 더하고 출처는 이 어댑터다")
    void oneSectionAfterToolkit() {
        // when
        SettingsSection section = section();

        // then
        assertThat(section.id()).isEqualTo("toolkit.claude-code");
        assertThat(section.order()).isEqualTo(61);
        assertThat(section.source()).isEqualTo("adapter/toolkit/claude");
        assertThat(section.texts()).contains(ClaudeSettingsContributor.TEXTS);
    }

    @Test
    @DisplayName("항목은 공급자의 pathKeys 와 같은 키이고 키 경로는 toolkit.paths.claude-code.<키> 다")
    void fieldsFromPathKeys() {
        // when
        List<SettingField> fields = section().fields();

        // then
        assertThat(fields)
                .extracting(f -> f.key().keys().get(3))
                .containsExactlyInAnyOrderElementsOf(
                        new ClaudeToolkitProvider().pathKeys().keySet());
        assertThat(fields)
                .allSatisfy(f ->
                        assertThat(f.key().keys().subList(0, 3)).containsExactly("toolkit", "paths", "claude-code"));
        assertThat(fields).allSatisfy(f -> assertThat(f.defaultValue()).isEmpty());
        // 자주 바꾸는 것부터
        assertThat(fields.getFirst().key()).isEqualTo(ConfigPath.of("toolkit", "paths", "claude-code", "userDir"));
    }

    @Test
    @DisplayName("값 모양대로 컨트롤을 고른다 — 경로 하나는 Path, 경로 목록은 TextList(PATH), 폴더 이름은 Text")
    void controlsFromShapes() {
        // when
        List<SettingField> fields = section().fields();

        // then
        assertThat(type(fields, "userDir")).isEqualTo(new FieldType.Path());
        assertThat(type(fields, "extraProjectDirs")).isEqualTo(new FieldType.TextList(FieldType.Item.PATH));
        assertThat(type(fields, "projectDirName")).isEqualTo(new FieldType.Text());
    }

    @Test
    @DisplayName("ServiceLoader 로 등록돼 있다")
    void registered() {
        // when
        List<Class<?>> found = new ArrayList<>();
        for (SettingsContributor contributor : ServiceLoader.load(SettingsContributor.class)) {
            found.add(contributor.getClass());
        }

        // then
        assertThat(found).contains(ClaudeSettingsContributor.class);
    }

    @Test
    @DisplayName("두 언어 글자 모음에 섹션 제목 · 항목 이름 · 설명이 모두 있고 키가 같다")
    void bundlesHaveEveryKey() throws IOException {
        // given
        Properties english = load("settings.properties");
        Properties korean = load("settings_ko.properties");
        SettingsSection section = section();
        List<String> keys = new ArrayList<>(List.of(section.titleKey()));
        for (SettingField field : section.fields()) {
            keys.add(field.labelKey());
            keys.add(field.helpKey());
        }

        // then
        assertThat(english.stringPropertyNames()).containsExactlyInAnyOrderElementsOf(korean.stringPropertyNames());
        assertThat(english.stringPropertyNames()).containsAll(keys);
        ResourceBundle bundle = ResourceBundle.getBundle(
                section.texts().orElseThrow(),
                Locale.KOREAN,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        assertThat(bundle.getString(section.titleKey())).isEqualTo(korean.getProperty(section.titleKey()));
    }

    @Test
    @DisplayName("글자에 개발자 용어(공급자 · provider · 프로파일)가 없다")
    void plainWording() throws IOException {
        // given
        Pattern jargon = Pattern.compile("공급자|\\bprovider|프로파일|\\bprofile", Pattern.CASE_INSENSITIVE);

        // then
        for (String file : List.of("settings.properties", "settings_ko.properties")) {
            Properties bundle = load(file);
            for (String key : bundle.stringPropertyNames()) {
                assertThat(jargon.matcher(bundle.getProperty(key)).find())
                        .as(file + " " + key)
                        .isFalse();
            }
        }
    }

    private static FieldType type(List<SettingField> fields, String name) {
        Optional<SettingField> field =
                fields.stream().filter(f -> f.key().keys().get(3).equals(name)).findFirst();
        return field.orElseThrow().type();
    }

    private static Properties load(String file) throws IOException {
        String path = "/" + ClaudeSettingsContributor.TEXTS.replace('.', '/').replace("/settings", "/") + file;
        try (InputStream in = ClaudeSettingsContributorTest.class.getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            Properties properties = new Properties();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return properties;
        }
    }
}
