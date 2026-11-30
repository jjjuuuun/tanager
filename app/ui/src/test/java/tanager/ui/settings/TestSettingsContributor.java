package tanager.ui.settings;

import java.util.List;
import java.util.Optional;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;

/** 다른 모듈이 섹션을 더하는 길을 보이는 테스트용 기여자(#274 확장 증명). 글자는 테스트 리소스의 제 모음에 있다. */
final class TestSettingsContributor implements SettingsContributor {
    static final String TEXTS = "tanager.ui.settings.testsettings";

    @Override
    public List<SettingsSection> sections() {
        return List.of(new SettingsSection(
                "notify",
                "settings.section.notify",
                "notify",
                90,
                "test",
                Optional.of(TEXTS),
                List.of(new SettingField(
                        ConfigPath.of("notify", "sound"),
                        new FieldType.Bool(),
                        Optional.empty(),
                        "settings.notify.sound",
                        "settings.notify.sound.help",
                        List.of("beep")))));
    }
}
