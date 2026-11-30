package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.out.InMemoryColorSchemeStore;
import tanager.application.port.out.SchemeImportError;
import tanager.application.port.out.TerminalScheme;
import tanager.application.port.out.Theme;
import tanager.domain.shared.Result;

/** 구성표 가져오기(#274): 읽어 본 뒤 사용자 폴더 schemes/ 로 복사한다. 기본 구성표 id 는 덮지 않는다. */
class ColorSchemeLibraryTest {
    private static final Path FILE = Path.of("in", "dusk.json");
    private final InMemoryColorSchemeStore store = new InMemoryColorSchemeStore();
    private final ColorSchemeLibrary library = new ColorSchemeLibrary(store);

    private static TerminalScheme scheme(String id) {
        return new TerminalScheme(
                id, "Dusk", Theme.DARK, "#DDDDDD", "#101010", "#EEEEEE", "#333333", Collections.nCopies(16, "#445566"));
    }

    @Test
    @DisplayName("읽을 수 있는 구성표는 복사하고 목록에 나온다")
    void imports() {
        // given
        store.willRead(FILE, Result.ok(scheme("dusk")));

        // when
        Result<TerminalScheme, SchemeImportError> result = library.importScheme(FILE);

        // then
        assertThat(result.value()).map(TerminalScheme::id).contains("dusk");
        assertThat(store.copies()).containsExactly(FILE);
        assertThat(library.userSchemes()).extracting(TerminalScheme::id).containsExactly("dusk");
    }

    @Test
    @DisplayName("형식이 틀린 파일은 복사하지 않고 그 이유를 돌려준다")
    void invalidIsNotCopied() {
        // given
        SchemeImportError invalid = new SchemeImportError.Invalid(SchemeImportError.Problem.BAD_COLOR, "ansi[3]");
        store.willRead(FILE, Result.err(invalid));

        // when
        Result<TerminalScheme, SchemeImportError> result = library.importScheme(FILE);

        // then
        assertThat(result.error()).contains(invalid);
        assertThat(store.copies()).isEmpty();
    }

    @Test
    @DisplayName("기본 구성표와 같은 id 면 덮지 않는다")
    void builtInIdIsReserved() {
        // given
        store.willRead(FILE, Result.ok(scheme("soft-paper")));

        // when
        Result<TerminalScheme, SchemeImportError> result = library.importScheme(FILE);

        // then
        assertThat(result.error()).contains(new SchemeImportError.Reserved("soft-paper"));
        assertThat(store.copies()).isEmpty();
    }

    @Test
    @DisplayName("복사에 실패하면 그 오류를 그대로 돌려준다")
    void copyFailure() {
        // given
        store.willRead(FILE, Result.ok(scheme("dusk")));
        store.willFailCopy(new SchemeImportError.WriteFailed("disk full"));

        // when · then
        assertThat(library.importScheme(FILE).error()).contains(new SchemeImportError.WriteFailed("disk full"));
        assertThat(library.userSchemes()).isEmpty();
    }

    @Test
    @DisplayName("기본 구성표 id 로 저장된 파일은 목록에서 뺀다")
    void listSkipsBuiltInIds() {
        // given
        store.add(scheme("soft-midnight"));
        store.add(scheme("moss"));

        // when · then
        assertThat(library.userSchemes()).extracting(TerminalScheme::id).containsExactly("moss");
    }

    @Test
    @DisplayName("오류마다 사람이 읽을 한 줄 설명이 있다")
    void describes() {
        assertThat(List.of(
                        new SchemeImportError.Unreadable("x"),
                        new SchemeImportError.TooLarge(1),
                        new SchemeImportError.Invalid(SchemeImportError.Problem.NOT_JSON, "x"),
                        new SchemeImportError.Reserved("soft-paper"),
                        new SchemeImportError.WriteFailed("x")))
                .allSatisfy(error -> assertThat(error.describe()).isNotBlank());
    }
}
