package tanager.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.domain.session.ProfileId;
import tanager.domain.toolkit.ProviderId;

/** 설정 창 항목의 지금 값 — 키 경로를 읽은 설정(AppConfig)의 값으로 바꾼다(#274). 바뀐 항목 · 되돌리기의 기준이다. */
class SettingsValuesTest {
    private static final ProfileId UBUNTU = new ProfileId("wsl:Ubuntu-24.04");

    private static AppConfig config(
            AppearanceConfig appearance, TerminalConfig terminal, MonitorConfig monitor, KeyConfig keys) {
        AppConfig base = AppConfig.defaults();
        return new AppConfig(
                Optional.of(UBUNTU),
                Map.of(UBUNTU, new ProfileSettings(Optional.of("~/work"))),
                OpenPlacement.NEW_TAB,
                appearance,
                terminal,
                base.history(),
                monitor,
                keys,
                new ToolkitConfig(
                        List.of("claude-code"),
                        false,
                        Map.of(
                                new ProviderId("claude-code"),
                                new ProviderPaths(
                                        Map.of(
                                                "userDir",
                                                new PathSetting.Single("D:\\cfg"),
                                                "extraProjectDirs",
                                                new PathSetting.Multiple(List.of("/a", "/b"))),
                                        Map.of())),
                        true,
                        false));
    }

    private static final AppConfig CHANGED = config(
            new AppearanceConfig(ThemeMode.DARK, AnimationMode.OFF, UiLanguage.KO),
            new TerminalConfig(
                    "Consolas", 16, 1.5, 500, new TerminalConfig.ColorSchemes("soft-paper", "soft-paper"), false),
            new MonitorConfig(false, 3, EnumSet.of(MonitorItem.CPU, MonitorItem.WSL), 0.5, 5, 0.6, 0.7),
            new KeyConfig(Optional.of("ctrl B"), Map.of("pane.splitRight", "ctrl shift D")));

    private static Optional<JsonValue> value(String... keys) {
        return SettingsValues.valueOf(CHANGED, new ConfigPath(List.of(keys)));
    }

    private static JsonValue.Text text(String value) {
        return new JsonValue.Text(value);
    }

    @Test
    @DisplayName("열거 값은 파일에 쓰는 이름(대문자)이다")
    void enums() {
        assertThat(value("appearance", "theme")).contains(text("DARK"));
        assertThat(value("appearance", "animations")).contains(text("OFF"));
        assertThat(value("appearance", "language")).contains(text("KO"));
        assertThat(value("openPlacement")).contains(text("NEW_TAB"));
        assertThat(SettingsValues.valueOf(AppConfig.defaults(), ConfigPath.of("appearance", "language")))
                .contains(text("SYSTEM"));
    }

    @Test
    @DisplayName("터미널 값은 글자 · 정수 · 실수 · 구성표 id · 선택하면 복사(#388)다")
    void terminal() {
        assertThat(value("terminal", "font")).contains(text("Consolas"));
        assertThat(value("terminal", "size")).contains(new JsonValue.Int(16));
        assertThat(value("terminal", "lineHeight")).contains(new JsonValue.Real(1.5));
        assertThat(value("terminal", "scrollback")).contains(new JsonValue.Int(500));
        assertThat(value("terminal", "colorScheme", "dark")).contains(text("soft-paper"));
        assertThat(value("terminal", "colorScheme", "light")).contains(text("soft-paper"));
        assertThat(value("terminal", "copyOnSelect")).contains(new JsonValue.Bool(false));
    }

    @Test
    @DisplayName("기본 셸과 셸별 시작 폴더 — 표 항목(profiles)은 셸 id → 값 객체다")
    void profiles() {
        assertThat(value("defaultProfile")).contains(text("wsl:Ubuntu-24.04"));
        assertThat(value("profiles", "wsl:Ubuntu-24.04", "startDir")).contains(text("~/work"));
        assertThat(value("profiles", "powershell", "startDir")).isEmpty();
        assertThat(value("profiles"))
                .contains(new JsonValue.Obj(
                        Map.of("wsl:Ubuntu-24.04", new JsonValue.Obj(Map.of("startDir", text("~/work"))))));
        assertThat(SettingsValues.valueOf(AppConfig.defaults(), ConfigPath.of("profiles")))
                .isEmpty();
    }

    @Test
    @DisplayName("이력 · 리소스 값 — 목록은 배열, 항목 목록은 정해진 순서다")
    void historyAndMonitor() {
        assertThat(value("history", "maxEntries")).contains(new JsonValue.Int(2000));
        assertThat(value("history", "exclude"))
                .contains(new JsonValue.Array(List.of(text("/tmp/**"), text("**/node_modules/**"))));
        assertThat(value("monitor", "enabled")).contains(new JsonValue.Bool(false));
        assertThat(value("monitor", "intervalSec")).contains(new JsonValue.Int(3));
        assertThat(value("monitor", "items")).contains(new JsonValue.Array(List.of(text("CPU"), text("WSL"))));
        assertThat(value("monitor", "thresholds", "cpu")).contains(new JsonValue.Real(0.5));
        assertThat(value("monitor", "thresholds", "cpuSustainSec")).contains(new JsonValue.Int(5));
        assertThat(value("monitor", "thresholds", "memory")).contains(new JsonValue.Real(0.6));
        assertThat(value("monitor", "thresholds", "disk")).contains(new JsonValue.Real(0.7));
    }

