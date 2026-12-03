package tanager.platform.windows;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import tanager.application.platform.OperatingSystem;
import tanager.application.platform.OsInfo;

/**
 * 정보 창(#319)에 보일 Windows 이름 · 에디션 · 버전을 {@code HKLM\SOFTWARE\Microsoft\Windows NT\CurrentVersion} 에서 읽는다.
 *
 * <p>Windows 11 에서도 {@code ProductName} 은 "Windows 10 …" 으로 남아 있다. 그래서 빌드 번호({@code CurrentBuildNumber})가 22000
 * 이상이면 이름의 10 을 11 로 바꾸고, 빌드 번호를 모르면 {@code ProductName} 을 쓰지 않는다.
 */
final class WindowsOsInfo {
    private static final String KEY = "HKLM\\SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion";
    private static final int FIRST_WINDOWS_11_BUILD = 22000;
    private static final String TEN = "Windows 10";
    private static final String ELEVEN = "Windows 11";

    private WindowsOsInfo() {}

    /** {@code reg.exe query} 를 한 번 실행한다. 블로킹(최대 {@code timeout}). 읽지 못한 값은 {@code os} 의 것이다. 예외를 던지지 않는다. */
    static OsInfo read(CommandRunner runner, Duration timeout, OperatingSystem os) {
        OsInfo known = OsInfo.of(os);
        return switch (runner.run(List.of("reg.exe", "query", KEY), timeout)) {
            case CommandOutcome.Exited(int code, byte[] stdout) when code == 0 -> parse(stdout, known);
            case CommandOutcome.Exited _, CommandOutcome.NotStarted _, CommandOutcome.TimedOut _ -> known;
        };
    }

    private static OsInfo parse(byte[] output, OsInfo known) {
        // 읽는 값은 ASCII 라 콘솔 코드 페이지와 상관없다
        List<String> lines =
                new String(output, StandardCharsets.ISO_8859_1).lines().toList();
        String name = value(lines, "CurrentBuildNumber")
                .filter(text -> text.matches("[0-9]{1,9}"))
                .map(Integer::parseInt)
                .flatMap(build -> value(lines, "ProductName").map(product -> marketingName(product, build)))
                .orElse(known.name());
        return new OsInfo(name, value(lines, "DisplayVersion"), known.arch());
    }

    private static String marketingName(String product, int build) {
        return build >= FIRST_WINDOWS_11_BUILD && product.startsWith(TEN)
                ? ELEVEN + product.substring(TEN.length())
                : product;
    }

    // 값 줄("    이름    REG_SZ    값")의 값. 값에는 공백이 있을 수 있다
    private static Optional<String> value(List<String> lines, String name) {
        for (String line : lines) {
            String[] fields = line.strip().split("\\s+", 3);
            if (fields.length == 3 && fields[0].toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) {
                return Optional.of(fields[2].strip()).filter(text -> !text.isEmpty());
            }
        }
        return Optional.empty();
    }
}
