package tanager.application.port.out;

import java.util.Objects;
import java.util.Optional;

/**
 * 실행 파일 위치를 바꿀 수 있는 셸(#328). 정해진 셸 종류의 <b>위치만</b> 바꾼다 — 새 셸을 만드는 기능이 아니다(SDD §5.4). 그래서 파일 이름이 정해져 있다.
 */
public enum ShellTool {
    WSL("wsl", "wsl.exe"),
    POWERSHELL("powershell", "powershell.exe"),
    CMD("cmd", "cmd.exe"),
    GIT_BASH("gitBash", "bash.exe");

    private final String key;
    private final String fileName;

    ShellTool(String key, String fileName) {
        this.key = key;
        this.fileName = fileName;
    }

    /** config {@code shells.executables} 의 키. */
    public String key() {
        return key;
    }

    /** 지정할 수 있는 파일 이름(대소문자 무시). */
    public String fileName() {
        return fileName;
    }

    /** 실행 파일 위치의 config 경로 {@code shells.executables.<key>}. */
    public ConfigPath configPath() {
        return ConfigPath.of("shells", "executables", key);
    }

    /** {@link #key()} 의 역. 모르는 키면 비어 있다. */
    public static Optional<ShellTool> ofKey(String key) {
        Objects.requireNonNull(key, "key");
        for (ShellTool tool : values()) {
            if (tool.key.equals(key)) {
                return Optional.of(tool);
            }
        }
        return Optional.empty();
    }
}
