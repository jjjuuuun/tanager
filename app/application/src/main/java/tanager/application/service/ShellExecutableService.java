package tanager.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.ListProfilesUseCase;
import tanager.application.port.in.RecordEnvironmentsUseCase;
import tanager.application.port.in.ShellExecutablesUseCase;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellExecutables;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.ShellsConfig;
import tanager.application.state.StateActor;
import tanager.application.state.Transition;

/**
 * 설정의 셸 실행 파일 위치(#328). 설정 창에 지금 상태를 주고, 위치가 바뀌면(시작 때 포함) 셸을 다시 탐지해 환경 순서를 갱신하고 쓸 수 없는 파일을
 * 상태줄에 알린다. 만들면 바로 설정 변경을 구독하므로 설정을 처음 읽기 전에 만든다.
 */
public final class ShellExecutableService implements ShellExecutablesUseCase {
    private static final System.Logger LOG = System.getLogger(ShellExecutableService.class.getName());

    private final StateActor state;
    private final ShellExecutables executables;
    private final ListProfilesUseCase profiles;
    private final RecordEnvironmentsUseCase environments;
    private final Executor io;
    // 이벤트 콜백(상태 실행기 스레드)에서만 쓴다. 시작 때 아무것도 지정하지 않았으면 할 일이 없다
    private ShellsConfig seen = ShellsConfig.defaults();

    /** {@code io} 는 파일을 보고 셸을 탐지하는 블로킹 일을 돌린다. */
    public ShellExecutableService(
            StateActor state,
            ShellExecutables executables,
            ListProfilesUseCase profiles,
            RecordEnvironmentsUseCase environments,
            Executor io) {
        this.state = Objects.requireNonNull(state, "state");
        this.executables = Objects.requireNonNull(executables, "executables");
        this.profiles = Objects.requireNonNull(profiles, "profiles");
        this.environments = Objects.requireNonNull(environments, "environments");
        this.io = Objects.requireNonNull(io, "io");
        state.subscribe(this::onEvent);
    }

    @Override
    public List<ShellExecutable> executables() {
        return executables.resolve(state.snapshot()
                .settings()
                .orElseGet(AppConfig::defaults)
                .shells()
                .executables());
    }

    @Override
    public Optional<ExecutableProblem> check(ShellTool tool, String path) {
        return executables.check(tool, path);
    }

    private void onEvent(AppEvent event) {
        if (event instanceof AppEvent.SettingsChanged(AppConfig config)
                && !config.shells().equals(seen)) {
            ShellsConfig next = config.shells();
            seen = next;
            io.execute(() -> apply(next));
        }
    }

    private void apply(ShellsConfig shells) {
        try {
            List<AppEvent> notices = new ArrayList<>();
            for (ShellExecutable executable : executables.resolve(shells.executables())) {
                if (executable.unusable().isPresent()) {
                    AppEvent.SettingsProblem problem = new AppEvent.SettingsProblem.ExecutableSubstituted(executable);
                    LOG.log(System.Logger.Level.WARNING, problem.describe());
                    notices.add(new AppEvent.SettingsNotice(problem));
                }
            }
            if (!notices.isEmpty()) {
                state.submit(current -> new Transition<>(current, notices, true));
            }
            environments.profilesDetected(profiles.list());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "바뀐 셸 실행 파일 위치를 반영하지 못했다", e);
        }
    }
}
