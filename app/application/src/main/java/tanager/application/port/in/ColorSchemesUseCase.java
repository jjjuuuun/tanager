package tanager.application.port.in;

import java.nio.file.Path;
import java.util.List;
import tanager.application.port.out.SchemeImportError;
import tanager.application.port.out.TerminalScheme;
import tanager.domain.shared.Result;

/**
 * 사용자 터미널 색 구성표(#274). 설정 창의 "구성표 가져오기…"와 카드 목록이 쓴다. 기본 구성표(Soft Midnight · Soft Paper)는 화면 테마에 있고 여기
 * 나오지 않는다. 두 메서드 모두 파일을 읽고 쓰는 블로킹 호출이다 — EDT 에서 부르지 않는다.
 */
public interface ColorSchemesUseCase {

    /** 사용자 폴더 {@code schemes/} 의 구성표들(id 순서). 기본 구성표와 같은 id 는 뺀다. */
    List<TerminalScheme> userSchemes();

    /** {@code file}(.json)을 읽어 보고 맞으면 사용자 폴더로 복사한다. 형식이 틀리거나 기본 구성표 id 면 복사하지 않는다. */
    Result<TerminalScheme, SchemeImportError> importScheme(Path file);
}
