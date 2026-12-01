package tanager.ui.keys;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;

/** 설정 창의 키 섹션(#274) — 키 표를 아는 화면이 SettingsContributor 로 더한다. 동작 id 는 SDD §8.2 그대로다. */
class KeySettingsTest {
    private final SettingsSection section = new KeySettings().sections().getFirst();

    @Test
    @DisplayName("섹션 keys 는 셸(40)과 도구함(60) 사이(50)이고 prefix 다음에 화면에 보이는 동작 id 가 표 순서로 온다")
    void everyActionInOrder() {
        // then
        assertThat(section.id()).isEqualTo("keys");
        assertThat(section.order()).isEqualTo(50);
        assertThat(section.fields().getFirst().key()).isEqualTo(ConfigPath.of("keys", "prefix"));
        List<String> ids = section.fields().stream()
                .skip(1)
                .map(f -> f.key().keys().get(2))
                .toList();
        assertThat(ids)
                .containsExactlyElementsOf(ActionIds.all().stream()
                        .map(ActionIds::idOf)
                        .filter(id -> !id.equals("settings.openJson"))
                        .toList());
        assertThat(ids).contains("settings.open", "tab.select10");
    }

    @Test
    @DisplayName("항목은 KeyBinding 이고 기본값이 비어 있다(기본 키는 키 표가 안다)")
    void keyBindingFields() {
        // then
        for (SettingField field : section.fields()) {
            assertThat(field.type()).isInstanceOf(FieldType.KeyBinding.class);
            assertThat(field.defaultValue()).isEmpty();
        }
        assertThat(section.fields().get(1).type()).isEqualTo(new FieldType.KeyBinding("pane.splitRight"));
        assertThat(section.fields().getFirst().type()).isEqualTo(new FieldType.KeyBinding(Keymap.PREFIX_ID));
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
        assertThat(found).contains(KeySettings.class);
    }

    @Test
    @DisplayName("settings.openJson(설정 파일 열기)은 화면에서 뺐지만(#302) 재정의가 깨지지 않게 id 는 남는다 — 키 섹션에는 없다")
    void openJsonHidden() {
        // then
        assertThat(ActionIds.actionOf("settings.openJson")).contains(new KeyAction.OpenSettingsFile());
        assertThat(section.fields())
                .noneMatch(f -> f.key().equals(ConfigPath.of("keys", "bindings", "settings.openJson")));
    }

    @Test
    @DisplayName("settings.openJson(설정 파일 열기)은 기본 키가 없고, settings.open(Ctrl+,)은 설정 창이다")
    void settingsActions() {
        // then
        assertThat(ActionIds.actionOf("settings.openJson")).contains(new KeyAction.OpenSettingsFile());
        assertThat(Keymap.defaults().keyOf(new KeyAction.OpenSettingsFile())).isEmpty();
        assertThat(Keymap.defaults().keyOf(new KeyAction.OpenSettings())).contains("Ctrl+,");
    }
}
