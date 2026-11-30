package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.ConfigWarning.IgnoredReason;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.TerminalConfig;

/** config {@code terminal.colorScheme.dark} · {@code .light} 읽기 · 쓰기(#274, SDD §9.3). */
class JsonConfigColorSchemeTest {
    @TempDir
    Path dir;

    private Path file() {
        return dir.resolve("config.json");
    }

    private LoadedConfig load(String text) throws IOException {
        Files.writeString(file(), text, StandardCharsets.UTF_8);
        return new JsonConfigRepository(file()).load().value().orElseThrow();
    }

    @Test
    @DisplayName("없으면 다크 Soft Midnight · 라이트 Soft Paper 이고 경고가 없다")
    void defaults() throws IOException {
        // when
        LoadedConfig loaded = load("{\"schemaVersion\": 1, \"terminal\": {\"size\": 16}}");

        // then
        assertThat(loaded.config().terminal().colorScheme()).isEqualTo(TerminalConfig.ColorSchemes.defaults());
        assertThat(loaded.warnings()).isEmpty();
    }

    @Test
    @DisplayName("다크 테마에도 Soft Paper 를 고를 수 있다")
    void chosenPerTheme() throws IOException {
        // when
        LoadedConfig loaded = load(
                "{\"schemaVersion\": 1, \"terminal\": {\"colorScheme\": {\"dark\": \"soft-paper\", \"light\": \"dusk\"}}}");

        // then
        assertThat(loaded.config().terminal().colorScheme())
                .isEqualTo(new TerminalConfig.ColorSchemes("soft-paper", "dusk"));
        assertThat(loaded.warnings()).isEmpty();
    }

    @Test
    @DisplayName("구성표 id 형식이 아니면 그 테마만 기본값 + INVALID_SCHEME_ID, 객체가 아니면 NOT_OBJECT")
    void invalidValues() throws IOException {
        // when
        LoadedConfig invalidId = load(
                "{\"schemaVersion\": 1, \"terminal\": {\"colorScheme\": {\"dark\": \"../x\", \"light\": \"moss\"}}}");
        LoadedConfig notObject = load("{\"schemaVersion\": 1, \"terminal\": {\"colorScheme\": \"soft-paper\"}}");

        // then
        assertThat(invalidId.config().terminal().colorScheme())
                .isEqualTo(new TerminalConfig.ColorSchemes("soft-midnight", "moss"));
        assertThat(invalidId.warnings())
                .containsExactly(
                        new ConfigWarning.IgnoredValue("terminal.colorScheme.dark", IgnoredReason.INVALID_SCHEME_ID));
        assertThat(notObject.config().terminal().colorScheme()).isEqualTo(TerminalConfig.ColorSchemes.defaults());
        assertThat(notObject.warnings())
                .containsExactly(new ConfigWarning.IgnoredValue("terminal.colorScheme", IgnoredReason.NOT_OBJECT));
    }

    @Test
    @DisplayName("설정 창이 고른 구성표를 쓰면 주석은 그대로 두고 그 키만 더한다")
    void updateKeepsComments() throws IOException {
        // given
        Files.writeString(
                file(),
                "{\n  // 내 설정\n  \"schemaVersion\": 1,\n  \"terminal\": { \"size\": 16 }\n}\n",
                StandardCharsets.UTF_8);
        JsonConfigRepository repository = new JsonConfigRepository(file());

        // when
        LoadedConfig loaded = repository
                .update(Map.of(
                        ConfigPath.of("terminal", "colorScheme", "dark"),
                        Optional.of(new JsonValue.Text("soft-paper"))))
                .value()
                .orElseThrow();

        // then
        assertThat(loaded.config().terminal().colorScheme().dark()).isEqualTo("soft-paper");
        assertThat(loaded.config().terminal().size()).isEqualTo(16);
        assertThat(Files.readString(file())).contains("// 내 설정").contains("\"colorScheme\"");
    }
}
