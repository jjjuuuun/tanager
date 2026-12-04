package tanager.platform.windows;

import java.util.Optional;

/** Windows 쪽 파일 경로(드라이브 · {@code \\wsl.localhost} UNC)로 파일시스템을 본다. 블로킹, 예외를 던지지 않는다. */
interface WindowsFiles {

    /** 디렉터리면 true, 없거나 디렉터리가 아니면 false, 모르면(접근 불가 · 경로로 쓸 수 없음) empty. */
    Optional<Boolean> isDirectory(String windowsPath);

    /** 일반 파일이 있으면 true. 없거나 확인할 수 없으면 false. */
    boolean isFile(String windowsPath);

    /** UTF-8 로 읽은 내용. 파일이 없으면 빈 문자열, 읽지 못하면 empty. */
    Optional<String> readText(String windowsPath);

    /**
     * NUL 로 나뉜 파일({@code /proc/<pid>/environ})에 {@code prefix}(ASCII)로 시작하는 항목이 있으면 true. 없거나 읽지 못하거나 상한 안에서 찾지
     * 못하면 false. 비밀값이 있을 수 있는 파일용이다 — 내용을 문자열로 만들지 않고 읽은 버퍼를 지우며 로그를 남기지 않는다({@link EntryScan}).
     */
    boolean hasEntry(String windowsPath, String prefix);

    /** {@link #hasEntry} 와 같되 항목이 정확히 {@code entry} 여야 한다({@link EntryScan#hasWholeEntry}, #386). */
    boolean hasWholeEntry(String windowsPath, String entry);
}
