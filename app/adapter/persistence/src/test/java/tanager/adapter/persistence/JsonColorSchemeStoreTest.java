package tanager.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tanager.application.port.out.SchemeImportError;
import tanager.application.port.out.SchemeImportError.Problem;
import tanager.application.port.out.TerminalScheme;
import tanager.application.port.out.Theme;
import tanager.domain.shared.Result;

/** 사용자 폴더 schemes/ 의 터미널 색 구성표(#274). 구성표는 데이터일 뿐이다 — 읽어 보고 복사만 한다. */
class JsonColorSchemeStoreTest {
    @TempDir
    Path dir;

    private Path schemes() {
        return dir.resolve("schemes");
    }

    private JsonColorSchemeStore store() {
        return new JsonColorSchemeStore(schemes());
    }

    private static String ansi(String color) {
        return "[" + String.join(", ", Collections.nCopies(16, "\"" + color + "\"")) + "]";
    }

    private static String scheme(String extra) {
        return "{\n  \"name\": \"Soft Dusk\",\n  \"kind\": \"dark\",\n  \"foreground\": \"#D6DAE3\",\n"
                + "  \"background\": \"#1B1E26\",\n  \"cursor\": \"#7AA2F7\",\n  \"selection\": \"#2E3440\",\n"
                + "  \"ansi\": " + ansi("#445566") + extra + "\n}\n";
    }

    private Path source(String name, String text) throws IOException {
        Path file = dir.resolve(name);
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }

    private Result<TerminalScheme, SchemeImportError> read(String name, String text) throws IOException {
        return store().read(source(name, text));
    }

    private static SchemeImportError invalid(Problem problem, String detail) {
        return new SchemeImportError.Invalid(problem, detail);
    }

    @Test
    @DisplayName("이름 · 종류 · 색 · ANSI 16색이 맞으면 읽고, id 는 파일 이름에서 만든다")
    void readsValidScheme() throws IOException {
        // when
        TerminalScheme scheme = read("Soft Dusk.json", scheme("")).value().orElseThrow();

        // then
        assertThat(scheme.id()).isEqualTo("soft-dusk");
        assertThat(scheme.name()).isEqualTo("Soft Dusk");
        assertThat(scheme.kind()).isEqualTo(Theme.DARK);
        assertThat(scheme.background()).isEqualTo("#1B1E26");
        assertThat(scheme.ansi()).hasSize(16).containsOnly("#445566");
    }

    @Test
    @DisplayName("파일 안의 id 가 있으면 그것을 쓰고, 커서가 없으면 글자색을 쓴다")
    void explicitIdAndCursorFallback() throws IOException {
        // given
        String text = scheme(",\n  \"id\": \"dusk\"").replace("  \"cursor\": \"#7AA2F7\",\n", "");

        // when
        TerminalScheme scheme = read("whatever.json", text).value().orElseThrow();

        // then
        assertThat(scheme.id()).isEqualTo("dusk");
        assertThat(scheme.cursor()).isEqualTo("#D6DAE3");
    }

    @Test
    @DisplayName("형식이 틀리면 그 자리를 알린다 — JSON 아님 · 객체 아님 · 이름 없음 · 종류 · 색 · ANSI 개수 · id")
    void invalidFormats() throws IOException {
        assertThat(read("a.json", "{ nope").error()).containsInstanceOf(SchemeImportError.Invalid.class);
        assertThat(read("a.json", "{ nope").error().map(e -> ((SchemeImportError.Invalid) e).problem()))
                .contains(Problem.NOT_JSON);
        assertThat(read("a.json", "[1, 2]").error()).contains(invalid(Problem.NOT_OBJECT, "$"));
        assertThat(read("a.json", scheme("").replace("\"Soft Dusk\"", "\"  \"")).error())
                .contains(invalid(Problem.MISSING_NAME, "name"));
        assertThat(read("a.json", scheme("").replace("\"dark\"", "\"blue\"")).error())
                .contains(invalid(Problem.BAD_KIND, "kind"));
        assertThat(read("a.json", scheme("").replace("#1B1E26", "red")).error())
                .contains(invalid(Problem.BAD_COLOR, "background"));
        assertThat(read("a.json", scheme("").replace(ansi("#445566"), "[\"#445566\"]"))
                        .error())
                .contains(invalid(Problem.ANSI_COUNT, "ansi"));
        assertThat(read("a.json", scheme("").replaceFirst("\"#445566\"", "\"#44556\""))
                        .error())
                .contains(invalid(Problem.BAD_COLOR, "ansi[0]"));
        assertThat(read("한글.json", scheme("")).error()).contains(invalid(Problem.BAD_ID, "한글.json"));
        assertThat(read("a.json", scheme(",\n  \"id\": \"../evil\"")).error()).contains(invalid(Problem.BAD_ID, "id"));
    }

    @Test
    @DisplayName("큰 파일은 읽지 않는다")
    void tooLarge() throws IOException {
        // given
        String padding = " ".repeat(JsonColorSchemeStore.MAX_BYTES);

        // when · then
        assertThat(read("big.json", scheme("") + padding).error()).containsInstanceOf(SchemeImportError.TooLarge.class);
    }

    @Test
    @DisplayName("없는 파일은 Unreadable")
    void missingFile() {
        assertThat(store().read(dir.resolve("none.json")).error())
                .containsInstanceOf(SchemeImportError.Unreadable.class);
    }

    @Test
    @DisplayName("복사하면 schemes/<id>.json 에 원본 그대로 들어가고 목록에 나온다. 원본은 그대로다")
    void copiesAndLists() throws IOException {
        // given
        Path file = source("Soft Dusk.json", scheme(""));
        JsonColorSchemeStore store = store();
        TerminalScheme read = store.read(file).value().orElseThrow();

        // when
        Result<TerminalScheme, SchemeImportError> copied = store.copy(file, read);

        // then
        assertThat(copied.value()).contains(read);
        assertThat(Files.readString(schemes().resolve("soft-dusk.json"))).isEqualTo(scheme(""));
        assertThat(Files.exists(file)).isTrue();
        assertThat(store.list()).containsExactly(read);
    }

    @Test
    @DisplayName("목록은 id 순서이고 형식이 틀린 파일 · json 이 아닌 파일은 뺀다. 폴더가 없으면 빈 목록")
    void listSkipsBadFiles() throws IOException {
        // given
        assertThat(store().list()).isEmpty();
        Files.createDirectories(schemes());
        Files.writeString(schemes().resolve("moss.json"), scheme(""), StandardCharsets.UTF_8);
        Files.writeString(schemes().resolve("bad.json"), "{", StandardCharsets.UTF_8);
        Files.writeString(schemes().resolve("notes.txt"), scheme(""), StandardCharsets.UTF_8);
        Files.writeString(schemes().resolve("ash.json"), scheme(""), StandardCharsets.UTF_8);

        // when
        List<TerminalScheme> listed = store().list();

        // then
        assertThat(listed).extracting(TerminalScheme::id).containsExactly("ash", "moss");
    }
}
