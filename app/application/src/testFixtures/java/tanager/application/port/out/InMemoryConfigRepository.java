package tanager.application.port.out;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.domain.session.ProfileId;
import tanager.domain.shared.Result;

/**
 * {@link ConfigRepository} 의 수작업 Fake. 기본은 메모리 저장소이고 JSON 구현처럼 {@code save} · {@code update} 는 기본 프로파일 ·
 * 프로파일별 설정만 바꾼다. 테스트가 {@code load} 결과나 쓰기({@code save} · {@code update}) 실패를 지정할 수 있다. 호출을 기록한다.
 * 스레드 안전.
 */
public final class InMemoryConfigRepository implements ConfigRepository {
    private AppConfig stored = AppConfig.defaults();
    private Optional<Result<LoadedConfig, ConfigError>> loadOverride = Optional.empty();
    private Optional<ConfigError> saveFailure = Optional.empty();
    private final List<AppConfig> saves = new ArrayList<>();
    private final List<Map<ConfigPath, Optional<JsonValue>>> updates = new ArrayList<>();
    private Optional<RuntimeException> loadThrows = Optional.empty();
    private int loadCalls;
    private int ensureCalls;

    /** {@link #ensureFile()} 가 돌려주는 위치(실제 파일은 없다). */
    public Path location() {
        return Path.of("in-memory", "config.json");
    }

    /** 앞으로의 {@code load} 가 이 결과를 돌려준다. */
    public synchronized InMemoryConfigRepository willLoad(Result<LoadedConfig, ConfigError> result) {
        this.loadOverride = Optional.of(Objects.requireNonNull(result));
        this.loadThrows = Optional.empty();
        return this;
    }

    /** 앞으로의 {@code load} 가 이 오류로 실패한다. */
    public synchronized InMemoryConfigRepository willFailLoad(ConfigError error) {
        return willLoad(Result.err(error));
    }

    /** 앞으로의 {@code load} 가 이 예외를 던진다(버그 흉내). {@link #willLoad} 를 부르면 풀린다. */
    public synchronized InMemoryConfigRepository willThrowOnLoad(RuntimeException exception) {
        this.loadThrows = Optional.of(Objects.requireNonNull(exception));
        return this;
    }

    /** 앞으로의 {@code save} · {@code update} 가 이 오류로 실패한다(저장하지 않는다). */
    public synchronized InMemoryConfigRepository willFailSave(ConfigError error) {
        this.saveFailure = Optional.of(Objects.requireNonNull(error));
        return this;
    }

    @Override
    public synchronized Result<LoadedConfig, ConfigError> load() {
        loadCalls++;
        if (loadThrows.isPresent()) {
            throw loadThrows.get();
        }
        return loadOverride.orElseGet(() -> Result.ok(new LoadedConfig(stored, List.of())));
    }

    @Override
    public synchronized Result<AppConfig, ConfigError> save(AppConfig config) {
        saves.add(config);
        if (saveFailure.isPresent()) {
            return Result.err(saveFailure.get());
        }
        stored = stored.withSavedKeysOf(config);
        return Result.ok(config);
    }

    /**
     * 기본 프로파일({@link ConfigPath#DEFAULT_PROFILE})과 시작 경로({@link ConfigPath#startDir})만 읽은 설정에 반영한다 — JSON 구현처럼
     * 그 밖의 항목은 그대로다. 다른 키 경로는 {@link #updates()} 에 남기만 한다. {@link #willLoad} 로 정한 결과가 있으면 그 설정을 고친다.
     */
    @Override
    public synchronized Result<LoadedConfig, ConfigError> update(Map<ConfigPath, Optional<JsonValue>> changes) {
        Map<ConfigPath, Optional<JsonValue>> copy = Map.copyOf(changes);
        updates.add(copy);
        if (saveFailure.isPresent()) {
            return Result.err(saveFailure.get());
        }
        Result<LoadedConfig, ConfigError> current =
                loadOverride.orElseGet(() -> Result.ok(new LoadedConfig(stored, List.of())));
        if (current instanceof Result.Err<LoadedConfig, ConfigError>(ConfigError error)) {
            return Result.err(error);
        }
        LoadedConfig before = current.value().orElseThrow();
        LoadedConfig after = new LoadedConfig(applied(before.config(), copy), before.warnings());
        stored = after.config();
        saves.add(after.config());
        if (loadOverride.isPresent()) {
            loadOverride = Optional.of(Result.ok(after));
        }
        return Result.ok(after);
    }

    private static AppConfig applied(AppConfig config, Map<ConfigPath, Optional<JsonValue>> changes) {
        Optional<ProfileId> defaultProfile = config.defaultProfile();
        Map<ProfileId, ProfileSettings> profiles = new HashMap<>(config.profiles());
        for (Map.Entry<ConfigPath, Optional<JsonValue>> change : changes.entrySet()) {
            List<String> keys = change.getKey().keys();
            Optional<String> text = change.getValue().flatMap(InMemoryConfigRepository::nonBlankText);
            if (change.getKey().equals(ConfigPath.DEFAULT_PROFILE)) {
                defaultProfile = text.map(ProfileId::new);
            } else if (keys.size() == 3
                    && keys.get(0).equals("profiles")
                    && keys.get(2).equals("startDir")) {
                profiles.put(new ProfileId(keys.get(1)), new ProfileSettings(text));
            }
        }
        return config.withSavedKeysOf(new AppConfig(defaultProfile, profiles));
    }

    private static Optional<String> nonBlankText(JsonValue value) {
        return value instanceof JsonValue.Text(String text) && !text.isBlank() ? Optional.of(text) : Optional.empty();
    }

    @Override
    public synchronized Result<Path, ConfigError> ensureFile() {
        ensureCalls++;
        return Result.ok(location());
    }

    /**
     * 쓴 설정들 — {@code save} 에 넘어온 값(실패한 호출 포함)과 성공한 {@code update} 뒤의 설정을 차례로(불변 사본). 쓰기를 세는 테스트가
     * 두 길을 같게 보게 한다(#272 에서 기본 셸 기억이 update 로 옮겨 갔다).
     */
    public synchronized List<AppConfig> saves() {
        return List.copyOf(saves);
    }

    /** {@code update} 에 넘어온 묶음들(실패한 호출 포함, 불변 사본). */
    public synchronized List<Map<ConfigPath, Optional<JsonValue>>> updates() {
        return List.copyOf(updates);
    }

    public synchronized int loadCalls() {
        return loadCalls;
    }

    public synchronized int ensureCalls() {
        return ensureCalls;
    }
}
