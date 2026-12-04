package tanager.application.port.out;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.domain.history.PathTranslator;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.history.WslMount;
import tanager.domain.shared.Result;

/**
 * {@link HostFiles} 의 수작업 Fake(#205). 스레드 안전.
 *
 * <p>{@code hostPath} 는 Windows 와 같은 규칙이다(마운트 루트 /mnt/): Windows 경로는 그대로, 드라이브 아래 WSL 경로는 {@code C:\…}, 그 밖의
 * WSL 경로는 {@code \\wsl.localhost\<배포판>\…}. {@link #withHostPath} 로 경로마다 덮을 수 있다.
 *
 * <p>{@code home} 은 {@link #withHome} · {@link #withHomeError} 로 정한 값이고, 정하지 않은 환경은 {@link HomeError.NotRunnable} 이다.
 * 받은 환경을 {@link #homeRequests()} 에 기록한다 — "VM 을 깨우지 않는다"를 검사할 때 쓴다. 환경 변수는 {@link #withVariable} 로 정하고,
 * 물은 이름 중 정한 것만 답한다. 물은 이름 묶음을 {@link #variableRequests()} 에 기록한다.
 */
public final class FakeHostFiles implements HostFiles {
    private static final ShellEnvironment WINDOWS = new ShellEnvironment.Windows();

    private final Map<ShellEnvironment, Result<WorkspacePath, HomeError>> homes = new HashMap<>();
    private final Map<WorkspacePath, Optional<Path>> hostPaths = new HashMap<>();
    private final List<ShellEnvironment> homeRequests = new ArrayList<>();
    private final Map<ShellEnvironment, Map<String, String>> variables = new HashMap<>();
    private final List<Set<String>> variableRequests = new ArrayList<>();
    private ModeKeepingReplace replace = ModeKeepingReplace.none();

    /** {@code env} 의 홈을 {@code home} 으로 답한다. */
    public synchronized FakeHostFiles withHome(ShellEnvironment env, WorkspacePath home) {
        homes.put(Objects.requireNonNull(env, "env"), Result.ok(Objects.requireNonNull(home, "home")));
        return this;
    }

    /** {@code error.env()} 의 홈을 이 오류로 답한다. */
    public synchronized FakeHostFiles withHomeError(HomeError error) {
        homes.put(error.env(), Result.err(error));
        return this;
    }

    /** {@code env} 의 환경 변수 {@code name} 을 {@code value} 로 답한다(같은 이름이면 덮는다). */
    public synchronized FakeHostFiles withVariable(ShellEnvironment env, String name, String value) {
        variables
                .computeIfAbsent(Objects.requireNonNull(env, "env"), _ -> new HashMap<>())
                .put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(value, "value"));
        return this;
    }

    /** {@link #modeKeepingReplace()} 의 답(#390). 기본은 {@link ModeKeepingReplace#none()}. */
    public synchronized FakeHostFiles withModeKeepingReplace(ModeKeepingReplace replace) {
        this.replace = Objects.requireNonNull(replace, "replace");
        return this;
    }

    @Override
    public synchronized ModeKeepingReplace modeKeepingReplace() {
        return replace;
    }

    /** {@code path} 의 호스트 경로를 {@code host} 로 답한다(empty 면 열 수 없음). */
    public synchronized FakeHostFiles withHostPath(WorkspacePath path, Optional<Path> host) {
        hostPaths.put(Objects.requireNonNull(path, "path"), Objects.requireNonNull(host, "host"));
        return this;
    }

    @Override
    public synchronized Optional<Path> hostPath(WorkspacePath path) {
        Objects.requireNonNull(path, "path");
        Optional<Path> fixed = hostPaths.get(path);
        if (fixed != null) {
            return fixed;
        }
        return switch (path.env()) {
            case ShellEnvironment.Windows _ -> Optional.of(Path.of(path.path()));
            case ShellEnvironment.Wsl(String distro) ->
                PathTranslator.translate(path, WINDOWS, WslMount.DEFAULT)
                        .map(drive -> Path.of(drive.path()))
                        .or(() -> Optional.of(
                                Path.of("\\\\wsl.localhost\\" + distro + "\\" + String.join("\\", path.segments()))));
        };
    }

    /** Windows 와 같은 규칙이다: 호스트 경로 글자를 Windows 환경의 작업 경로로 읽는다. 절대 경로가 아니면 empty. */
    @Override
    public Optional<WorkspacePath> workspacePath(Path host) {
        return WorkspacePath.of(WINDOWS, Objects.requireNonNull(host, "host").toString())
                .value();
    }

    @Override
    public synchronized Result<ShellHome, HomeError> home(ShellEnvironment env, Set<String> names) {
        Objects.requireNonNull(env, "env");
        homeRequests.add(env);
        variableRequests.add(Set.copyOf(names));
        Map<String, String> known = variables.getOrDefault(env, Map.of());
        Map<String, String> answered = new HashMap<>();
        for (String name : names) {
            if (known.containsKey(name)) {
                answered.put(name, known.get(name));
            }
        }
        return homes.getOrDefault(env, Result.err(new HomeError.NotRunnable(env)))
                .map(home -> new ShellHome(home, answered));
    }

    /** {@code home} 이 받은 환경 변수 이름 묶음(받은 순서, 불변 사본). */
    public synchronized List<Set<String>> variableRequests() {
        return List.copyOf(variableRequests);
    }

    /** {@code home} 이 받은 환경들(받은 순서, 불변 사본). */
    public synchronized List<ShellEnvironment> homeRequests() {
        return List.copyOf(homeRequests);
    }
}
