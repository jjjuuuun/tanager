package tanager.bootstrap;

import java.util.Locale;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigRepository;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.UiLanguage;
import tanager.domain.shared.Result;

/**
 * 시작할 때 화면 언어를 정한다(#302, ADR-0017 개정). UI 를 만들기 전에 config.json 을 한 번 읽는다 — 화면 글자 모음은 처음 쓸 때 Locale 을 정하고
 * 실행 중에는 바꾸지 않는다. 설정을 읽지 못하면 시스템 언어로 시작한다(그 오류는 설정 감시가 따로 알린다).
 */
final class StartLanguage {
    private static final System.Logger LOG = System.getLogger(StartLanguage.class.getName());

    private StartLanguage() {}

    /** 설정의 언어 선택. 읽지 못하면 {@link UiLanguage#SYSTEM}. */
    static UiLanguage read(ConfigRepository config) {
        return switch (config.load()) {
            case Result.Ok<LoadedConfig, ConfigError>(LoadedConfig loaded) ->
                loaded.config().appearance().language();
            case Result.Err<LoadedConfig, ConfigError>(ConfigError error) -> {
                LOG.log(System.Logger.Level.INFO, "설정을 읽지 못해 시스템 언어로 시작한다: {0}", error);
                yield AppConfig.defaults().appearance().language();
            }
        };
    }

    /** 설정의 언어 선택으로 쓸 화면 Locale. {@code system} 은 시스템 표시 언어. */
    static Locale locale(ConfigRepository config, Locale system) {
        return read(config).locale(system);
    }
}
