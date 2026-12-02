package tanager.platform.windows;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import tanager.application.platform.OperatingSystem;
import tanager.application.platform.OsInfo;

/** 정보 창의 Windows 이름 · 에디션 · 버전(#319). */
class WindowsOsInfoTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(1);
    private static final List<String> QUERY =
            List.of("reg.exe", "query", "HKLM\\SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion");
    private static final OperatingSystem JAVA = new OperatingSystem("Windows 11", "10.0", "amd64");

    // Windows 11 의 reg.exe 실제 모양: ProductName 이 "Windows 10" 으로 남아 있다(2026-12-02 확인)
    private static CommandOutcome registry(String product, String build, String display) {
        String text = "\r\nHKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion\r\n"
                + "    SystemRoot    REG_SZ    C:\\WINDOWS\r\n"
                + "    CurrentBuildNumber    REG_SZ    " + build + "\r\n"
                + (display.isEmpty() ? "" : "    DisplayVersion    REG_SZ    " + display + "\r\n")
                + "    ProductName    REG_SZ    " + product + "\r\n"
                + "    DigitalProductId    REG_BINARY    A4000000\r\n\r\n"
                + "HKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion\\Accessibility\r\n";
        return new CommandOutcome.Exited(0, text.getBytes(StandardCharsets.US_ASCII));
    }

    private static OsInfo read(CommandOutcome outcome, OperatingSystem os) {
        return WindowsOsInfo.read(new ScriptedCommandRunner().on(QUERY, outcome), TIMEOUT, os);
    }

    @Test
    @DisplayName("빌드 22000 이상이면 ProductName 이 Windows 10 이어도 Windows 11 이다")
    void windows11IsNotShownAsWindows10() {
        // when
        OsInfo info = read(registry("Windows 10 Home", "22631", "23H2"), JAVA);

        // then
        assertThat(info).isEqualTo(new OsInfo("Windows 11 Home", Optional.of("23H2"), "x64"));
    }

    @Test
    @DisplayName("빌드 22000 미만이면 Windows 10 그대로다")
    void windows10Stays() {
        // when
        OsInfo info =
                read(registry("Windows 10 Pro", "19045", "22H2"), new OperatingSystem("Windows 10", "10.0", "amd64"));

        // then
        assertThat(info).isEqualTo(new OsInfo("Windows 10 Pro", Optional.of("22H2"), "x64"));
    }

    @Test
    @DisplayName("서버 이름은 바꾸지 않고, DisplayVersion 이 없으면 버전만 빠진다")
    void serverAndMissingRelease() {
        // when
        OsInfo info = read(
                registry("Windows Server 2025 Datacenter", "26100", ""),
                new OperatingSystem("Windows Server 2025", "10.0", "amd64"));

        // then
        assertThat(info).isEqualTo(new OsInfo("Windows Server 2025 Datacenter", Optional.empty(), "x64"));
    }

    @Test
    @DisplayName("레지스트리를 읽지 못하거나 값이 없으면 자바가 알려 준 이름을 쓴다")
    void fallsBackToJavaName() {
        // given
        OsInfo fallback = new OsInfo("Windows 11", Optional.empty(), "x64");

        // when / then
        assertThat(read(new CommandOutcome.NotStarted("x"), JAVA)).isEqualTo(fallback);
        assertThat(read(new CommandOutcome.Exited(1, new byte[0]), JAVA)).isEqualTo(fallback);
        assertThat(read(new CommandOutcome.Exited(0, new byte[0]), JAVA)).isEqualTo(fallback);
    }

    @Test
    @DisplayName("빌드 번호를 읽지 못하면 ProductName 을 믿지 않고 자바가 알려 준 이름을 쓴다")
    void withoutBuildNumberUsesJavaName() {
        // when / then
        assertThat(read(registry("Windows 10 Home", "?", "23H2"), JAVA))
                .isEqualTo(new OsInfo("Windows 11", Optional.of("23H2"), "x64"));
    }

    @Test
    @Tag("windows")
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("실제 Windows 에서 이름이 자바가 아는 이름(Windows 10 · 11 · Server)으로 시작한다")
    void realWindows() {
        // given
        OperatingSystem os = new OperatingSystem(
                System.getProperty("os.name"), System.getProperty("os.version"), System.getProperty("os.arch"));

        // when
        OsInfo info = new WindowsPlatformModule().osInfo(os);

        // then
        assertThat(info.name()).startsWith(os.name());
    }
}
