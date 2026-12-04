package tanager.platform.macos;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import tanager.application.platform.OperatingSystem;
import tanager.application.platform.OsInfo;
import tanager.application.port.out.AppProcesses;
import tanager.application.port.out.DirectoryProbe;
import tanager.application.port.out.HomeError;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.Integration;
import tanager.application.port.out.LaunchCommand;
import tanager.application.port.out.PathTranslation;
import tanager.application.port.out.PlatformDirs;
import tanager.application.port.out.PlatformModule;
import tanager.application.port.out.ProbeError;
import tanager.application.port.out.ResourceProbe;
import tanager.application.port.out.ShellHome;
import tanager.application.port.out.ShellIntegration;
import tanager.application.port.out.SystemAppearance;
import tanager.application.port.out.SystemTools;
import tanager.domain.history.OsFamily;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.monitor.DiskUsage;
import tanager.domain.monitor.HostUsage;
import tanager.domain.monitor.Usage;
import tanager.domain.monitor.WslUsage;
import tanager.domain.session.ShellProfile;
import tanager.domain.session.WorkingDir;
import tanager.domain.shared.Result;

/** macOS (M7 에서 채운다). Java 의 os.name 은 "Mac OS X". */
public final class MacPlatformModule implements PlatformModule {

    @Override
    public String id() {
        return "macos";
    }

    @Override
    public boolean supports(OperatingSystem os) {
        return os.name().startsWith("Mac");
    }

    /** M7 에서 채운다. 그때까지 빈 목록. */
    @Override
    public List<ShellProfile> shells() {
        return List.of();
    }

    /** M7 에서 채운다. 그때까지는 지원하지 않는다. */
    @Override
    public LaunchCommand launchCommand(ShellProfile profile, WorkingDir dir, Integration integration) {
        throw new UnsupportedOperationException("macOS 셸 기동은 M7 에서 지원한다");
    }

    /** M7 에서 채운다(~/Library/Application Support/Tanager). 그때까지는 지원하지 않는다. */
    @Override
    public PlatformDirs dirs() {
        throw new UnsupportedOperationException("macOS 앱 폴더는 M7 에서 지원한다");
    }

    /** M7 에서 zsh 판을 채운다. 그때까지 셸 통합 없음. */
    @Override
    public ShellIntegration integration() {
        return () -> new Integration.Unavailable(new Integration.Problem.NotSupported());
    }

    /** macOS 셸 환경(Posix)은 M7 에서 더한다. 그때까지는 같은 환경만 그대로 돌려준다. */
    @Override
    public PathTranslation paths() {
        return (from, to) -> from.env().equals(to) ? Optional.of(from) : Optional.empty();
    }

    /** macOS 셸 환경(Posix)은 M7 에서 더한다. 그때까지는 모름(empty)이다. */
    @Override
    public DirectoryProbe directories() {
        return (path, timeout) -> Optional.empty();
    }

    /**
     * 호스트 경로는 그대로다(같은 파일시스템). 홈은 M7 에서 Posix 환경과 함께 {@code user.home} 으로, 환경 변수({@code CLAUDE_CONFIG_DIR} 등,
     * #251)는 {@code System.getenv} 로 채운다 — 지금 있는 환경(WSL · Windows)은 macOS 에 없어 모두 {@link HomeError.NotRunnable} 이다. Claude
     * Code 의 macOS 위치는 공급자의 위치 표({@code claude-locations.properties} 의 {@code *.macos})에 이미 있다.
     */
    @Override
    public HostFiles hostFiles() {
        return new HostFiles() {
            @Override
            public Optional<Path> hostPath(WorkspacePath path) {
                try {
                    return Optional.of(Path.of(path.path()));
                } catch (InvalidPathException e) {
                    return Optional.empty();
                }
            }

            // macOS 의 환경(Posix)은 M7 에서 생긴다 — 지금 있는 환경으로는 읽을 수 없다
            @Override
            public Optional<WorkspacePath> workspacePath(Path host) {
                return Optional.empty();
            }

            @Override
            public Result<ShellHome, HomeError> home(ShellEnvironment env, Set<String> variables) {
                return Result.err(new HomeError.NotRunnable(env));
            }
        };
    }

    /** M7 에서 NSWorkspace 의 '동작 줄이기'를 읽는다. 그때까지 애니메이션을 켠다. */
    @Override
    public SystemAppearance appearance() {
        return SystemAppearance.DEFAULT;
    }

    /** 자바가 아는 이름 "Mac OS X" 대신 macOS 로, 버전(예: 15.1)은 자바의 {@code os.version} 이다. */
    @Override
    public OsInfo osInfo(OperatingSystem os) {
        return new OsInfo("macOS", Optional.of(os.version()), OsInfo.of(os).arch());
    }

    /** M7 에서 채운다. 그때까지 실행 중인 대화 표시가 없다. */
    @Override
    public AppProcesses processes() {
        return (env, pid, started) -> false;
    }

    /** 호스트 CPU · 메모리는 JDK 로, 디스크는 시동 볼륨({@code /})으로 잰다(볼륨별은 M7). macOS 에는 WSL 이 없다. */
    @Override
    public ResourceProbe resources() {
        return new ResourceProbe() {
            @Override
            public OsFamily hostFamily() {
                return OsFamily.MACOS;
            }

            @Override
            public HostUsage host() {
                var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
                double load = os.getCpuLoad();
                long total = Math.max(1, os.getTotalMemorySize());
                long free = Math.clamp(os.getFreeMemorySize(), 0, total);
                return new HostUsage(
                        load >= 0 ? Math.min(1, load) : 0,
                        Math.max(1, os.getAvailableProcessors()),
                        new Usage(total - free, total));
            }

            @Override
            public Optional<DiskUsage> disk(Optional<WorkspacePath> cwd) {
                return rootDisk();
            }

            @Override
            public Result<WslUsage, ProbeError> wsl(String distro, Duration timeout) {
                return Result.err(new ProbeError.Unsupported());
            }
        };
    }

    /** M7 에서 활성 상태 보기 · 디스크 유틸리티를 연다. 그때까지 아무것도 열지 않는다. */
    @Override
    public SystemTools systemTools() {
        return item -> {};
    }

    // 시동 볼륨. 재지 못하면 empty(상태줄에서 디스크 항목만 빠진다)
    private static Optional<DiskUsage> rootDisk() {
        try {
            FileStore store = Files.getFileStore(Path.of("/"));
            long total = store.getTotalSpace();
            if (total <= 0) {
                return Optional.empty();
            }
            long usable = Math.clamp(store.getUsableSpace(), 0, total);
            return Optional.of(new DiskUsage("/", new Usage(total - usable, total)));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }
}
