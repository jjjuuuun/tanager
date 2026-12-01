package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.ThemeMode;
import tanager.application.port.out.UiLanguage;
import tanager.domain.session.ProfileId;
import tanager.domain.shared.Result;

/** config.json 을 주석 그대로 두고 바뀐 값만 고쳐 쓴다(#272, ADR-0009). */
class JsonConfigUpdateTest {
    private static final String COMMENTED = """
            // 내 설정 — 손으로 고친다
            {
              "schemaVersion": 1,
              /* 외관 */
              "appearance": {
                "theme": "light", // 낮에는 밝게
                "cornerRadius": 8,
              },
              "terminal": {
                "font": "D2Coding" // 한글 글리프
              },
              "future": { "x": [1, 2,], },
            }
            """;

    @TempDir
    Path dir;

    private Path file() {
        return dir.resolve("config.json");
    }

    private JsonConfigRepository repository() {
        return new JsonConfigRepository(file());
    }

    private void write(String text) throws IOException {
        Files.writeString(file(), text, StandardCharsets.UTF_8);
    }

    private String read() throws IOException {
        return Files.readString(file(), StandardCharsets.UTF_8);
    }

    private static Map<ConfigPath, Optional<JsonValue>> set(ConfigPath path, JsonValue value) {
        return Map.of(path, Optional.of(value));
    }

    @Test
    @DisplayName("appearance.theme 를 dark 로 고치면 그 값만 바뀌고 나머지 글자는 바이트 단위로 같다")
    void changesOnlyThatValue() throws IOException {
        // given
        write(COMMENTED);

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(set(ConfigPath.of("appearance", "theme"), new JsonValue.Text("dark")));

        // then
        assertThat(read()).isEqualTo(COMMENTED.replace("\"light\"", "\"dark\""));
        assertThat(updated.value().orElseThrow().config().appearance().theme()).isEqualTo(ThemeMode.DARK);
    }

    @Test
    @DisplayName("설정 창에서 언어를 한국어로 고르면 appearance 안에 language 가 들어가고 주석은 그대로다(#302)")
    void writesLanguage() throws IOException {
        // given
        write(COMMENTED);

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(set(ConfigPath.of("appearance", "language"), new JsonValue.Text("KO")));

        // then
        assertThat(read()).contains("// 낮에는 밝게", "// 내 설정 — 손으로 고친다", "\"language\": \"KO\"");
        assertThat(updated.value().orElseThrow().config().appearance().language())
                .isEqualTo(UiLanguage.KO);
    }

    @Test
    @DisplayName("없는 terminal.size 는 terminal 객체 안에 들여쓰기를 맞춰 한 줄 들어간다")
    void insertsIntoExistingObject() throws IOException {
        // given
        write(COMMENTED);

        // when
        repository().update(set(ConfigPath.of("terminal", "size"), new JsonValue.Int(14)));

        // then
        assertThat(read())
                .isEqualTo(COMMENTED.replace(
                        "    \"font\": \"D2Coding\" // 한글 글리프\n",
                        "    \"font\": \"D2Coding\", // 한글 글리프\n    \"size\": 14\n"));
        assertThat(repository().load().value().orElseThrow().config().terminal().size())
                .isEqualTo(14);
    }

    @Test
    @DisplayName("terminal 객체도 없으면 최상위에 만든다")
    void createsMissingObjectAtTopLevel() throws IOException {
        // given
        write("{\n  // 셸\n  \"defaultProfile\": \"cmd\"\n}\n");

        // when
        repository().update(set(ConfigPath.of("terminal", "size"), new JsonValue.Int(14)));

        // then
        assertThat(read())
                .isEqualTo("{\n  // 셸\n  \"defaultProfile\": \"cmd\",\n  \"terminal\": {\n    \"size\": 14\n  }\n}\n");
    }

    @Test
    @DisplayName("기본값으로 되돌리면 그 키를 지우고 빈 객체와 그 줄의 주석은 남긴다")
    void resetRemovesKeyAndKeepsEmptyObject() throws IOException {
        // given
        write("{\n  \"terminal\": {\n    \"font\": \"D2Coding\" // 한글\n  },\n  \"x\": 1\n}\n");

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(Map.of(ConfigPath.of("terminal", "font"), Optional.empty()));

        // then
        assertThat(read()).isEqualTo("{\n  \"terminal\": {\n    // 한글\n  },\n  \"x\": 1\n}\n");
        assertThat(updated.value().orElseThrow().config().terminal().font())
                .isEqualTo(AppConfig.defaults().terminal().font());
    }

