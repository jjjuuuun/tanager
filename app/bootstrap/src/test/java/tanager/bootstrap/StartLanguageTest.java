package tanager.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.adapter.persistence.JsonConfigRepository;

/** 시작할 때 화면 언어 고르기(#302) — UI 를 만들기 전에 config.json 의 appearance.language 로 Locale 을 정한다. */
class StartLanguageTest {
    private static final Locale SYSTEM = Locale.JAPAN;

    @TempDir
    Path dir;

    private Locale chosenFor(String json) throws IOException {
        Path file = dir.resolve("config.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return StartLanguage.locale(new JsonConfigRepository(file), SYSTEM);
    }

    @Test
    @DisplayName("ko 면 한국어, en 이면 영어다")
    void explicitLanguage() throws IOException {
        // then
        assertThat(chosenFor("{ \"appearance\": { \"language\": \"ko\" } }")).isEqualTo(Locale.KOREAN);
        assertThat(chosenFor("{ \"appearance\": { \"language\": \"en\" } }")).isEqualTo(Locale.ENGLISH);
    }

    @Test
    @DisplayName("system 이거나 키가 없으면 시스템 표시 언어다")
    void systemLanguage() throws IOException {
        // then
        assertThat(chosenFor("{ \"appearance\": { \"language\": \"system\" } }"))
                .isEqualTo(SYSTEM);
        assertThat(chosenFor("{ \"schemaVersion\": 1 }")).isEqualTo(SYSTEM);
    }

    @Test
    @DisplayName("모르는 값이면 시스템 표시 언어다")
    void unknownValue() throws IOException {
        // then
        assertThat(chosenFor("{ \"appearance\": { \"language\": \"klingon\" } }"))
                .isEqualTo(SYSTEM);
    }

    @Test
    @DisplayName("설정 파일이 없거나 깨졌으면 시스템 표시 언어로 시작한다(시작을 막지 않는다)")
    void unreadableConfig() throws IOException {
        // then
        assertThat(StartLanguage.locale(new JsonConfigRepository(dir.resolve("none.json")), SYSTEM))
                .isEqualTo(SYSTEM);
        assertThat(chosenFor("{ \"appearance\": ")).isEqualTo(SYSTEM);
    }
}