    @Test
    @DisplayName("키 — prefix 와 바꾼 바인딩만 값이 있다")
    void keys() {
        assertThat(value("keys", "prefix")).contains(text("ctrl B"));
        assertThat(value("keys", "bindings", "pane.splitRight")).contains(text("ctrl shift D"));
        assertThat(value("keys", "bindings", "pane.close")).isEmpty();
        assertThat(SettingsValues.valueOf(AppConfig.defaults(), ConfigPath.of("keys", "prefix")))
                .isEmpty();
    }

    @Test
    @DisplayName("도구함 — 공급자 목록 · 대화 가져오기 · 사용률 자동 연결 · 모든 환경의 위치 지정")
    void toolkit() {
        assertThat(value("toolkit", "providers")).contains(new JsonValue.Array(List.of(text("claude-code"))));
        assertThat(value("toolkit", "importClaudeProjects")).contains(new JsonValue.Bool(false));
        assertThat(value("toolkit", "resumeOnRestore")).contains(new JsonValue.Bool(true));
        assertThat(value("toolkit", "autoConnectUsage")).contains(new JsonValue.Bool(false));
        assertThat(value("toolkit", "paths", "claude-code", "userDir")).contains(text("D:\\cfg"));
        assertThat(value("toolkit", "paths", "claude-code", "extraProjectDirs"))
                .contains(new JsonValue.Array(List.of(text("/a"), text("/b"))));
        assertThat(value("toolkit", "paths", "claude-code", "managedDir")).isEmpty();
        assertThat(value("toolkit", "paths", "codex", "userDir")).isEmpty();
    }

    @Test
    @DisplayName("모르는 키는 값이 없다")
    void unknown() {
        assertThat(value("layout", "dividerHitPx")).isEmpty();
        assertThat(value("terminal")).isEmpty();
        assertThat(value("appearance", "theme", "deeper")).isEmpty();
    }

    @Test
    @DisplayName("섹션 되돌리기 — 기본값과 다른 항목의 키만 지운다. 표 항목은 칸마다 지운다")
    void resetChanges() {
        // given
        SettingsSection section = new SettingsSection(
                "s",
                "settings.section.s",
                "s",
                1,
                "test",
                Optional.empty(),
                List.of(
                        field(ConfigPath.of("appearance", "theme"), new FieldType.Choice(List.of())),
                        field(
                                ConfigPath.of("history", "maxEntries"),
                                new FieldType.Int(100, 100_000, Optional.empty())),
                        field(ConfigPath.of("profiles"), new FieldType.ProfileMap("startDir")),
                        field(ConfigPath.of("defaultProfile"), new FieldType.Profile())));

        // when
        Map<ConfigPath, Optional<JsonValue>> changes = SettingsValues.resetChanges(section, CHANGED);

        // then — maxEntries 는 기본값 그대로라 빠진다
        assertThat(changes)
                .containsOnlyKeys(
                        ConfigPath.of("appearance", "theme"), ConfigPath.startDir(UBUNTU), ConfigPath.DEFAULT_PROFILE);
        assertThat(changes.values()).containsOnly(Optional.empty());
        assertThat(SettingsValues.resetChanges(section, AppConfig.defaults())).isEmpty();
    }

    @Test
    @DisplayName("바뀐 항목인가 — 지금 값이 기본값과 다르다")
    void changed() {
        // given
        SettingField theme = field(ConfigPath.of("appearance", "theme"), new FieldType.Choice(List.of()));
        SettingField entries =
                field(ConfigPath.of("history", "maxEntries"), new FieldType.Int(100, 100_000, Optional.empty()));

        // then
        assertThat(SettingsValues.changed(theme, CHANGED)).isTrue();
        assertThat(SettingsValues.changed(entries, CHANGED)).isFalse();
        assertThat(SettingsValues.changed(theme, AppConfig.defaults())).isFalse();
    }

    private static SettingField field(ConfigPath key, FieldType type) {
        return new SettingField(
                key,
                type,
                SettingsValues.valueOf(AppConfig.defaults(), key),
                "settings.x",
                "settings.x.help",
                List.of());
    }

    @Test
    @DisplayName("셸 실행 파일 위치(#328)는 지정한 것만 값이 있다")
    void shellExecutables() {
        // given
        AppConfig config =
                AppConfig.defaults().withShells(new ShellsConfig(Map.of(ShellTool.GIT_BASH, "D:\\Git\\bin\\bash.exe")));

        // then
        assertThat(SettingsValues.valueOf(config, ConfigPath.of("shells", "executables", "gitBash")))
                .contains(text("D:\\Git\\bin\\bash.exe"));
        assertThat(SettingsValues.valueOf(config, ShellTool.WSL.configPath())).isEmpty();
        assertThat(SettingsValues.valueOf(config, ConfigPath.of("shells", "executables", "fish")))
                .isEmpty();
    }
}