    @Test
    @DisplayName("깨진 JSON 이면 쓰지 않고 WouldOverwrite(CORRUPT_FILE) 를 알리며 바이트가 그대로다")
    void refusesCorruptFile() throws IOException {
        // given
        write("{ \"appearance\": { \"theme\": \"light\" ");
        byte[] before = Files.readAllBytes(file());

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(set(ConfigPath.of("appearance", "theme"), new JsonValue.Text("dark")));

        // then
        assertThat(updated.error().orElseThrow())
                .isInstanceOfSatisfying(
                        ConfigError.WouldOverwrite.class,
                        e -> assertThat(e.risk()).isEqualTo(ConfigError.Risk.CORRUPT_FILE));
        assertThat(Files.readAllBytes(file())).isEqualTo(before);
    }

    @Test
    @DisplayName("써야 할 키의 조상 자리에 객체가 아닌 값이 있으면 덮지 않고 그 자리를 알린다(ADR-0009 개정 #272)")
    void refusesNonObjectAncestor() throws IOException {
        // given
        write("{\n  \"terminal\": 5 // 손으로 쓴 값\n}\n");
        byte[] before = Files.readAllBytes(file());

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(set(ConfigPath.of("terminal", "size"), new JsonValue.Int(14)));

        // then
        assertThat(updated.error())
                .contains(new ConfigError.WouldOverwrite(ConfigError.Risk.NOT_AN_OBJECT, "terminal"));
        assertThat(Files.readAllBytes(file())).isEqualTo(before);
    }

    @Test
    @DisplayName("UTF-8 이 아닌 바이트가 있으면 쓰지 않는다(다시 쓰면 그 바이트가 바뀐다)")
    void refusesInvalidUtf8() throws IOException {
        // given
        byte[] before = {'{', ' ', '/', '*', ' ', (byte) 0xC3, (byte) 0x28, ' ', '*', '/', ' ', '}'};
        Files.write(file(), before);

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(set(ConfigPath.DEFAULT_PROFILE, new JsonValue.Text("cmd")));

        // then
        assertThat(updated.error().orElseThrow()).isInstanceOf(ConfigError.WouldOverwrite.class);
        assertThat(Files.readAllBytes(file())).isEqualTo(before);
    }

    @Test
    @DisplayName("상위 버전 파일이면 쓰지 않는다")
    void refusesNewerVersion() throws IOException {
        // given
        write("{ \"schemaVersion\": 2 }");
        byte[] before = Files.readAllBytes(file());

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(set(ConfigPath.DEFAULT_PROFILE, new JsonValue.Text("cmd")));

        // then
        assertThat(updated.error().orElseThrow())
                .isEqualTo(new ConfigError.WouldOverwrite(ConfigError.Risk.NEWER_VERSION, "schemaVersion 2"));
        assertThat(Files.readAllBytes(file())).isEqualTo(before);
    }

    @Test
    @DisplayName("UTF-8 BOM 과 CRLF 줄바꿈을 지킨다")
    void keepsBomAndCrlf() throws IOException {
        // given
        String before = "\uFEFF{\r\n  \"defaultProfile\": \"cmd\" // 기본\r\n}\r\n";
        write(before);

        // when
        repository().update(set(ConfigPath.startDir(new ProfileId("cmd")), new JsonValue.Text("C:\\작업")));

        // then
        assertThat(read())
                .isEqualTo("\uFEFF{\r\n  \"defaultProfile\": \"cmd\", // 기본\r\n  \"profiles\": {\r\n"
                        + "    \"cmd\": {\r\n      \"startDir\": \"C:\\\\작업\"\r\n    }\r\n  }\r\n}\r\n");
    }

    @Test
    @DisplayName("여러 키를 한 번에 고친다")
    void appliesBatch() throws IOException {
        // given
        write(COMMENTED);
        Map<ConfigPath, Optional<JsonValue>> changes = new LinkedHashMap<>();
        changes.put(ConfigPath.of("appearance", "theme"), Optional.of(new JsonValue.Text("dark")));
        changes.put(ConfigPath.of("terminal", "font"), Optional.empty());
        changes.put(ConfigPath.of("terminal", "size"), Optional.of(new JsonValue.Int(16)));
        changes.put(ConfigPath.DEFAULT_PROFILE, Optional.of(new JsonValue.Text("cmd")));

        // when
        AppConfig config = repository().update(changes).value().orElseThrow().config();

        // then
        assertThat(config.appearance().theme()).isEqualTo(ThemeMode.DARK);
        assertThat(config.terminal().size()).isEqualTo(16);
        assertThat(config.terminal().font())
                .isEqualTo(AppConfig.defaults().terminal().font());
        assertThat(config.defaultProfile()).contains(new ProfileId("cmd"));
        assertThat(read())
                .contains("// 내 설정 — 손으로 고친다", "/* 외관 */", "// 낮에는 밝게", "\"future\": { \"x\": [1, 2,], },")
                .doesNotContain("D2Coding");
        assertThat(repository().load().value().orElseThrow().config()).isEqualTo(config);
    }

