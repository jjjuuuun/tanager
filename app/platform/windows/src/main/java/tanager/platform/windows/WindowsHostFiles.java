package tanager.platform.windows;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import tanager.application.port.out.HomeError;
import tanager.application.port.out.HostFiles;
import tanager.application.port.out.ModeKeepingReplace;
import tanager.application.port.out.ShellHome;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;

/**
 * Windows 의 호스트 경로와 환경의 홈 · 환경 변수(FR-TK-04, #205 · #251). 호스트 경로는 {@link WindowsHostPaths} 의 규칙에 지금 아는
 * 배포판별 마운트 루트를 쓴다. Windows 홈은 {@code USERPROFILE}, Windows 환경 변수는 이 프로세스의 환경이다. WSL 홈과 환경 변수는 배포판마다
 * 처음 한 번 {@code wsl.exe} 한 번으로 묻고 앱이 끝날 때까지 기억한다(기억한 답에 없는 이름을 물으면 한 번 더 묻는다). 스레드 안전 — 같은 배포판을
 * 동시에 물으면 한 호출만 {@code wsl.exe} 를 띄우고 나머지는 그 결과를 기다려 같이 쓴다. 실패 · 시간 초과도 같이 받는다 — 줄지어 다시 띄우면 깨어나는
 * VM 을 5초씩 거듭 기다린다(#387: 시작 때 대화 가져오기 · 이어 열기 확인 · 사용률 등이 한꺼번에 묻는다). 실패는 기억하지 않아 끝난 뒤의 호출은 다시
 * 묻는다.
 */
final class WindowsHostFiles implements HostFiles {
    private static final Logger LOG = System.getLogger(WindowsHostFiles.class.getName());
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();
    // 깨어나는 VM 을 기다리는 시간. 넘기면 기억하지 않고 다음 호출이 다시 묻는다
    static final Duration HOME_TIMEOUT = Duration.ofSeconds(5);
    // wsl.exe 자체 메시지(배포판 없음 등)를 UTF-16LE 대신 UTF-8 로(CLAUDE.md 함정). 리눅스 프로그램 출력은 원래 바이트 그대로다
    private static final Map<String, String> WSL_ENV = Map.of("WSL_UTF8", "1");
    private static final String HOME = "HOME";
    private static final Pattern VARIABLE_LINE = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*=.*");

    private final WslMountRoots mounts;
    private final CommandRunner runner;
    private final String userProfile;
    private final Function<String, Optional<String>> windowsVariables;
    private final Map<String, Known> wslHomes = new ConcurrentHashMap<>();
    // 배포판마다 지금 wsl.exe 로 묻는 중인 호출의 결과 — 그동안 온 호출은 이것을 기다린다
    private final Map<String, CompletableFuture<Result<Known, HomeError>>> asking = new ConcurrentHashMap<>();

    /** 한 배포판에서 기억한 답 — 홈과, 물었던 이름 중 설정돼 있던 것. */
    private record Known(WorkspacePath home, Set<String> asked, Map<String, String> values) {
        Known {
            asked = Set.copyOf(asked);
            values = Map.copyOf(values);
        }

        ShellHome answer(Set<String> names) {
            Map<String, String> found = new HashMap<>();
            for (String name : names) {
                String value = values.get(name);
                if (value != null) {
                    found.put(name, value);
                }
            }
            return new ShellHome(home, found);
        }
    }

    /** Windows 환경 변수를 읽지 않는다(테스트용). */
    WindowsHostFiles(WslMountRoots mounts, CommandRunner runner, String userProfile) {
        this(mounts, runner, userProfile, _ -> Optional.empty());
    }

    /**
     * @param userProfile Windows 홈(보통 {@code USERPROFILE}). 절대 경로가 아니면 Windows 홈은 {@link HomeError.Invalid}
     * @param windowsVariables 이 프로세스의 환경 변수(이름 → 값)
     */
    WindowsHostFiles(
            WslMountRoots mounts,
            CommandRunner runner,
            String userProfile,
            Function<String, Optional<String>> windowsVariables) {
        this.mounts = Objects.requireNonNull(mounts, "mounts");
        this.runner = Objects.requireNonNull(runner, "runner");
        this.userProfile = Objects.requireNonNull(userProfile, "userProfile");
        this.windowsVariables = Objects.requireNonNull(windowsVariables, "windowsVariables");
    }

