package tanager.adapter.persistence;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ConfigRepository;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.OpenPlacement;
import tanager.application.port.out.PathSetting;
import tanager.application.port.out.ProfileSettings;
import tanager.domain.session.ProfileId;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ProviderId;
import tools.jackson.core.JacksonException;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * config.json(SDD §9.3) 을 읽고 쓴다(ADR-0009). 사람이 고치는 파일이라 읽기는 관대하고(주석 · 끝 쉼표 · BOM 허용, 빈 파일은
 * 없는 파일처럼, 형식이 틀린 키는 그 키만 무시) 쓰기는 보수적이다. 쓸 때는 디스크의 글을 다시 읽어 바뀐 값의 글자만 그 자리에서
 * 고친다({@link JsoncEditor}, #272) — 주석 · 공백 · 순서 · 끝 쉼표 · 모르는 키 · BOM · 줄바꿈이 그대로 남는다. 손상 · UTF-8 아님 ·
 * 상위 버전 · 해석할 수 없는 schemaVersion 의 파일은 덮어쓰지 않으며, 임시 파일에 쓴 뒤 원자적으로 바꾼다.
 */
public final class JsonConfigRepository implements ConfigRepository {
    private static final int SCHEMA_VERSION = 1;

    private static final String KEY_SCHEMA_VERSION = "schemaVersion";
    private static final String KEY_DEFAULT_PROFILE = "defaultProfile";
    private static final String KEY_PROFILES = "profiles";
    private static final String KEY_START_DIR = "startDir";
    private static final String KEY_OPEN_PLACEMENT = "openPlacement";
    // 아래는 읽기만 한다(ConfigSections)
    private static final String KEY_APPEARANCE = "appearance";
    private static final String KEY_TERMINAL = "terminal";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_MONITOR = "monitor";
    private static final String KEY_KEYS = "keys";
    private static final String KEY_SHELLS = "shells";
    private static final String KEY_TOOLKIT = "toolkit";
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final String NEW_FILE_TEXT = "{\n  \"" + KEY_SCHEMA_VERSION + "\": " + SCHEMA_VERSION + "\n}\n";
    private static final byte[] NEW_FILE = NEW_FILE_TEXT.getBytes(StandardCharsets.UTF_8);

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS, JsonReadFeature.ALLOW_TRAILING_COMMA)
            .build();
    private static final String BOM_CHAR = "\uFEFF";

    private final Path file;
    private final Map<ProviderId, Map<String, PathSetting.Shape>> pathKeys;

    /** {@code file} 은 보통 {@code PlatformDirs.appData()/config.json}. 만들 때 파일을 건드리지 않는다. 위치 지정 키를 검사하지 않는다. */
    public JsonConfigRepository(Path file) {
        this(file, Map.of());
    }

    /**
     * @param pathKeys 공급자마다 {@code toolkit.paths.<id>} 에서 읽는 키와 모양({@code ToolkitProvider.pathKeys()}, #251). 여기 있는 공급자는
     *     모르는 키 · 틀린 모양을 경고하고, 없는 공급자(아직 설치 안 됨)는 키를 검사하지 않는다
     */
    public JsonConfigRepository(Path file, Map<ProviderId, Map<String, PathSetting.Shape>> pathKeys) {
        this.file = Objects.requireNonNull(file, "file");
        Map<ProviderId, Map<String, PathSetting.Shape>> copy = new HashMap<>();
        for (Map.Entry<ProviderId, Map<String, PathSetting.Shape>> entry : pathKeys.entrySet()) {
            copy.put(entry.getKey(), Map.copyOf(entry.getValue()));
        }
        this.pathKeys = Map.copyOf(copy);
    }

    @Override
    public Result<LoadedConfig, ConfigError> load() {
        return readDisk().flatMap(disk -> switch (disk) {
            case Disk.Missing _ -> Result.ok(new LoadedConfig(AppConfig.defaults(), List.of()));
            case Disk.Parsed parsed -> Result.ok(interpret(parsed.root()));
        });
    }

    @Override
    public Result<Path, ConfigError> ensureFile() {
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return Result.ok(file);
        }
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            createNew();
            return Result.ok(file);
        } catch (IOException e) {
            return Result.err(new ConfigError.WriteFailed(file + ": " + e));
        }
    }

    // CREATE_NEW — 확인과 쓰기 사이에 사용자가 만든 파일은 덮어쓰지 않는다
    private void createNew() throws IOException {
        try {
            Files.write(file, NEW_FILE, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException e) {
            // 그사이 생겼다 — 그 파일을 연다
        }
    }

    @Override
    public Result<AppConfig, ConfigError> save(AppConfig config) {
        Objects.requireNonNull(config, "config");
        return edit(root -> profileChanges(root, config), true).map(_ -> config);
    }

    @Override
    public Result<LoadedConfig, ConfigError> update(Map<ConfigPath, Optional<JsonValue>> changes) {
        Map<ConfigPath, Optional<JsonValue>> copy = Map.copyOf(changes);
        return edit(_ -> copy, false);
    }

    // ---- 읽기 ----

    private sealed interface Disk {
        record Missing() implements Disk {}

        /** {@code bytes} 는 디스크의 원본 그대로(BOM 포함) — 그 글을 고쳐 쓴다. */
        record Parsed(ObjectNode root, byte[] bytes) implements Disk {}
    }

    private Result<Disk, ConfigError> readDisk() {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            return Result.ok(new Disk.Missing());
        } catch (IOException e) {
            return Result.err(new ConfigError.Unreadable(file + ": " + e));
        }
        int offset = startsWithBom(bytes) ? UTF8_BOM.length : 0;
        // 빈 파일은 사용자가 내용을 지운 것이다 — 지킬 내용이 없으니 없는 파일과 같게 다룬다
        if (isBlank(bytes, offset)) {
            return Result.ok(new Disk.Missing());
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(bytes, offset, bytes.length - offset);
        } catch (JacksonException e) {
            return Result.err(new ConfigError.Corrupt(describe(e)));
        }
        if (root instanceof ObjectNode object) {
            return Result.ok(new Disk.Parsed(object, bytes));
        }
        return Result.err(new ConfigError.Corrupt("최상위 값이 객체가 아니다"));
    }

    private static boolean startsWithBom(byte[] bytes) {
        return bytes.length >= UTF8_BOM.length
                && bytes[0] == UTF8_BOM[0]
                && bytes[1] == UTF8_BOM[1]
                && bytes[2] == UTF8_BOM[2];
    }

    private static boolean isBlank(byte[] bytes, int offset) {
        for (int i = offset; i < bytes.length; i++) {
            byte b = bytes[i];
            if (b != ' ' && b != '\t' && b != '\r' && b != '\n') {
                return false;
            }
        }
        return true;
    }

    private static String describe(JacksonException e) {
        String message = Optional.ofNullable(e.getOriginalMessage())
                .filter(m -> !m.isBlank())
                .orElse("JSON 문법 오류");
        TokenStreamLocation location = e.getLocation();
        if (location == null || location.getLineNr() < 1) {
            return message;
        }
        return message + " (" + location.getLineNr() + ":" + location.getColumnNr() + ")";
    }

    private LoadedConfig interpret(ObjectNode root) {
        List<ConfigWarning> warnings = new ArrayList<>();
        Optional<Integer> version = schemaVersion(root);
        if (version.isEmpty()) {
            warnings.add(new ConfigWarning.IgnoredValue(
                    KEY_SCHEMA_VERSION, ConfigWarning.IgnoredReason.NOT_POSITIVE_INTEGER));
        } else if (version.get() > SCHEMA_VERSION) {
            warnings.add(new ConfigWarning.NewerVersion(version.get()));
        }
        ConfigSections sections = new ConfigSections(warnings, pathKeys);
        Optional<ProfileId> defaultProfile = sections.nonBlankString(root.get(KEY_DEFAULT_PROFILE), KEY_DEFAULT_PROFILE)
                .map(ProfileId::new);
        Map<ProfileId, ProfileSettings> profiles = profiles(root.get(KEY_PROFILES), sections, warnings);
        OpenPlacement placement = openPlacement(root.get(KEY_OPEN_PLACEMENT), sections, warnings);
        return new LoadedConfig(
                new AppConfig(
                        defaultProfile,
                        profiles,
                        placement,
                        sections.appearance(root.get(KEY_APPEARANCE)),
                        sections.terminal(root.get(KEY_TERMINAL)),
                        sections.history(root.get(KEY_HISTORY)),
                        sections.monitor(root.get(KEY_MONITOR)),
                        sections.keys(root.get(KEY_KEYS)),
                        sections.toolkit(root.get(KEY_TOOLKIT)),
                        sections.shells(root.get(KEY_SHELLS))),
                warnings);
    }

    // 없으면 RIGHT. 앱은 이 키를 쓰지 않는다 — 파일 값은 merge 가 보존한다.
    private static OpenPlacement openPlacement(JsonNode node, ConfigSections sections, List<ConfigWarning> warnings) {
        if (node == null) {
            return OpenPlacement.RIGHT;
        }
        Optional<String> value = sections.nonBlankString(node, KEY_OPEN_PLACEMENT);
        if (value.isEmpty()) {
            return OpenPlacement.RIGHT;
        }
        switch (value.get()) {
            case "RIGHT" -> {
                return OpenPlacement.RIGHT;
            }
            case "DOWN" -> {
                return OpenPlacement.DOWN;
            }
            case "NEW_TAB" -> {
                return OpenPlacement.NEW_TAB;
            }
            default ->
                warnings.add(
                        new ConfigWarning.IgnoredValue(KEY_OPEN_PLACEMENT, ConfigWarning.IgnoredReason.UNKNOWN_VALUE));
        }
        return OpenPlacement.RIGHT;
    }

    // 없으면 1 로 본다. 1 이상의 정수가 아니면 비어 있다.
    private static Optional<Integer> schemaVersion(ObjectNode root) {
        JsonNode version = root.get(KEY_SCHEMA_VERSION);
        if (version == null) {
            return Optional.of(SCHEMA_VERSION);
        }
        if (version.isInt() && version.intValue() >= 1) {
            return Optional.of(version.intValue());
        }
        return Optional.empty();
    }

    private static Map<ProfileId, ProfileSettings> profiles(
            JsonNode node, ConfigSections sections, List<ConfigWarning> warnings) {
        Map<ProfileId, ProfileSettings> profiles = new HashMap<>();
        if (node == null) {
            return profiles;
        }
        if (!(node instanceof ObjectNode object)) {
            warnings.add(new ConfigWarning.IgnoredValue(KEY_PROFILES, ConfigWarning.IgnoredReason.NOT_OBJECT));
            return profiles;
        }
        for (Map.Entry<String, JsonNode> entry : object.properties()) {
            String key = KEY_PROFILES + "." + entry.getKey();
            if (entry.getKey().isBlank()) {
                warnings.add(new ConfigWarning.IgnoredValue(key, ConfigWarning.IgnoredReason.EMPTY_PROFILE_ID));
            } else if (!(entry.getValue() instanceof ObjectNode settings)) {
                warnings.add(new ConfigWarning.IgnoredValue(key, ConfigWarning.IgnoredReason.NOT_OBJECT));
            } else {
                Optional<String> startDir =
                        sections.nonBlankString(settings.get(KEY_START_DIR), key + "." + KEY_START_DIR);
                profiles.put(new ProfileId(entry.getKey()), new ProfileSettings(startDir));
            }
        }
        return profiles;
    }

    // ---- 쓰기 ----

    // 덮어써도 되는 것은 schemaVersion 이 없거나 정수 1 일 때뿐이다. 해석할 수 없는 값도 사용자의 의도를 모르니 지킨다.
    private static Optional<ConfigError> versionRefusal(ObjectNode root) {
        JsonNode version = root.get(KEY_SCHEMA_VERSION);
        if (version == null || (version.isInt() && version.intValue() == SCHEMA_VERSION)) {
            return Optional.empty();
        }
        ConfigError.Risk risk =
                schemaVersion(root).filter(v -> v > SCHEMA_VERSION).isPresent()
                        ? ConfigError.Risk.NEWER_VERSION
                        : ConfigError.Risk.UNREADABLE_VERSION;
        return Optional.of(new ConfigError.WouldOverwrite(risk, "schemaVersion " + version));
    }

    // 읽지 못한 파일은 덮어쓰지 않는다. 손상은 사용자의 내용을 지키려는 거부이고, 그 밖은 쓰기 실패다.
    private static ConfigError refusal(ConfigError readError) {
        return switch (readError) {
            case ConfigError.Corrupt corrupt ->
                new ConfigError.WouldOverwrite(ConfigError.Risk.CORRUPT_FILE, corrupt.detail());
            case ConfigError.Unreadable unreadable -> new ConfigError.WriteFailed(unreadable.detail());
            case ConfigError.WouldOverwrite w -> w;
            case ConfigError.WriteFailed w -> w;
        };
    }

    /**
     * 디스크의 글을 다시 읽어 {@code changesFor}(그 글의 트리 → 고칠 키) 대로 고치고, 바뀐 글자가 있을 때만 원자적으로 쓴다. 파일이 없거나
     * 비었으면 schemaVersion 만 담은 새 글에서 시작하고, 고칠 것이 없으면 만들지 않는다({@code createAnyway} 면 만든다). 바깥 키를 먼저
     * 고치도록 키 경로 순서대로 고친다.
     */
    private Result<LoadedConfig, ConfigError> edit(
            Function<ObjectNode, Map<ConfigPath, Optional<JsonValue>>> changesFor, boolean createAnyway) {
        Result<Disk, ConfigError> disk = readDisk();
        if (disk instanceof Result.Err<Disk, ConfigError>(ConfigError error)) {
            return Result.err(refusal(error));
        }
        Result<Source, ConfigError> source = switch (disk.value().orElseThrow()) {
            case Disk.Missing _ -> Result.ok(new Source(MAPPER.createObjectNode(), NEW_FILE_TEXT, false));
            case Disk.Parsed parsed -> sourceOf(parsed);
        };
        return source.flatMap(from -> {
            String text = from.text();
            for (Map.Entry<ConfigPath, Optional<JsonValue>> change :
                    new TreeMap<>(changesFor.apply(from.root())).entrySet()) {
                Result<String, JsoncEditor.Failure> edited = JsoncEditor.edit(text, change.getKey(), change.getValue());
                if (edited instanceof Result.Err<String, JsoncEditor.Failure>(JsoncEditor.Failure failure)) {
                    return Result.err(refusal(failure));
                }
                text = edited.value().orElseThrow();
            }
            String result = text;
            return reread(result).flatMap(loaded -> {
                boolean unchanged = result.equals(from.text());
                if (unchanged && (from.exists() || !createAnyway)) {
                    return Result.ok(loaded);
                }
                return write(result).map(_ -> loaded);
            });
        });
    }

    private static ConfigError refusal(JsoncEditor.Failure failure) {
        return switch (failure) {
            // Jackson 은 읽었지만 편집기가 읽지 못했다 — 고칠 자리를 모르니 쓰지 않는다
            case JsoncEditor.Failure.Unparsable(String detail) ->
                new ConfigError.WouldOverwrite(ConfigError.Risk.CORRUPT_FILE, detail);
            case JsoncEditor.Failure.NotAnObject(ConfigPath at) ->
                new ConfigError.WouldOverwrite(ConfigError.Risk.NOT_AN_OBJECT, at.toString());
        };
    }

    /** 고칠 글과 그 트리. {@code exists} 는 디스크에 지킬 내용이 있었는지(없거나 빈 파일이면 거짓). */
    private record Source(ObjectNode root, String text, boolean exists) {}

    private static Result<Source, ConfigError> sourceOf(Disk.Parsed parsed) {
        Optional<ConfigError> refused = versionRefusal(parsed.root());
        if (refused.isPresent()) {
            return Result.err(refused.get());
        }
        return strictUtf8(parsed.bytes())
                .map(text -> Result.<Source, ConfigError>ok(new Source(parsed.root(), text, true)))
                .orElseGet(
                        () -> Result.err(new ConfigError.WouldOverwrite(ConfigError.Risk.CORRUPT_FILE, "UTF-8 이 아니다")));
    }

    // 잘못된 바이트를 U+FFFD 로 바꿔 읽으면 다시 쓸 때 그 바이트가 바뀐다 — 그런 파일은 고치지 않는다
    private static Optional<String> strictUtf8(byte[] bytes) {
        try {
            return Optional.of(StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString());
        } catch (CharacterCodingException e) {
            return Optional.empty();
        }
    }

    // 고친 글이 Jackson 으로도 객체로 읽히는지 쓰기 전에 확인한다 — 편집기에 버그가 있어도 파일을 망가뜨리지 않는다
    private Result<LoadedConfig, ConfigError> reread(String text) {
        String body = text.startsWith(BOM_CHAR) ? text.substring(1) : text;
        try {
            if (MAPPER.readTree(body) instanceof ObjectNode root) {
                return Result.ok(interpret(root));
            }
            return Result.err(new ConfigError.WriteFailed(file + ": 고친 글의 최상위 값이 객체가 아니다"));
        } catch (JacksonException e) {
            return Result.err(new ConfigError.WriteFailed(file + ": 고친 글을 다시 읽지 못했다 — " + describe(e)));
        }
    }

    /**
     * {@code save} 가 쓰는 키(기본 프로파일 · 프로파일별 startDir)를 고칠 묶음으로 바꾼다. 설정에서 빠진 프로파일은 startDir 만 지우고, 남는
     * 키가 없으면 항목을 지우며, 남은 프로파일이 없으면 profiles 를 지운다(전의 save 와 같다).
     */
    private static Map<ConfigPath, Optional<JsonValue>> profileChanges(ObjectNode root, AppConfig config) {
        Map<ConfigPath, Optional<JsonValue>> changes = new HashMap<>();
        changes.put(ConfigPath.DEFAULT_PROFILE, config.defaultProfile().map(id -> new JsonValue.Text(id.value())));
        Optional<ObjectNode> onDisk =
                root.get(KEY_PROFILES) instanceof ObjectNode existing ? Optional.of(existing) : Optional.empty();
        boolean anyLeft = !config.profiles().isEmpty();
        for (String name : onDisk.map(p -> List.copyOf(p.propertyNames())).orElse(List.<String>of())) {
            if (!name.isBlank() && config.profiles().containsKey(new ProfileId(name))) {
                continue;
            }
            if (!(onDisk.orElseThrow().get(name) instanceof ObjectNode settings)) {
                anyLeft = true;
            } else if (settings.isEmpty() || (settings.size() == 1 && settings.has(KEY_START_DIR))) {
                changes.put(ConfigPath.of(KEY_PROFILES, name), Optional.empty());
            } else {
                changes.put(ConfigPath.of(KEY_PROFILES, name, KEY_START_DIR), Optional.empty());
                anyLeft = true;
            }
        }
        for (Map.Entry<ProfileId, ProfileSettings> entry : config.profiles().entrySet()) {
            String name = entry.getKey().value();
            Optional<String> startDir = entry.getValue().startDir();
            boolean objectOnDisk =
                    onDisk.filter(p -> p.get(name) instanceof ObjectNode).isPresent();
            if (startDir.isPresent() || objectOnDisk) {
                changes.put(ConfigPath.of(KEY_PROFILES, name, KEY_START_DIR), startDir.map(JsonValue.Text::new));
            } else {
                changes.put(ConfigPath.of(KEY_PROFILES, name), Optional.of(new JsonValue.Obj(Map.of())));
            }
        }
        if (!anyLeft && root.has(KEY_PROFILES)) {
            changes.keySet().removeIf(path -> path.keys().getFirst().equals(KEY_PROFILES));
            changes.put(ConfigPath.of(KEY_PROFILES), Optional.empty());
        }
        return changes;
    }

    private Result<Path, ConfigError> write(String text) {
        try {
            JsonFiles.writeAtomically(file, text.getBytes(StandardCharsets.UTF_8));
            return Result.ok(file);
        } catch (IOException e) {
            return Result.err(new ConfigError.WriteFailed(file + ": " + e));
        }
    }
}
