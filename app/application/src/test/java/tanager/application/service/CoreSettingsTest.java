package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.FieldType;
import tanager.application.port.out.HistoryConfig;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.SettingField;
import tanager.application.port.out.SettingsSection;
import tanager.application.port.out.SettingsValues;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.TerminalConfig;
import tanager.application.port.out.Theme;

/** 앱이 처음부터 가진 설정 섹션(#274, ADR-0006 개정 설정 창 S1). 키 · 도구함 위치 섹션은 다른 모듈이 더한다. */
class CoreSettingsTest {
    private final List<SettingsSection> sections = new CoreSettings().sections();

    private SettingField field(String dotted) {
        return sections.stream()
                .flatMap(s -> s.fields().stream())
                .filter(f -> f.id().equals(dotted))
                .findFirst()
                .orElseThrow(() -> new AssertionError("항목 없음: " + dotted));
    }

    @Test
    @DisplayName("일반 · 모양 · 터미널 · 셸 · 도구함 · 이력 · 상태줄 일곱 섹션을 그 순서로 낸다")
    void coreSections() {
        // then
        assertThat(sections)
                .extracting(SettingsSection::id)
                .containsExactly("general", "appearance", "terminal", "shell", "toolkit", "history", "status");
        assertThat(sections).extracting(SettingsSection::source).containsOnly(CoreSettings.SOURCE);
        assertThat(sections).allSatisfy(s -> assertThat(s.texts()).isEmpty());
        // 키 섹션(50)이 셸(40)과 도구함(60) 사이에 끼도록 비워 둔다
        assertThat(sections).extracting(SettingsSection::order).containsExactly(10, 20, 30, 40, 60, 70, 80);
    }

    @Test
    @DisplayName("항목의 기본값은 설정 읽기 규칙의 기본값(AppConfig.defaults)과 같다")
    void defaultsComeFromConfigDefaults() {
        // then
        for (SettingsSection section : sections) {
            for (SettingField field : section.fields()) {
                assertThat(field.defaultValue())
                        .as(field.id())
                        .isEqualTo(SettingsValues.valueOf(AppConfig.defaults(), field.key()));
            }
        }
        assertThat(field("appearance.theme").defaultValue()).contains(new JsonValue.Text("SYSTEM"));
        assertThat(field("terminal.size").defaultValue()).contains(new JsonValue.Int(14));
        assertThat(field("defaultProfile").defaultValue()).isEmpty();
    }

    @Test
    @DisplayName("숫자 항목의 범위는 설정 읽기 규칙의 경계 상수와 같다")
    void rangesComeFromConfigBounds() {
        // then
        assertThat(field("terminal.size").type())
                .isEqualTo(new FieldType.Int(
                        TerminalConfig.MIN_SIZE, TerminalConfig.MAX_SIZE, Optional.of("settings.unit.points")));
        assertThat(field("terminal.lineHeight").type()).isInstanceOfSatisfying(FieldType.Decimal.class, d -> {
            assertThat(d.min()).isEqualTo(TerminalConfig.MIN_LINE_HEIGHT);
            assertThat(d.max()).isEqualTo(TerminalConfig.MAX_LINE_HEIGHT);
        });
        assertThat(field("history.maxEntries").type()).isInstanceOfSatisfying(FieldType.Int.class, i -> {
            assertThat(i.min()).isEqualTo(HistoryConfig.MIN_ENTRIES);
            assertThat(i.max()).isEqualTo(HistoryConfig.MAX_ENTRIES);
        });
    }

    @Test
    @DisplayName("테마는 SYSTEM · DARK · LIGHT 를 고르는 항목이고 별칭 theme 으로 찾는다")
    void themeChoice() {
        // when
        SettingField theme = field("appearance.theme");

        // then
        assertThat(theme.key()).isEqualTo(ConfigPath.of("appearance", "theme"));
        assertThat(theme.type())
                .isInstanceOfSatisfying(
                        FieldType.Choice.class,
                        c -> assertThat(c.options())
                                .extracting(FieldType.Option::value)
                                .containsExactly("SYSTEM", "DARK", "LIGHT"));
        assertThat(theme.aliases()).contains("theme");
    }

    @Test
    @DisplayName("일반 섹션 첫 항목은 언어(appearance.language) — 시스템 · English · 한국어, 기본은 SYSTEM(#302)")
    void languageChoice() {
        // when
        SettingsSection general = sections.getFirst();
        SettingField language = general.fields().getFirst();

        // then
        assertThat(language.key()).isEqualTo(ConfigPath.of("appearance", "language"));
        assertThat(language.type())
                .isInstanceOfSatisfying(
                        FieldType.Choice.class,
                        c -> assertThat(c.options())
                                .extracting(FieldType.Option::value, FieldType.Option::labelKey)
                                .containsExactly(
                                        tuple("SYSTEM", "settings.appearance.language.SYSTEM"),
                                        tuple("EN", "settings.appearance.language.EN"),
                                        tuple("KO", "settings.appearance.language.KO")));
        assertThat(language.defaultValue()).contains(new JsonValue.Text("SYSTEM"));
        assertThat(language.aliases()).contains("language", "locale");
    }

