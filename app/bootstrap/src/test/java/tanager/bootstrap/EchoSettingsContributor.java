package tanager.bootstrap;

import java.util.List;
import java.util.Optional;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;

/** 테스트 리소스로 등록한 설정 기여자(#274) — 모듈 하나가 섹션을 더하면 조립이 저절로 찾는지 본다. */
public final class EchoSettingsContributor implements SettingsContributor {
    static final String SECTION = "echo-notifications";
    static final String ALIAS = "echo-beep";

    /** {@code ServiceLoader} 용. */
    public EchoSettingsContributor() {}

    @Override
    public List<SettingsSection> sections() {
        return List.of(new SettingsSection(
                SECTION,
                "settings.section.echo",
                "notify",
                95,
                "bootstrap-test",
                Optional.of("tanager.bootstrap.echo-settings"),
                List.of(new SettingField(
                        ConfigPath.of("echo", "beep"),
                        new FieldType.Bool(),
                        Optional.empty(),
                        "settings.echo.beep",
                        "settings.echo.beep.help",
                        List.of(ALIAS)))));
    }
}
