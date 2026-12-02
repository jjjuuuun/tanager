package tanager.platform.macos;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Optional;
import java.util.ServiceLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.platform.OperatingSystem;
import tanager.application.platform.OsInfo;
import tanager.application.port.out.Integration;
import tanager.application.port.out.MonitorItem;
import tanager.application.port.out.PlatformModule;
import tanager.application.port.out.ProbeError;
import tanager.domain.history.OsFamily;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;

class MacPlatformModuleTest {
    private final MacPlatformModule module = new MacPlatformModule();

    @Test
    @DisplayName("macOS 이름만 지원한다(Java 의 os.name 은 \"Mac OS X\")")
    void supportsOnlyMac() {
        assertThat(module.supports(new OperatingSystem("Mac OS X", "15.0", "aarch64")))
                .isTrue();
        assertThat(module.supports(new OperatingSystem("Windows 11", "10.0", "amd64")))
                .isFalse();
        assertThat(module.supports(new OperatingSystem("Linux", "6.6", "amd64")))
                .isFalse();
    }

    @Test
    @DisplayName("id 는 macos")
    void idIsMacos() {
        assertThat(module.id()).isEqualTo("macos");
    }

    @Test
    @DisplayName("ServiceLoader 로 찾을 수 있게 등록돼 있다")
    void isRegisteredAsService() {
        assertThat(ServiceLoader.load(PlatformModule.class).stream().map(ServiceLoader.Provider::type))
                .contains(MacPlatformModule.class);
    }

    @Test
    @DisplayName("shells() 는 M7 전까지 빈 목록이다")
    void shellsIsEmpty() {
        assertThat(module.shells()).isEmpty();
    }

    @Test
    @DisplayName("integration().install() 은 M7 전까지 예외 없이 Unavailable(NotSupported) 다")
    void integrationIsUnavailable() {
        // when
        Integration result = module.integration().install();

        // then
        assertThat(result).isEqualTo(new Integration.Unavailable(new Integration.Problem.NotSupported()));
    }

    @Test
    @DisplayName("paths() 는 같은 환경만 그대로 돌려준다(Posix 는 M7)")
    void pathsSameEnvironmentOnly() {
        // given
        var win = new tanager.domain.history.ShellEnvironment.Windows();
        var path = WorkspacePath.of(win, "C:\\x").value().orElseThrow();

        // when / then
        org.assertj.core.api.Assertions.assertThat(
                        new MacPlatformModule().paths().translate(path, win))
                .contains(path);
        org.assertj.core.api.Assertions.assertThat(
                        new MacPlatformModule().paths().translate(path, new ShellEnvironment.Wsl("U")))
                .isEmpty();
    }

    @Test
    @DisplayName("directories() 는 M7 전까지 모름(empty)이다")
    void directoriesAreUnknown() {
        // given
        var win = new tanager.domain.history.ShellEnvironment.Windows();
        var path = tanager.domain.history.WorkspacePath.of(win, "C:\\x").value().orElseThrow();

        // when
        var answer = module.directories().isDirectory(path, java.time.Duration.ofSeconds(1));

        // then
        assertThat(answer).isEmpty();
    }

    @Test
    @DisplayName("osInfo() 는 macOS 와 그 버전이다(#319)")
    void osInfo() {
        // when / then
        assertThat(new MacPlatformModule().osInfo(new OperatingSystem("Mac OS X", "15.1", "aarch64")))
                .isEqualTo(new OsInfo("macOS", Optional.of("15.1"), "arm64"));
    }

    @Test
    @DisplayName("processes() 는 아직 어떤 프로세스도 이 앱의 것으로 보지 않는다(M7 에서 채운다)")
    void processesUnknown() {
        // when / then
        assertThat(new MacPlatformModule()
                        .processes()
                        .runsInPane(
                                new ShellEnvironment.Windows(),
                                ProcessHandle.current().pid(),
                                "0"))
                .isFalse();
    }

    @Test
    @DisplayName("appearance() 는 테마를 모르고 애니메이션을 켠다(M7 에서 OS 설정을 읽는다)")
    void appearanceEnablesAnimations() {
        // when / then
        assertThat(new MacPlatformModule().appearance().animations()).isTrue();
        assertThat(new MacPlatformModule().appearance().theme()).isEmpty();
    }

    @Test
    @DisplayName("resources() 는 JDK 로 호스트와 / 디스크를 재고 WSL 은 Unsupported 다(#290)")
    void resourcesHostOnly() {
        // given
        var probe = module.resources();

        // then
        assertThat(probe.host().memory().total()).isPositive();
        assertThat(probe.host().cpuLoad()).isBetween(0.0, 1.0);
        assertThat(probe.hostFamily()).isEqualTo(OsFamily.MACOS);
        assertThat(probe.disk(Optional.empty()))
                .hasValueSatisfying(disk -> assertThat(disk.root()).isEqualTo("/"));
        assertThat(probe.wsl("Ubuntu", Duration.ofSeconds(1)).error()).contains(new ProbeError.Unsupported());
        // 도구 열기는 아무것도 하지 않고 던지지 않는다
        module.systemTools().open(MonitorItem.CPU);
    }
}
