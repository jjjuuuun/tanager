package tanager.application.port.out;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * {@link ShellExecutables} 의 수작업 Fake. 자동으로 찾은 파일은 {@code C:\\auto\\<파일 이름>} 이고, 지정한 경로는 {@code usable} 에 있을 때만 쓸 수
 * 있다. 버전은 없다.
 */
public record FakeShellExecutables(List<ShellTool> tools, Set<String> usable) implements ShellExecutables {
    public FakeShellExecutables {
        tools = List.copyOf(tools);
        usable = Set.copyOf(usable);
    }

    /** 자동으로 찾은 파일. */
    public static String automatic(ShellTool tool) {
        return "C:\\auto\\" + tool.fileName();
    }

    @Override
    public List<ShellExecutable> resolve(Map<ShellTool, String> chosen) {
        List<ShellExecutable> found = new ArrayList<>();
        for (ShellTool tool : tools) {
            Optional<String> automatic = Optional.of(automatic(tool));
            Optional<String> wanted = Optional.ofNullable(chosen.get(tool));
            Optional<String> good = wanted.filter(usable::contains);
            found.add(new ShellExecutable(
                    tool,
                    good.or(() -> automatic),
                    automatic,
                    good.isPresent() ? Optional.empty() : wanted,
                    Optional.empty()));
        }
        return found;
    }

    @Override
    public Optional<ExecutableProblem> check(ShellTool tool, String path) {
        return usable.contains(path) ? Optional.empty() : Optional.of(ExecutableProblem.NOT_FOUND);
    }
}
