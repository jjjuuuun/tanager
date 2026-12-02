package tanager.application.port.out;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 이 OS 의 셸 실행 파일 위치(#328). 파일을 보는 블로킹 호출이라 EDT 에서 부르지 않는다({@link #tools()} 만 순수하다). 셸을 띄우지 않는다. */
public interface ShellExecutables {

    /** 위치를 바꿀 수 있는 셸(설정 창 순서). 앱이 도는 동안 같다. */
    List<ShellTool> tools();

    /** {@link #tools()} 마다 {@code chosen}(사용자가 지정한 경로)을 적용한 지금 상태. */
    List<ShellExecutable> resolve(Map<ShellTool, String> chosen);

    /** {@code path} 를 {@code tool} 의 실행 파일로 쓸 수 없는 이유. 쓸 수 있으면 비어 있다. */
    Optional<ExecutableProblem> check(ShellTool tool, String path);

    /** 위치를 바꿀 수 있는 셸이 없는 OS. */
    static ShellExecutables none() {
        return new ShellExecutables() {
            @Override
            public List<ShellTool> tools() {
                return List.of();
            }

            @Override
            public List<ShellExecutable> resolve(Map<ShellTool, String> chosen) {
                return List.of();
            }

            @Override
            public Optional<ExecutableProblem> check(ShellTool tool, String path) {
                return Optional.of(ExecutableProblem.NOT_FOUND);
            }
        };
    }
}
