package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.SettingsUseCase.SettingsChange;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.InMemoryConfigRepository;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.LoadedConfig;
import tanager.application.state.AppState;
import tanager.application.state.ManualExecutor;
import tanager.application.state.StateActor;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.WorkHistory;
import tanager.domain.session.ProfileId;
import tanager.domain.shared.Result;

/**
 * 설정 창의 바로 적용(#274): 바꾼 키만 config.json 에 쓰고(#272 의 update) 그 결과로 SettingsChanged 를 낸다 — 파일 감시를 기다리지 않는다.
 * JSON 을 직접 고친 것과 같은 길(FR-CFG-03)이다.
 */
class SettingsChangeTest {
    private static final ProfileId POWERSHELL = new ProfileId("powershell");
    private final ManualExecutor executor = new ManualExecutor();
    private final StateActor state =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), executor);
    private final InMemoryConfigRepository config = new InMemoryConfigRepository();
    private final SettingsReloader reloader = new SettingsReloader(config, state);
    private final List<AppEvent> events = new ArrayList<>();

    SettingsChangeTest() {
        state.subscribe(events::add);
    }

    private List<AppEvent> settingsChanges() {
        return events.stream()
                .filter(e -> e instanceof AppEvent.SettingsChanged)
                .toList();
    }

    @Test
    @DisplayName("바꾼 키만 update 로 쓰고, 고친 뒤 다시 읽은 설정으로 SettingsChanged 를 낸다")
    void writesAndAnnounces() {
        // given
        Map<ConfigPath, Optional<JsonValue>> change =
                Map.of(ConfigPath.startDir(POWERSHELL), Optional.of(new JsonValue.Text("C:\\work")));

        // when
        Result<SettingsChange, ConfigError> result = reloader.change(change);
        executor.runAll();

        // then
        assertThat(config.updates()).containsExactly(change);
        AppConfig written = result.value().orElseThrow().config();
        assertThat(written.startDirOf(POWERSHELL)).contains("C:\\work");
        assertThat(settingsChanges()).containsExactly(new AppEvent.SettingsChanged(written));
        assertThat(reloader.current()).isEqualTo(written);
    }

    @Test
    @DisplayName("쓰지 못하면 그 오류를 돌려주고 상태를 바꾸지 않는다")
    void failureKeepsState() {
        // given
        ConfigError refused = new ConfigError.WouldOverwrite(ConfigError.Risk.CORRUPT_FILE, "(1:3)");
        config.willFailSave(refused);

        // when
        Result<SettingsChange, ConfigError> result =
                reloader.change(Map.of(ConfigPath.DEFAULT_PROFILE, Optional.empty()));
        executor.runAll();

        // then
        assertThat(result.error()).contains(refused);
        assertThat(settingsChanges()).isEmpty();
    }

    @Test
    @DisplayName("다시 읽을 때의 경고 중 바꾼 키(와 그 아래)에 대한 것만 돌려준다")
    void warningsOfChangedKeysOnly() {
        // given
        ConfigWarning mine = new ConfigWarning.IgnoredValue(
                "profiles.powershell.startDir", ConfigWarning.IgnoredReason.NOT_NON_EMPTY_STRING);
        ConfigWarning nested =
                new ConfigWarning.IgnoredValue("history.exclude[0]", ConfigWarning.IgnoredReason.INVALID_GLOB);
        ConfigWarning other = new ConfigWarning.OutOfRange("terminal.size", "99", "32");
        ConfigWarning prefixOnly = new ConfigWarning.OutOfRange("history.excludeMore", "1", "2");
        config.willLoad(Result.ok(new LoadedConfig(AppConfig.defaults(), List.of(mine, nested, other, prefixOnly))));

        // when
        Result<SettingsChange, ConfigError> result = reloader.change(Map.of(
                ConfigPath.startDir(POWERSHELL),
                Optional.of(new JsonValue.Text("C:\\")),
                ConfigPath.of("history", "exclude"),
                Optional.empty()));

        // then
        assertThat(result.value().orElseThrow().warnings()).containsExactly(mine, nested);
    }

    @Test
    @DisplayName("바꿀 것이 없으면 쓰지 않는다")
    void emptyChange() {
        // when
        Result<SettingsChange, ConfigError> result = reloader.change(Map.of());
        executor.runAll();

        // then
        assertThat(config.updates()).isEmpty();
        assertThat(result.value().orElseThrow().warnings()).isEmpty();
    }
}
