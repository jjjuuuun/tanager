package tanager.application.service;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.in.RememberDefaultProfileUseCase;
import tanager.application.port.in.Remembered;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ConfigRepository;
import tanager.application.port.out.JsonValue;
import tanager.application.port.out.LoadedConfig;
import tanager.domain.session.ProfileId;
import tanager.domain.shared.Result;

/**
 * 기본 셸을 config.json 에 기억한다(FR-SES-02, ADR-0009 개정). 읽지 못한 설정 위에는 쓰지 않는다. 같은 값이면 쓰지 않고, 다르면
 * defaultProfile 키 하나만 그 자리에서 고친다(#272).
 */
public final class DefaultProfileMemory implements RememberDefaultProfileUseCase {
    private final ConfigRepository config;

    public DefaultProfileMemory(ConfigRepository config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    @Override
    public Result<Remembered, ConfigError> remember(ProfileId profile) {
        Objects.requireNonNull(profile, "profile");
        return config.load().fold(loaded -> rememberOver(loaded, profile), Result::err);
    }

    private Result<Remembered, ConfigError> rememberOver(LoadedConfig loaded, ProfileId profile) {
        AppConfig current = loaded.config();
        if (current.defaultProfile().equals(Optional.of(profile))) {
            return Result.ok(Remembered.UNCHANGED);
        }
        // 그 키 하나만 고친다 — 파일의 주석 · 다른 키는 저장소가 그대로 둔다(#272)
        return config.update(Map.of(ConfigPath.DEFAULT_PROFILE, Optional.of(new JsonValue.Text(profile.value()))))
                .fold(updated -> Result.ok(Remembered.SAVED), Result::err);
    }
}
