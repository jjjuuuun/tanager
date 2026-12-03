package tanager.adapter.toolkit.claude;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsContributor;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.ToolkitProvider;

/**
 * 설정 창의 "Claude Code 위치" 섹션(#274, ADR-0006 개정 설정 창 S1 확장 모델). 공급자의 위치 지정 키({@link ToolkitProvider#pathKeys()}, #251)에서
 * 항목을 만든다 — 키를 더하면 섹션에도 저절로 나온다. 모든 환경의 값만 고친다(환경별 값은 JSON 으로). 글자는 이 모듈의 글자 모음 {@link #TEXTS} 에
 * 있다. 파일을 읽거나 쓰지 않는다.
 */
public final class ClaudeSettingsContributor implements SettingsContributor {
    /** 이 섹션의 글자 모음(ResourceBundle 기본 이름). */
    static final String TEXTS = "tanager.adapter.toolkit.claude.i18n.settings";

    // 도구함 섹션(60) 바로 뒤
    private static final int ORDER = 61;
    private static final String SOURCE = "adapter/toolkit/claude";
    // 자주 바꾸는 것부터. 목록에 없는 키는 뒤에 이름순으로
    private static final List<String> FIRST = List.of(
            ClaudePaths.USER_DIR,
            ClaudePaths.PROJECTS_DIR,
            ClaudePaths.USER_CONFIG_FILE,
            ClaudePaths.EXTRA_PROJECT_DIRS,
            ClaudePaths.PROJECT_DIR_NAME,
            ClaudePaths.MANAGED_DIR,
            ClaudePaths.USAGE_FILE,
            ClaudePaths.TEMP_DIR);

    private final ToolkitProvider provider;

    /** {@code ServiceLoader} 용. */
    public ClaudeSettingsContributor() {
        this(new ClaudeToolkitProvider());
    }

    ClaudeSettingsContributor(ToolkitProvider provider) {
        this.provider = provider;
    }

    @Override
    public List<SettingsSection> sections() {
        Map<String, PathSetting.Shape> keys = provider.pathKeys();
        String id = provider.id().value();
        List<SettingField> fields = new ArrayList<>();
        for (String name : ordered(keys)) {
            String label = "settings.toolkit.claude." + name;
            fields.add(new SettingField(
                    ConfigPath.of("toolkit", "paths", id, name),
                    control(keys.get(name)),
                    Optional.empty(),
                    label,
                    label + ".help",
                    List.of("claude", name)));
        }
        return List.of(new SettingsSection(
                "toolkit." + id,
                "settings.section.toolkit.claude",
                "toolkit",
                ORDER,
                SOURCE,
                Optional.of(TEXTS),
                fields));
    }

    private static List<String> ordered(Map<String, PathSetting.Shape> keys) {
        List<String> names = new ArrayList<>();
        for (String name : FIRST) {
            if (keys.containsKey(name)) {
                names.add(name);
            }
        }
        for (String name : new TreeSet<>(keys.keySet())) {
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        return names;
    }

    private static FieldType control(PathSetting.Shape shape) {
        return switch (shape) {
            case PATH -> new FieldType.Path();
            case PATHS -> new FieldType.TextList(FieldType.Item.PATH);
            case NAME -> new FieldType.Text();
        };
    }
}
