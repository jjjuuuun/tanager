package tanager.platform.windows;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tanager.application.port.out.PathTranslation;
import tanager.application.port.out.ProbeError;
import tanager.application.port.out.ResourceProbe;
import tanager.domain.history.OsFamily;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.monitor.CpuTicks;
import tanager.domain.monitor.DiskUsage;
import tanager.domain.monitor.HostUsage;
import tanager.domain.monitor.Usage;
import tanager.domain.monitor.WslUsage;
import tanager.domain.shared.Result;

/**
 * Windows 의 리소스 수집기(FR-MON-01 · 02, SDD §6.6). 호스트는 JDK {@code OperatingSystemMXBean}, 디스크는 {@link FileStore}, WSL 은
 * {@code wsl.exe} 로 배포판 안의 {@code /proc/stat} 첫 줄 · {@code /proc/meminfo} · {@code df -kP /} 를 한 번에 읽는다. WSL CPU 는 같은
 * 배포판의 앞 표본 틱과의 차이로 잰다(#295) — 그래서 배포판마다 마지막 틱을 기억하고, 첫 표본에는 CPU 가 없다.
 */
final class WindowsResourceProbe implements ResourceProbe {
    // 로그인 셸(zsh · fish …)을 거치지 않게 --exec. df 머리줄 · 숫자 형식이 로캘을 타지 않게 LC_ALL=C
    static final String WSL_SCRIPT = "head -n 1 /proc/stat; cat /proc/meminfo; LC_ALL=C df -kP /";
    // wsl.exe 자체 메시지(배포판 없음 등)를 UTF-16LE 대신 UTF-8 로(CLAUDE.md 함정)
    private static final Map<String, String> WSL_ENV = Map.of("WSL_UTF8", "1");
    private static final Pattern DRIVE_ROOT = Pattern.compile("[A-Z]:\\\\");
    private static final Pattern DRIVE = Pattern.compile("([A-Za-z]):\\\\?");
    private static final String FALLBACK_ROOT = "C:\\";
    private static final System.Logger LOG = System.getLogger(WindowsResourceProbe.class.getName());

    /** 드라이브 루트({@code C:\}) 하나의 사용량. 잴 수 없으면 비어 있다. */
    @FunctionalInterface
    interface DiskReader {
        Optional<Usage> read(String root);
    }

    private final Supplier<HostUsage> host;
    private final DiskReader disks;
    private final CommandRunner runner;
    private final PathTranslation paths;
    private final String systemRoot;
    // 배포판 → 마지막으로 읽은 /proc/stat 틱. 수집기는 I/O 스레드에서 차례로 부르지만 스레드가 바뀔 수 있다
    private final Map<String, CpuTicks> lastTicks = new ConcurrentHashMap<>();

    /** @param systemRoot cwd 의 드라이브로 잴 수 없을 때 잴 드라이브 루트({@code C:\}) */
    WindowsResourceProbe(
            Supplier<HostUsage> host,
            DiskReader disks,
            CommandRunner runner,
            PathTranslation paths,
            String systemRoot) {
        this.host = Objects.requireNonNull(host, "host");
        this.disks = Objects.requireNonNull(disks, "disks");
        this.runner = Objects.requireNonNull(runner, "runner");
        this.paths = Objects.requireNonNull(paths, "paths");
        this.systemRoot = Objects.requireNonNull(systemRoot, "systemRoot");
    }

    /** JDK · FileStore · 실제 프로세스로 잰다. 기본 디스크는 {@code %SystemDrive%}. */
    static WindowsResourceProbe system(CommandRunner runner, PathTranslation paths) {
        return new WindowsResourceProbe(
                WindowsResourceProbe::jdkHost,
                WindowsResourceProbe::fileStore,
                runner,
                paths,
                systemRoot(Optional.ofNullable(System.getenv("SystemDrive"))));
    }

    /** {@code %SystemDrive%}({@code C:}) → 드라이브 루트({@code C:\}). 없거나 드라이브 문자가 아니면 {@code C:\}. */
    static String systemRoot(Optional<String> systemDrive) {
        return systemDrive
                .map(DRIVE::matcher)
                .filter(Matcher::matches)
                .map(m -> m.group(1).toUpperCase(Locale.ROOT) + ":\\")
                .orElse(FALLBACK_ROOT);
    }

