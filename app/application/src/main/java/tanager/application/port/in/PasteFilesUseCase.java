package tanager.application.port.in;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import tanager.domain.session.ShellProfile;

/**
 * 탐색기에서 복사하거나 끌어 놓은 파일을 창의 셸에 넣을 글자로 바꾼다(FR-SES-05, #384). 붙여넣기 · 끌어 놓기가 쓴다. 순수 계산이다 —
 * 파일시스템을 보지 않고 상태를 바꾸지 않아 EDT 에서 불러도 된다.
 */
@FunctionalInterface
public interface PasteFilesUseCase {

    /**
     * {@code files}(이 앱이 받은 호스트 경로)를 {@code shell} 에 넣을 글자로. 경로마다 그 셸의 환경 · 형식으로 바꾸고(WSL {@code /mnt/c/…},
     * Git Bash {@code /c/…}) 그 셸이 한 인수로 읽게 감싸 공백으로 잇는다. Enter 는 붙이지 않는다. 그 환경으로 바꿀 수 없는 경로는 받은 경로 그대로
     * 감싼다. 이름에 제어 문자가 든 파일은 뺀다. 넣을 파일이 없으면 empty.
     */
    Optional<String> text(List<Path> files, ShellProfile shell);
}
