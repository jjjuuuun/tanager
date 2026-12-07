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

/** config {@code terminal.copyOnSelect} 읽기 · 쓰기(#388) — 마우스로 선택하면 바로 클립보드에 복사. */
class JsonConfigCopyOnSelectTest {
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
    @DisplayName("키가 없으면 켜져 있고 경고가 없다 — 예전 config.json 도 스키마를 올리지 않고 읽는다")
    void missingIsOn() throws IOException {
        // when
        LoadedConfig loaded = load("{\"schemaVersion\": 1, \"terminal\": {\"size\": 16}}");

        // then
        assertThat(loaded.config().terminal().copyOnSelect()).isTrue();
        assertThat(loaded.config().terminal().size()).isEqualTo(16);
        assertThat(loaded.warnings()).isEmpty();
    }

    @Test
    @DisplayName("false 면 끈다")
    void falseTurnsOff() throws IOException {
        // when
        LoadedConfig loaded = load("{\"schemaVersion\": 1, \"terminal\": {\"copyOnSelect\": false}}");

        // then
        assertThat(loaded.config().terminal().copyOnSelect()).isFalse();
        assertThat(loaded.warnings()).isEmpty();
    }

    @Test
    @DisplayName("true · false 가 아니면 기본값(켬)이고 형식 경고를 낸다 — 다른 터미널 값은 그대로 읽는다")
    void notBooleanFallsBack() throws IOException {
        // when
        LoadedConfig loaded = load("{\"schemaVersion\": 1, \"terminal\": {\"size\": 18, \"copyOnSelect\": \"no\"}}");

        // then
        assertThat(loaded.config().terminal().copyOnSelect()).isTrue();
        assertThat(loaded.config().terminal().size()).isEqualTo(18);
        assertThat(loaded.warnings())
                .containsExactly(new ConfigWarning.IgnoredValue("terminal.copyOnSelect", IgnoredReason.NOT_BOOLEAN));
    }

    @Test
    @DisplayName("설정 창이 끈 값을 쓰면 주석은 그대로 두고 그 키만 더하며, 다시 읽어도(재시작) 꺼져 있다")
    void updateSurvivesReload() throws IOException {
        // given
        Files.writeString(
                file(),
                "{\n  // 내 설정\n  \"schemaVersion\": 1,\n  \"terminal\": { \"size\": 16 }\n}\n",
                StandardCharsets.UTF_8);
        JsonConfigRepository repository = new JsonConfigRepository(file());

        // when
        repository
                .update(Map.of(ConfigPath.of("terminal", "copyOnSelect"), Optional.of(new JsonValue.Bool(false))))
                .value()
                .orElseThrow();
        LoadedConfig reloaded = new JsonConfigRepository(file()).load().value().orElseThrow();

        // then
        assertThat(reloaded.config().terminal().copyOnSelect()).isFalse();
        assertThat(reloaded.config().terminal().size()).isEqualTo(16);
        assertThat(Files.readString(file())).contains("// 내 설정").contains("\"copyOnSelect\"");
    }
}
