package tanager.application.platform;

import java.util.Objects;
import java.util.Optional;

/**
 * 사람에게 보일 OS 정보(정보 창, #319). 화면 문장은 UI 가 만든다.
 *
 * @param name OS 이름과 에디션. 예: "Windows 11 Pro", "macOS"
 * @param release 그 OS 의 버전. 예: "23H2". 모르면 비어 있다
 * @param arch 예: "x64", "arm64"
 */
public record OsInfo(String name, Optional<String> release, String arch) {
    public OsInfo {
        Objects.requireNonNull(release, "release");
        if (name.isBlank() || arch.isBlank()) {
            throw new IllegalArgumentException("이름과 아키텍처는 비울 수 없다: '" + name + "', '" + arch + "'");
        }
    }

    /** OS 에 더 묻지 않고 자바가 알려 준 값만으로 만든다. */
    public static OsInfo of(OperatingSystem os) {
        String arch = switch (os.arch()) {
            case "amd64", "x86_64" -> "x64";
            case "aarch64" -> "arm64";
            default -> os.arch();
        };
        return new OsInfo(os.name(), Optional.empty(), arch);
    }
}