    @Override
    public OsFamily hostFamily() {
        return OsFamily.WINDOWS;
    }

    @Override
    public HostUsage host() {
        return host.get();
    }

    /**
     * 드라이브 문자 경로면 그 드라이브, 아니면 시스템 드라이브를 잰다. UNC(네트워크 공유 · WSL 리눅스 쪽)는 응답이 없으면 수집 주기를 붙잡을 수
     * 있어 재지 않는다.
     */
    @Override
    public Optional<DiskUsage> disk(Optional<WorkspacePath> cwd) {
        String root = cwd.flatMap(path -> paths.translate(path, new ShellEnvironment.Windows()))
                .map(WorkspacePath::root)
                .filter(r -> DRIVE_ROOT.matcher(r).matches())
                .orElse(systemRoot);
        return disks.read(root).map(usage -> new DiskUsage(root, usage));
    }

    @Override
    public Result<WslUsage, ProbeError> wsl(String distro, Duration timeout) {
        Objects.requireNonNull(distro, "distro");
        Objects.requireNonNull(timeout, "timeout");
        // 탐지한 배포판 이름이지만 명령줄에 넣으므로 한 번 더 막는다(#107 과 같은 이유)
        if (distro.isEmpty() || distro.chars().anyMatch(c -> c <= ' ' || c == '"' || c == 0x7f)) {
            return Result.err(new ProbeError.Failed("배포판 이름을 명령줄에 넣을 수 없다"));
        }
        List<String> command = List.of("wsl.exe", "-d", distro, "--exec", "sh", "-c", WSL_SCRIPT);
        return switch (runner.run(command, WSL_ENV, timeout)) {
            case CommandOutcome.Exited(int code, byte[] stdout)
            when code == 0 -> parse(distro, new String(stdout, StandardCharsets.UTF_8));
            case CommandOutcome.Exited(int code, byte[] _) -> Result.err(new ProbeError.Failed("종료 코드 " + code));
            case CommandOutcome.NotStarted(String reason) -> Result.err(new ProbeError.Failed(reason));
            case CommandOutcome.TimedOut(Duration after) -> Result.err(new ProbeError.TimedOut(after));
        };
    }

    private Result<WslUsage, ProbeError> parse(String distro, String output) {
        return MeminfoParser.parse(output)
                .flatMap(memory -> DfParser.parse(output)
                        .map(disk -> new WslUsage(distro, memory, disk, cpuLoad(distro, output))));
    }

    // stat 을 못 읽으면 CPU 만 비운다 — 메모리 · 디스크는 그대로 보인다. 다음 표본은 다시 첫 표본이다
    private Optional<Double> cpuLoad(String distro, String output) {
        Optional<CpuTicks> now = ProcStatParser.parse(output);
        if (now.isEmpty()) {
            lastTicks.remove(distro);
            return Optional.empty();
        }
        Optional<CpuTicks> previous = Optional.ofNullable(lastTicks.put(distro, now.get()));
        return previous.flatMap(now.get()::loadSince);
    }

    // 사용 가능 메모리(getFreeMemorySize)는 Windows 에서 작업 관리자의 '사용 가능'과 같은 값이다 ✱
    static HostUsage jdkHost() {
        var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        double load = os.getCpuLoad();
        // 처음 부르거나 읽지 못하면 음수다
        double cpu = load >= 0 ? Math.min(1, load) : 0;
        long total = Math.max(1, os.getTotalMemorySize());
        long free = Math.clamp(os.getFreeMemorySize(), 0, total);
        return new HostUsage(cpu, Math.max(1, os.getAvailableProcessors()), new Usage(total - free, total));
    }

    static Optional<Usage> fileStore(String root) {
        try {
            FileStore store = Files.getFileStore(Path.of(root));
            long total = store.getTotalSpace();
            if (total <= 0) {
                return Optional.empty();
            }
            long usable = Math.clamp(store.getUsableSpace(), 0, total);
            return Optional.of(new Usage(total - usable, total));
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.DEBUG, "디스크를 재지 못했다: " + root, e);
            return Optional.empty();
        }
    }
}
