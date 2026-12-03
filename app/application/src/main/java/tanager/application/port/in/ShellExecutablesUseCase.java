package tanager.application.port.in;

import java.util.List;
import java.util.Optional;
import tanager.application.port.out.ExecutableProblem;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.ShellTool;

/** 설정 창의 셸 실행 파일 칸(#328). 파일을 보는 블로킹 호출이라 EDT 에서 부르지 않는다. */
public interface ShellExecutablesUseCase {

    /** 지금 설정으로 셸마다 연결된 실행 파일. */
    List<ShellExecutable> executables();

    /** {@code path} 를 {@code tool} 의 실행 파일로 쓸 수 없는 이유. 쓸 수 있으면 비어 있다. */
    Optional<ExecutableProblem> check(ShellTool tool, String path);
}
