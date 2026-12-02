package tanager.application.port.out;

import java.util.Map;

/**
 * 셸 설정(config {@code shells}, #328).
 *
 * @param executables 사용자가 지정한 실행 파일 경로 원문. 없는 셸은 자동으로 찾는다
 */
public record ShellsConfig(Map<ShellTool, String> executables) {
    private static final ShellsConfig DEFAULTS = new ShellsConfig(Map.of());

    public ShellsConfig {
        executables = Map.copyOf(executables);
        for (String path : executables.values()) {
            if (path.isBlank()) {
                throw new IllegalArgumentException("셸 실행 파일 경로가 비어 있다");
            }
        }
    }

    /** 모두 자동으로 찾는다. */
    public static ShellsConfig defaults() {
        return DEFAULTS;
    }
}
