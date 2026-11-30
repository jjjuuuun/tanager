package tanager.application.port.in;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigPath;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.JsonValue;
import tanager.domain.shared.Result;

/**
 * 지금 설정과 설정 파일 위치(FR-CFG-03), 설정 창의 바로 적용(#274). 설정이 바뀌면 {@link AppEvent.SettingsChanged} 가 나간다 — 파일을 직접
 * 고쳐도 설정 창으로 바꿔도 같은 이벤트다.
 */
public interface SettingsUseCase {

    /** 마지막으로 읽은 정상 설정. 아직 읽기 전이면 기본값. */
    AppConfig current();

    /** 편집기로 열 설정 파일. 없으면 {@code {"schemaVersion": 1}} 만 담아 만든다. 만들지 못하면 그 이유. */
    Result<Path, ConfigError> file();

    /**
     * 키 경로마다 값을 config.json 에 바로 쓴다(값이 비면 그 키를 지워 기본값으로, ADR-0009 개정 #272). 쓴 뒤 다시 읽은 설정으로 상태를 바꾸고 바뀌었으면
     * {@link AppEvent.SettingsChanged} 를 낸다 — 파일 감시를 기다리지 않는다. 바꿀 것이 없으면 쓰지 않는다. 파일을 쓰는 블로킹 호출이다 — EDT 에서
     * 부르지 않는다.
     */
    Result<SettingsChange, ConfigError> change(Map<ConfigPath, Optional<JsonValue>> changes);

    /**
     * 바로 적용의 결과.
     *
     * @param config 쓴 뒤 다시 읽은 설정
     * @param warnings 다시 읽을 때 바꾼 키(와 그 아래)에서 난 경고 — 설정 창이 그 칸에 보인다
     */
    record SettingsChange(AppConfig config, List<ConfigWarning> warnings) {
        public SettingsChange {
            Objects.requireNonNull(config, "config");
            warnings = List.copyOf(warnings);
        }
    }
}
