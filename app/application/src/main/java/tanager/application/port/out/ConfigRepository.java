package tanager.application.port.out;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import tanager.domain.shared.Result;

/** 사용자 설정(config.json)을 읽고 쓰는 출력 포트(ADR-0009). 읽기는 관대하게, 쓰기는 보수적으로. */
public interface ConfigRepository {

    /** 설정을 읽는다. 파일이 없으면 {@link AppConfig#defaults()} 이고 오류가 아니다. 파일을 바꾸지 않는다. */
    Result<LoadedConfig, ConfigError> load();

    /**
     * 키 경로마다 값을 그 자리에서 고친다(#272). 값이 비면 그 키를 지워 기본값으로 되돌린다(빈 객체는 남긴다). 파일의 나머지 글자(주석 ·
     * 공백 · 순서 · 끝 쉼표 · 모르는 키 · BOM · 줄바꿈)는 그대로 두고, 바뀐 글자가 없으면 쓰지 않는다. 파일이 없으면 고칠 값이 있을 때만
     * schemaVersion 과 함께 만든다. 디스크의 파일이 손상됐거나(UTF-8 아님 포함) 상위 버전(또는 버전을 해석할 수 없음)이거나, 써야 할 키의
     * 조상 자리에 객체가 아닌 값이 있으면({@link ConfigError.Risk#NOT_AN_OBJECT}) 아무것도 쓰지 않고 {@link ConfigError.WouldOverwrite} 를
     * 돌려준다. 돌려주는 값은 고친 뒤 다시 읽은 설정이다.
     */
    Result<LoadedConfig, ConfigError> update(Map<ConfigPath, Optional<JsonValue>> changes);

    /**
     * 기본 프로파일 · 프로파일별 시작 경로를 {@code config} 의 값으로 맞춘다({@link #update} 로 그 키들만 고친다). 설정에서 빠진 프로파일은
     * startDir 를 지운다. 나머지 항목(창 자리 · 외관 · 터미널 · 이력 · 리소스 · 키 · 도구함)은 넘긴 값과 달라도 저장소의 값을 그대로 둔다.
     * 거부 조건은 {@link #update} 와 같다. 새 코드는 바꾼 키만 넘기는 {@link #update} 를 쓴다.
     */
    Result<AppConfig, ConfigError> save(AppConfig config);

    /**
     * 사용자가 편집기로 열 설정 파일. 없으면 {@code {"schemaVersion": 1}} 만 담아 만들고(우리 파일이라 써도 된다), 있으면(빈 파일 포함)
     * 건드리지 않는다. 만들지 못하면 {@link ConfigError.WriteFailed}.
     */
    Result<Path, ConfigError> ensureFile();
}
