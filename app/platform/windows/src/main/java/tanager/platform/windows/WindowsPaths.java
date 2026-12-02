package tanager.platform.windows;

import java.util.Optional;
import java.util.regex.Pattern;

/** Windows 경로 문자열 판정(순수 함수). 파일시스템을 보지 않는다. */
final class WindowsPaths {
    // Path.of(..).isAbsolute() 는 Windows 가 아닌 JVM 에서 "C:\.." 를 상대 경로로 보므로 문자열로 판정한다.
    private static final Pattern DRIVE_ABSOLUTE = Pattern.compile("^[A-Za-z]:\\\\.*");

    private WindowsPaths() {}

    /** 앞뒤 공백을 뗀 값이 {@code X:\} 로 시작할 때만 그 값. 비었거나 상대 경로면 empty. */
    static Optional<String> absolute(String raw) {
        return Optional.of(raw.strip()).filter(v -> DRIVE_ABSOLUTE.matcher(v).matches());
    }

    static String stripTrailingBackslashes(String path) {
        int end = path.length();
        while (end > 0 && path.charAt(end - 1) == '\\') {
            end--;
        }
        return path.substring(0, end);
    }
}