    @Test
    @DisplayName("모양 섹션은 다크 · 라이트 테마용 터미널 색 구성표를 따로 고른다")
    void colorSchemesPerTheme() {
        // then
        assertThat(field("terminal.colorScheme.dark").type()).isEqualTo(new FieldType.ColorScheme(Theme.DARK));
        assertThat(field("terminal.colorScheme.light").type()).isEqualTo(new FieldType.ColorScheme(Theme.LIGHT));
        assertThat(field("terminal.colorScheme.dark").defaultValue()).contains(new JsonValue.Text("soft-midnight"));
        assertThat(field("terminal.colorScheme.light").defaultValue()).contains(new JsonValue.Text("soft-paper"));
    }

    @Test
    @DisplayName("터미널 섹션의 마지막 항목은 선택하면 복사(켬/끔, 기본 켬)이고 별칭 copy 로 찾는다(#388)")
    void copyOnSelectToggle() {
        // when
        SettingField copyOnSelect = field("terminal.copyOnSelect");

        // then
        assertThat(copyOnSelect.key()).isEqualTo(ConfigPath.of("terminal", "copyOnSelect"));
        assertThat(copyOnSelect.type()).isEqualTo(new FieldType.Bool());
        assertThat(copyOnSelect.defaultValue()).contains(new JsonValue.Bool(true));
        assertThat(copyOnSelect.aliases()).contains("copy", "clipboard");
        assertThat(sections.get(2).fields().getLast()).isEqualTo(copyOnSelect);
    }

    @Test
    @DisplayName("도구함 섹션의 마지막 항목은 Claude 사용률 자동 연결(켬/끔, 기본 켬)이고 별칭 usage 로 찾는다(#390)")
    void autoConnectUsageToggle() {
        // when
        SettingField autoConnect = field("toolkit.autoConnectUsage");

        // then
        assertThat(autoConnect.key()).isEqualTo(ConfigPath.of("toolkit", "autoConnectUsage"));
        assertThat(autoConnect.type()).isEqualTo(new FieldType.Bool());
        assertThat(autoConnect.defaultValue()).contains(new JsonValue.Bool(true));
        assertThat(autoConnect.aliases()).contains("usage", "claude", "statusline");
        assertThat(sections.get(4).fields().getLast()).isEqualTo(autoConnect);
    }

    @Test
    @DisplayName("셸 섹션은 기본 셸과 셸별 시작 폴더 표를 갖는다")
    void shellSection() {
        // then
        assertThat(field("defaultProfile").type()).isEqualTo(new FieldType.Profile());
        assertThat(field("profiles").type()).isEqualTo(new FieldType.ProfileMap("startDir"));
    }

    @Test
    @DisplayName("항목의 글자 키는 settings. 으로 시작하고 섹션 안에서 겹치지 않는다")
    void textKeys() {
        // then
        for (SettingsSection section : sections) {
            assertThat(section.titleKey()).startsWith("settings.section.");
            assertThat(section.fields()).isNotEmpty();
            assertThat(section.fields()).extracting(SettingField::labelKey).doesNotHaveDuplicates();
            for (SettingField field : section.fields()) {
                assertThat(field.labelKey()).startsWith("settings.");
                assertThat(field.helpKey()).startsWith("settings.");
            }
        }
    }

    @Test
    @DisplayName("실행 파일 위치를 바꿀 수 있는 셸마다 셸 섹션 끝에 shells.executables.<셸> 칸을 둔다. 없는 OS 에는 칸이 없다(#328)")
    void shellExecutableFields() {
        // when
        List<SettingField> shell = new CoreSettings(List.of(ShellTool.values()))
                .sections().stream()
                        .filter(s -> s.id().equals("shell"))
                        .findFirst()
                        .orElseThrow()
                        .fields();

        // then
        assertThat(shell)
                .extracting(SettingField::id)
                .containsExactly(
                        "defaultProfile",
                        "profiles",
                        "shells.executables.wsl",
                        "shells.executables.powershell",
                        "shells.executables.cmd",
                        "shells.executables.gitBash");
        assertThat(shell.getLast().type()).isEqualTo(new FieldType.ShellExecutablePath(ShellTool.GIT_BASH));
        assertThat(shell.getLast().defaultValue()).isEmpty();
        assertThat(sections.stream().flatMap(s -> s.fields().stream()).map(SettingField::id))
                .noneMatch(id -> id.startsWith("shells."));
    }
}
