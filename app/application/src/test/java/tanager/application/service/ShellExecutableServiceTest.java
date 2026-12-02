package tanager.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tanager.application.port.in.AppEvent;
import tanager.application.port.out.AppConfig;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.FakeShellExecutables;
import tanager.application.port.out.LoadedConfig;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;
import tanager.application.port.out.ShellsConfig;
import tanager.application.state.AppState;
import tanager.application.state.SettingsLoaded;
import tanager.application.state.StateActor;
import tanager.domain.history.HistoryPolicy;
import tanager.domain.history.WorkHistory;

/** 설정의 셸 실행 파일 위치(#328): 지금 상태 · 검사 · 바뀌었을 때의 다시 탐지와 알림. */
class ShellExecutableServiceTest {
    private static final String BASH = "D:\\Git\\bin\\bash.exe";

    private final StateActor state =
            new StateActor(AppState.initial(WorkHistory.empty(HistoryPolicy.DEFAULT)), Runnable::run);
    private final FakeShellExecutables executables =
            new FakeShellExecutables(List.of(ShellTool.CMD, ShellTool.GIT_BASH), Set.of(BASH));
    private final List<AppEvent> events = new ArrayList<>();
    private int detected;
    private final ShellExecutableService service =
            new ShellExecutableService(state, executables, List::of, profiles -> detected++, Runnable::run);

    private void load(Map<ShellTool, String> chosen) {
        AppConfig config = AppConfig.defaults().withShells(new ShellsConfig(chosen));
        state.submit(new SettingsLoaded(new LoadedConfig(config, List.of())));
    }

    private List<AppEvent> notices() {
        return events.stream().filter(AppEvent.SettingsNotice.class::isInstance).toList();
    }

    @Test
    @DisplayName("시작할 때 지정한 파일이 사라졌으면 대신 쓰는 파일과 함께 한 번 알린다")
    void noticesMissingExecutableAtStart() {
        // given
        state.subscribe(events::add);

        // when
        load(Map.of(ShellTool.CMD, "E:\\old\\cmd.exe", ShellTool.GIT_BASH, BASH));

        // then
        Optional<String> automatic = Optional.of(FakeShellExecutables.automatic(ShellTool.CMD));
        assertThat(notices())
                .containsExactly(new AppEvent.SettingsNotice(
                        new AppEvent.SettingsProblem.ExecutableSubstituted(new ShellExecutable(
                                ShellTool.CMD,
                                automatic,
                                automatic,
                                Optional.of("E:\\old\\cmd.exe"),
                                Optional.empty()))));
        assertThat(detected).isEqualTo(1);
    }

    @Test
    @DisplayName("아무것도 지정하지 않았으면 시작할 때 할 일이 없고, 위치가 바뀐 설정에서만 셸을 다시 탐지한다")
    void detectsOnlyWhenExecutablesChange() {
        // given
        state.subscribe(events::add);

        // when / then
        load(Map.of());
        assertThat(detected).isZero();
        load(Map.of(ShellTool.GIT_BASH, BASH));
        assertThat(detected).isEqualTo(1);
        load(Map.of());
        assertThat(detected).isEqualTo(2);
        assertThat(notices()).isEmpty();
    }

    @Test
    @DisplayName("지금 상태는 설정에서 지정한 위치로, 검사는 플랫폼에 맡긴다")
    void currentStateAndCheck() {
        // given
        load(Map.of(ShellTool.GIT_BASH, BASH));

        // when / then
        assertThat(service.executables())
                .extracting(e -> e.used().orElse(""))
                .containsExactly(FakeShellExecutables.automatic(ShellTool.CMD), BASH);
        assertThat(service.check(ShellTool.GIT_BASH, BASH)).isEmpty();
        assertThat(service.check(ShellTool.GIT_BASH, "D:\\x")).contains(ExecutableProblem.NOT_FOUND);
    }
}
