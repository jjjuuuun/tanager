package tanager.domain.history;

import java.util.Optional;

/**
 * 환경이 도는 OS 계열(#251). 도구의 잘 알려진 위치(관리형 폴더 등)는 OS 계열마다 다르다 — 공급자는 환경을 분기하지 않고 이 값으로 위치 표를 찾는다.
 * 환경 → 계열 대응은 {@link ShellEnvironment#family()} 한 곳에만 있다.
 */
public enum OsFamily {
    WINDOWS("windows"),
    LINUX("linux"),
    MACOS("macos");

    private final String id;

    OsFamily(String id) {
        this.id = id;
    }

    /** 위치 표 · 설정에 쓰는 소문자 id. */
    public String id() {
        return id;
    }

    /** 그 id 의 계열. 대소문자를 구분한다. */
    public static Optional<OsFamily> ofId(String id) {
        for (OsFamily family : values()) {
            if (family.id.equals(id)) {
                return Optional.of(family);
            }
        }
        return Optional.empty();
    }
}