    @Test
    @DisplayName("읽으며 난 경고를 결과에 담는다")
    void returnsWarnings() throws IOException {
        // given
        write("{ \"openPlacement\": \"UP\" }");

        // when
        LoadedConfig loaded = repository()
                .update(set(ConfigPath.DEFAULT_PROFILE, new JsonValue.Text("cmd")))
                .value()
                .orElseThrow();

        // then
        assertThat(loaded.warnings())
                .containsExactly(
                        new ConfigWarning.IgnoredValue("openPlacement", ConfigWarning.IgnoredReason.UNKNOWN_VALUE));
    }

    @Test
    @DisplayName("값이 같으면 파일을 다시 쓰지 않는다(수정 시각이 그대로)")
    void sameValueDoesNotRewrite() throws IOException {
        // given
        write(COMMENTED);
        FileTime old = FileTime.from(Instant.parse("2020-01-01T00:00:00Z"));
        Files.setLastModifiedTime(file(), old);

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(set(ConfigPath.of("appearance", "theme"), new JsonValue.Text("light")));

        // then
        assertThat(updated.isOk()).isTrue();
        assertThat(Files.getLastModifiedTime(file())).isEqualTo(old);
        assertThat(read()).isEqualTo(COMMENTED);
    }

    @Test
    @DisplayName("파일이 없으면 schemaVersion 1 과 고친 키로 새로 만든다")
    void createsMissingFile() throws IOException {
        // when
        repository().update(set(ConfigPath.of("appearance", "theme"), new JsonValue.Text("dark")));

        // then
        assertThat(read())
                .isEqualTo("{\n  \"schemaVersion\": 1,\n  \"appearance\": {\n    \"theme\": \"dark\"\n  }\n}\n");
    }

    @Test
    @DisplayName("파일이 없고 지우기만 하면 파일을 만들지 않는다")
    void removalOnMissingFileCreatesNothing() {
        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(Map.of(ConfigPath.DEFAULT_PROFILE, Optional.empty()));

        // then
        assertThat(updated.value()).contains(new LoadedConfig(AppConfig.defaults(), List.of()));
        assertThat(file()).doesNotExist();
    }

    @Test
    @DisplayName("공백뿐인 파일은 없는 파일처럼 새로 쓴다")
    void blankFileIsReplaced() throws IOException {
        // given
        write("  \n");

        // when
        repository().update(set(ConfigPath.DEFAULT_PROFILE, new JsonValue.Text("cmd")));

        // then
        assertThat(read()).isEqualTo("{\n  \"schemaVersion\": 1,\n  \"defaultProfile\": \"cmd\"\n}\n");
    }

    @Test
    @DisplayName("임시 파일을 쓰지 못하면 WriteFailed 이고 원본 바이트는 그대로다")
    void writeFailureKeepsOriginal() throws IOException {
        // given
        write(COMMENTED);
        byte[] before = Files.readAllBytes(file());
        Files.createDirectories(dir.resolve("config.json.tmp"));
        Files.writeString(dir.resolve("config.json.tmp").resolve("keep.txt"), "x");

        // when
        Result<LoadedConfig, ConfigError> updated =
                repository().update(set(ConfigPath.DEFAULT_PROFILE, new JsonValue.Text("cmd")));

        // then
        assertThat(updated.error().orElseThrow()).isInstanceOf(ConfigError.WriteFailed.class);
        assertThat(Files.readAllBytes(file())).isEqualTo(before);
    }

    @Test
    @DisplayName("save 도 주석을 지킨다 — 기본 프로파일만 바꾸면 그 줄만 바뀐다")
    void saveKeepsComments() throws IOException {
        // given
        String before = "{\n  // 기본 셸\n  \"defaultProfile\": \"powershell\", /* 바꿔도 됨 */\n"
                + "  \"profiles\": {\n    \"cmd\": { \"startDir\": \"C:\\\\a\" } // 작업\n  }\n}\n";
        write(before);
        AppConfig loaded = repository().load().value().orElseThrow().config();

        // when
        repository().save(loaded.withDefaultProfile(new ProfileId("cmd")));

        // then
        assertThat(read()).isEqualTo(before.replace("\"powershell\"", "\"cmd\""));
    }
}
