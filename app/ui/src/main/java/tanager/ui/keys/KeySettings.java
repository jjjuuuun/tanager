package tanager.ui.keys;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;

/**
 * 설정 창의 키 섹션(#274). 동작 id 표({@link ActionIds})를 아는 화면이 {@code SettingsContributor} 로 더한다 — 동작을 더하면 섹션에도 저절로 나온다.
 * 항목은 prefix 키({@code keys.prefix}) 다음에 동작마다 {@code keys.bindings.<id>}. 기본 키는 키 표가 알므로 항목의 기본값은 비어 있다.
 * 설정 파일 열기({@code settings.openJson})는 화면에서 뺐다(#302) — id 는 남아 JSON 의 재정의는 그대로 듣는다.
 */
public final class KeySettings implements SettingsContributor {
    private static final int ORDER = 50;

    /** {@code ServiceLoader} 용. */
    public KeySettings() {}

    @Override
    public List<SettingsSection> sections() {
        List<SettingField> fields = new ArrayList<>();
        fields.add(new SettingField(
                ConfigPath.of("keys", "prefix"),
                new FieldType.KeyBinding(Keymap.PREFIX_ID),
                Optional.empty(),
                "settings.keys.prefix",
                "settings.keys.prefix.help",
                List.of("prefix", "tmux")));
        for (KeyAction action : ActionIds.all()) {
            if (action instanceof KeyAction.OpenSettingsFile) {
                continue;
            }
            String id = ActionIds.idOf(action);
            fields.add(new SettingField(
                    ConfigPath.of("keys", "bindings", id),
                    new FieldType.KeyBinding(id),
                    Optional.empty(),
                    "settings.keys.action." + id,
                    "settings.keys.action.help",
                    List.of(id)));
        }
        return List.of(
                new SettingsSection("keys", "settings.section.keys", "keys", ORDER, "ui", Optional.empty(), fields));
    }
}
