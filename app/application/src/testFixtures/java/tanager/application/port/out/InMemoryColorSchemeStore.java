package tanager.application.port.out;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.shared.Result;

/** {@link ColorSchemeStore} 의 수작업 Fake. 파일마다 읽은 결과를 테스트가 정하고, 복사한 파일을 기록한다. 스레드 안전. */
public final class InMemoryColorSchemeStore implements ColorSchemeStore {
    private final Map<Path, Result<TerminalScheme, SchemeImportError>> reads = new HashMap<>();
    private final Map<String, TerminalScheme> saved = new java.util.LinkedHashMap<>();
    private final List<Path> copies = new ArrayList<>();
    private Optional<SchemeImportError> copyFailure = Optional.empty();

    /** {@code file} 을 읽으면 이 결과다. 정하지 않은 파일은 {@link SchemeImportError.Unreadable}. */
    public synchronized InMemoryColorSchemeStore willRead(Path file, Result<TerminalScheme, SchemeImportError> result) {
        reads.put(Objects.requireNonNull(file), Objects.requireNonNull(result));
        return this;
    }

    /** 앞으로의 복사가 이 오류로 실패한다. */
    public synchronized InMemoryColorSchemeStore willFailCopy(SchemeImportError error) {
        copyFailure = Optional.of(Objects.requireNonNull(error));
        return this;
    }

    /** 이미 사용자 폴더에 있는 구성표. */
    public synchronized InMemoryColorSchemeStore add(TerminalScheme scheme) {
        saved.put(scheme.id(), scheme);
        return this;
    }

    @Override
    public synchronized List<TerminalScheme> list() {
        return List.copyOf(saved.values());
    }

    @Override
    public synchronized Result<TerminalScheme, SchemeImportError> read(Path file) {
        return reads.getOrDefault(file, Result.err(new SchemeImportError.Unreadable(file.toString())));
    }

    @Override
    public synchronized Result<TerminalScheme, SchemeImportError> copy(Path file, TerminalScheme scheme) {
        if (copyFailure.isPresent()) {
            return Result.err(copyFailure.get());
        }
        copies.add(file);
        saved.put(scheme.id(), scheme);
        return Result.ok(scheme);
    }

    /** 복사한 원본 파일들(차례대로). */
    public synchronized List<Path> copies() {
        return List.copyOf(copies);
    }
}
