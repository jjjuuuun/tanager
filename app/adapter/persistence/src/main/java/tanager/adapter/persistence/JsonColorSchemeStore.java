package tanager.adapter.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ColorSchemeStore;
import tanager.application.port.out.SchemeImportError;
import tanager.application.port.out.SchemeImportError.Problem;
import tanager.application.port.out.TerminalScheme;
import tanager.application.port.out.Theme;
import tanager.domain.shared.Result;
import tools.jackson.core.JacksonException;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 사용자 폴더 {@code schemes/} 의 터미널 색 구성표 JSON(#274). 파일 모양:
 *
 * <pre>{@code
 * { "name": "Soft Dusk", "kind": "dark", "foreground": "#D6DAE3", "background": "#1B1E26",
 *   "cursor": "#7AA2F7", "selection": "#2E3440", "ansi": ["#…", … 16개], "id": "dusk" }
 * }</pre>
 *
 * {@code cursor} 가 없으면 글자색, {@code id} 가 없으면 파일 이름에서 만든다. 모르는 키는 무시한다. 구성표는 데이터일 뿐이다 — 읽고 복사만 하고 실행하지
 * 않는다. 주석 · 끝 쉼표는 config.json 처럼 받는다.
 */
public final class JsonColorSchemeStore implements ColorSchemeStore {
    /** 이보다 큰 파일은 구성표로 보지 않는다. */
    static final int MAX_BYTES = 64 * 1024;

    private static final System.Logger LOG = System.getLogger(JsonColorSchemeStore.class.getName());
    private static final String SUFFIX = ".json";
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS, JsonReadFeature.ALLOW_TRAILING_COMMA)
            .build();

    private final Path folder;

    /** @param folder 보통 {@code PlatformDirs.appData()/schemes}. 만들 때 건드리지 않고, 처음 복사할 때 만든다 */
    public JsonColorSchemeStore(Path folder) {
        this.folder = Objects.requireNonNull(folder, "folder");
    }

    @Override
    public List<TerminalScheme> list() {
        List<TerminalScheme> schemes = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*" + SUFFIX)) {
            for (Path file : files) {
                read(file).fold(schemes::add, error -> {
                    LOG.log(System.Logger.Level.WARNING, "구성표 파일을 빼고 읽는다: {0} — {1}", file, error.describe());
                    return false;
                });
            }
        } catch (NoSuchFileException e) {
            return List.of();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "구성표 폴더를 읽지 못했다: " + folder, e);
            return List.of();
        }
        schemes.sort(Comparator.comparing(TerminalScheme::id));
        return List.copyOf(schemes);
    }

    @Override
    public Result<TerminalScheme, SchemeImportError> read(Path file) {
        Objects.requireNonNull(file, "file");
        return bytes(file).flatMap(bytes -> parse(bytes, String.valueOf(file.getFileName())));
    }

    @Override
    public Result<TerminalScheme, SchemeImportError> copy(Path file, TerminalScheme scheme) {
        Objects.requireNonNull(scheme, "scheme");
        return bytes(file).flatMap(bytes -> {
            try {
                JsonFiles.writeAtomically(folder.resolve(scheme.id() + SUFFIX), bytes);
                return Result.ok(scheme);
            } catch (IOException e) {
                return Result.err(new SchemeImportError.WriteFailed(e.toString()));
            }
        });
    }

    // 크기를 먼저 본다 — 끝까지 읽지 않고 MAX_BYTES 를 넘으면 멈춘다
    private static Result<byte[], SchemeImportError> bytes(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                return Result.err(new SchemeImportError.TooLarge(Files.size(file)));
            }
            return Result.ok(bytes);
        } catch (IOException e) {
            return Result.err(new SchemeImportError.Unreadable(file + ": " + e));
        }
    }

    private static Result<TerminalScheme, SchemeImportError> parse(byte[] bytes, String fileName) {
        JsonNode root;
        try {
            root = MAPPER.readTree(bytes);
        } catch (JacksonException e) {
            return invalid(
                    Problem.NOT_JSON,
                    Optional.ofNullable(e.getOriginalMessage()).orElse(fileName));
        }
        if (!(root instanceof ObjectNode object)) {
            return invalid(Problem.NOT_OBJECT, "$");
        }
        Optional<String> name = text(object, "name").filter(raw -> !raw.isBlank());
        if (name.isEmpty()) {
            return invalid(Problem.MISSING_NAME, "name");
        }
        Optional<Theme> kind = text(object, "kind").flatMap(JsonColorSchemeStore::kind);
        if (kind.isEmpty()) {
            return invalid(Problem.BAD_KIND, "kind");
        }
        Optional<String> id =
                object.has("id") ? text(object, "id").filter(TerminalScheme::isId) : TerminalScheme.idFrom(fileName);
        if (id.isEmpty()) {
            return invalid(Problem.BAD_ID, object.has("id") ? "id" : fileName);
        }
        List<String> colors = new ArrayList<>();
        for (String key : List.of("foreground", "background", "selection")) {
            Optional<String> color = color(object, key);
            if (color.isEmpty()) {
                return invalid(Problem.BAD_COLOR, key);
            }
            colors.add(color.get());
        }
        Optional<String> cursor = object.has("cursor") ? color(object, "cursor") : Optional.of(colors.get(0));
        if (cursor.isEmpty()) {
            return invalid(Problem.BAD_COLOR, "cursor");
        }
        if (!(object.get("ansi") instanceof ArrayNode array) || array.size() != TerminalScheme.ANSI_COLORS) {
            return invalid(Problem.ANSI_COUNT, "ansi");
        }
        List<String> ansi = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            JsonNode element = array.get(i);
            if (!element.isString() || !TerminalScheme.isColor(element.stringValue())) {
                return invalid(Problem.BAD_COLOR, "ansi[" + i + "]");
            }
            ansi.add(element.stringValue());
        }
        return Result.ok(new TerminalScheme(
                id.get(), name.get(), kind.get(), colors.get(0), colors.get(1), cursor.get(), colors.get(2), ansi));
    }

    private static Optional<String> text(ObjectNode object, String key) {
        JsonNode node = object.get(key);
        return node != null && node.isString() ? Optional.of(node.stringValue()) : Optional.empty();
    }

    private static Optional<String> color(ObjectNode object, String key) {
        return text(object, key).filter(TerminalScheme::isColor);
    }

    private static Optional<Theme> kind(String raw) {
        return switch (raw.strip().toLowerCase(Locale.ROOT)) {
            case "dark" -> Optional.of(Theme.DARK);
            case "light" -> Optional.of(Theme.LIGHT);
            default -> Optional.empty();
        };
    }

    private static <T> Result<T, SchemeImportError> invalid(Problem problem, String detail) {
        return Result.err(new SchemeImportError.Invalid(problem, detail));
    }
}
