package tanager.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tanager.application.port.in.ColorSchemesUseCase;
import tanager.application.port.out.ColorSchemeStore;
import tanager.application.port.out.SchemeImportError;
import tanager.application.port.out.TerminalScheme;
import tanager.domain.shared.Result;

/** 사용자 터미널 색 구성표(#274). 가져오기는 읽어 본 뒤에만 복사하고, 기본 구성표 id 는 덮지 않는다. 상태가 아니라 액터를 거치지 않는다. */
public final class ColorSchemeLibrary implements ColorSchemesUseCase {
    private final ColorSchemeStore store;

    public ColorSchemeLibrary(ColorSchemeStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    @Override
    public List<TerminalScheme> userSchemes() {
        List<TerminalScheme> schemes = new ArrayList<>();
        for (TerminalScheme scheme : store.list()) {
            if (!TerminalScheme.BUILT_IN_IDS.contains(scheme.id())) {
                schemes.add(scheme);
            }
        }
        return List.copyOf(schemes);
    }

    @Override
    public Result<TerminalScheme, SchemeImportError> importScheme(Path file) {
        Objects.requireNonNull(file, "file");
        return store.read(file)
                .flatMap(scheme -> TerminalScheme.BUILT_IN_IDS.contains(scheme.id())
                        ? Result.<TerminalScheme, SchemeImportError>err(new SchemeImportError.Reserved(scheme.id()))
                        : store.copy(file, scheme));
    }
}
