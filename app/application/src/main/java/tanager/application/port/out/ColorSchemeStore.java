package tanager.application.port.out;

import java.nio.file.Path;
import java.util.List;
import tanager.domain.shared.Result;

/**
 * 사용자 폴더 {@code schemes/} 의 터미널 색 구성표(#274). 구성표는 데이터(JSON)일 뿐이다 — 읽기만 하고 실행하지 않는다. 모든 메서드는 블로킹이고 예외를
 * 던지지 않는다 — EDT · {@code StateActor} 에서 부르지 않는다.
 */
public interface ColorSchemeStore {

    /** 사용자 폴더의 구성표들(id 순서). 형식이 틀린 파일은 빼고 로그만 남긴다. 폴더가 없으면 빈 목록. */
    List<TerminalScheme> list();

    /** {@code file} 을 구성표로 읽어 본다. 파일을 바꾸지 않는다. id 는 파일 안의 {@code id} 또는 파일 이름에서 만든다. */
    Result<TerminalScheme, SchemeImportError> read(Path file);

    /** 읽어 본 {@code file} 을 사용자 폴더에 {@code <id>.json} 으로 복사한다(같은 id 는 바꾼다). 원본은 그대로다. */
    Result<TerminalScheme, SchemeImportError> copy(Path file, TerminalScheme scheme);
}
