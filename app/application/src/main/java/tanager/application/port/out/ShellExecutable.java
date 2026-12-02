package tanager.application.port.out;

import java.util.Objects;
import java.util.Optional;

/**
 * 셸 하나가 지금 연결된 실행 파일(#328).
 *
 * @param tool 셸
 * @param used 지금 쓰는 파일. 비면 찾지 못해 셸 목록에 없다
 * @param automatic 자동으로 찾은 파일(지정했는지와 상관없이)
 * @param unusable 지정했지만 쓸 수 없는(없어졌거나 다른 파일인) 경로 — 있으면 {@code used} 는 대신 쓰는 자동 파일이다
 * @param version {@code used} 의 버전. 읽지 못하면 비어 있다
 */
public record ShellExecutable(
        ShellTool tool,
        Optional<String> used,
        Optional<String> automatic,
        Optional<String> unusable,
        Optional<String> version) {
    public ShellExecutable {
        Objects.requireNonNull(tool, "tool");
        Objects.requireNonNull(used, "used");
        Objects.requireNonNull(automatic, "automatic");
        Objects.requireNonNull(unusable, "unusable");
        Objects.requireNonNull(version, "version");
        if (unusable.isPresent() && !used.equals(automatic)) {
            throw new IllegalArgumentException("지정한 파일을 쓸 수 없으면 자동으로 찾은 파일을 쓴다: " + used);
        }
    }
}