    @Override
    public Optional<Path> hostPath(WorkspacePath path) {
        Objects.requireNonNull(path, "path");
        return WindowsHostPaths.hostPath(path, mounts.snapshot()).flatMap(WindowsHostFiles::toPath);
    }

    // 탐색기가 주는 경로는 모두 Windows 경로다 — WSL 안의 파일도 \\wsl.localhost\<배포판>\… 로 온다
    @Override
    public Optional<WorkspacePath> workspacePath(Path host) {
        return WorkspacePath.of(WINDOWS, Objects.requireNonNull(host, "host").toString())
                .value();
    }

    // Windows 경로 규칙은 Windows JVM 의 Path 가 마지막으로 판정한다(Windows 쪽 예약 글자 등)
    private static Optional<Path> toPath(String windowsPath) {
        try {
            return Optional.of(Path.of(windowsPath));
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
    }

    @Override
    public Result<ShellHome, HomeError> home(ShellEnvironment env, Set<String> variables) {
        Objects.requireNonNull(env, "env");
        Set<String> names = Set.copyOf(variables);
        return switch (env) {
            case ShellEnvironment.Windows _ ->
                WorkspacePath.of(WINDOWS, userProfile)
                        .<HomeError>mapError(_ -> new HomeError.Invalid(env))
                        .map(home -> new ShellHome(home, windows(names)));
            case ShellEnvironment.Wsl(String distro) -> wslHome(env, distro, names);
        };
    }

    private Map<String, String> windows(Set<String> names) {
        Map<String, String> found = new HashMap<>();
        for (String name : names) {
            windowsVariables.apply(name).ifPresent(value -> found.put(name, value));
        }
        return found;
    }

    private Result<ShellHome, HomeError> wslHome(ShellEnvironment env, String distro, Set<String> names) {
        Optional<ShellHome> remembered = remembered(distro, names);
        if (remembered.isPresent()) {
            return Result.ok(remembered.get());
        }
        // 탐지한 배포판 이름이지만 명령줄에 넣으므로 한 번 더 막는다(#107 과 같은 이유)
        if (distro.chars().anyMatch(c -> c <= ' ' || c == '"' || c == 0x7f)) {
            return Result.err(new HomeError.NotRunnable(env));
        }
        while (true) {
            CompletableFuture<Result<Known, HomeError>> mine = new CompletableFuture<>();
            CompletableFuture<Result<Known, HomeError>> running = asking.putIfAbsent(distro, mine);
            if (running == null) {
                try {
                    Result<Known, HomeError> answer = ask(env, distro, names);
                    mine.complete(answer);
                    return answer.map(found -> found.answer(names));
                } catch (RuntimeException | Error e) {
                    mine.completeExceptionally(e);
                    throw e;
                } finally {
                    asking.remove(distro, mine);
                }
            }
            Result<Known, HomeError> shared;
            try {
                shared = running.join();
            } catch (CompletionException e) {
                // 앞 호출이 던진 것을 그대로 — 감싼 예외를 받는 쪽이 모르게 하지 않는다
                if (e.getCause() instanceof RuntimeException cause) {
                    throw cause;
                }
                if (e.getCause() instanceof Error cause) {
                    throw cause;
                }
                throw e;
            }
            if (shared.error().isPresent()) {
                return shared.map(found -> found.answer(names));
            }
            // 앞 호출이 묻지 않은 이름이 있으면 그 이름까지 다시 묻는다
            Optional<ShellHome> answered = remembered(distro, names);
            if (answered.isPresent()) {
                return Result.ok(answered.get());
            }
        }
    }

    private Optional<ShellHome> remembered(String distro, Set<String> names) {
        Known known = wslHomes.get(distro);
        return known != null && known.asked().containsAll(names) ? Optional.of(known.answer(names)) : Optional.empty();
    }

    // 배포판마다 한 호출만 부른다(asking). 답을 기억하고 돌려준다
    private Result<Known, HomeError> ask(ShellEnvironment env, String distro, Set<String> names) {
        Known known = wslHomes.get(distro);
        Set<String> asked = new HashSet<>(names);
        if (known != null) {
            asked.addAll(known.asked());
        }
        // sh -c 의 스크립트에 큰따옴표가 들어가면 wsl.exe 가 인자를 다르게 가른다(#107) — 셸 없이 printenv 로 읽는다. 이름을 넘기면 설정되지 않은
        // 이름의 줄이 빠져 어느 줄이 어느 이름인지 모르므로 NAME=값 전체를 받아 물은 이름만 남긴다. 받은 내용은 로그에 남기지 않는다(비밀값)
        List<String> command = List.of("wsl.exe", "-d", distro, "--exec", "printenv");
        Result<Known, HomeError> answer = switch (runner.run(command, WSL_ENV, HOME_TIMEOUT)) {
            case CommandOutcome.Exited(int code, byte[] stdout) when code == 0 -> parse(env, stdout, asked);
            case CommandOutcome.Exited(int code, byte[] _) -> {
                LOG.log(Level.DEBUG, "WSL 홈 조회 종료 코드 {0}: {1}", code, distro);
                yield Result.err(new HomeError.NotRunnable(env));
            }
            case CommandOutcome.NotStarted(String reason) -> {
                LOG.log(Level.WARNING, "wsl.exe 를 실행하지 못함: {0}", reason);
                yield Result.err(new HomeError.NotRunnable(env));
            }
            case CommandOutcome.TimedOut(Duration after) -> {
                LOG.log(Level.WARNING, "WSL 홈 조회가 {0} 안에 끝나지 않음: {1}", after, distro);
                yield Result.err(new HomeError.TimedOut(env));
            }
        };
        answer.value().ifPresent(found -> wslHomes.put(distro, found));
        return answer;
    }

    /** WSL 파일은 그 배포판 안에서 권한을 지키며 바꾼다(#390). Windows 파일은 다루지 않는다 — 앱이 바로 바꾼다. */
    @Override
    public ModeKeepingReplace modeKeepingReplace() {
        return new WslModeKeepingReplace(runner);
    }

    /**
     * {@code printenv} 의 {@code NAME=값} 줄들. 이름으로 시작하지 않는 줄은 앞 값의 줄바꿈 뒤 글자다. 두 번 나온 이름은 값 안의 줄바꿈으로 꾸민 줄일 수
     * 있어 믿지 않는다 — HOME 이면 Invalid, 다른 이름이면 뺀다.
     */
    private static Result<Known, HomeError> parse(ShellEnvironment env, byte[] stdout, Set<String> asked) {
        List<String> lines = new ArrayList<>(List.of(new String(stdout, StandardCharsets.UTF_8).split("\n", -1)));
        if (!lines.isEmpty() && lines.getLast().isEmpty()) {
            lines.removeLast();
        }
        List<String> names = new ArrayList<>();
        List<StringBuilder> values = new ArrayList<>();
        for (String raw : lines) {
            String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            if (VARIABLE_LINE.matcher(line).matches()) {
                int eq = line.indexOf('=');
                names.add(line.substring(0, eq));
                values.add(new StringBuilder(line.substring(eq + 1)));
            } else if (!values.isEmpty()) {
                values.getLast().append('\n').append(line);
            }
        }
        Map<String, Integer> counts = new HashMap<>();
        for (String name : names) {
            counts.merge(name, 1, Integer::sum);
        }
        Map<String, String> found = new HashMap<>();
        Optional<String> home = Optional.empty();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (counts.get(name) != 1) {
                continue;
            }
            if (name.equals(HOME)) {
                home = Optional.of(values.get(i).toString());
            } else if (asked.contains(name)) {
                found.put(name, values.get(i).toString());
            }
        }
        // 가운데 줄바꿈 · 상대 경로 · 빈 값은 WorkspacePath 가 거부한다
        return home.flatMap(raw -> WorkspacePath.of(env, raw).value())
                .<Result<Known, HomeError>>map(path -> Result.ok(new Known(path, asked, found)))
                .orElseGet(() -> Result.err(new HomeError.Invalid(env)));
    }
}
