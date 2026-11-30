package tanager.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * toolkit 어댑터는 환경 종류로 분기하지 않는다(#251, ADR-0019 개정). 패턴 {@code switch} 의 {@code case ShellEnvironment.Wsl _} 는
 * 바이트코드에서 {@code invokedynamic} 의 상수 인자가 되어 ArchUnit 이 보지 못하므로({@link
 * ArchitectureRules#toolkitAdaptersDoNotBranchOnEnvironmentKind} 는 instanceof · 생성 · 형 변환을 잡는다), 제품 소스에서 이름을 찾는다.
 */
class ToolkitEnvironmentSourceTest {
    // Gradle 은 테스트를 모듈 폴더(app/architecture)에서 돌린다
    private static final Path TOOLKIT = Path.of("..", "adapter", "toolkit");
    private static final Pattern KIND =
            Pattern.compile("\\bShellEnvironment\\s*\\.\\s*(Wsl|Windows)\\b|\\b(Wsl|Windows)\\s*\\(");

    static boolean branchesOnKind(String source) {
        return KIND.matcher(source).find();
    }

    @Test
    @DisplayName("toolkit 어댑터의 제품 소스는 ShellEnvironment.Wsl · Windows 를 쓰지 않는다 — OS 별 위치는 위치 표 데이터다")
    void toolkitSourcesDoNotNameEnvironmentKinds() throws IOException {
        // given
        List<Path> files;
        try (Stream<Path> walk = Files.walk(TOOLKIT)) {
            files = walk.filter(p -> p.toString().endsWith(".java"))
                    .filter(OsNameReads::isProductionSource)
                    .toList();
        }

        // when
        List<String> offending = new ArrayList<>();
        for (Path file : files) {
            if (branchesOnKind(Files.readString(file, StandardCharsets.UTF_8))) {
                offending.add(TOOLKIT.relativize(file).toString());
            }
        }

        // then
        assertThat(files).as("검사한 제품 소스(공허하게 통과하지 않게)").hasSizeGreaterThan(10);
        assertThat(offending).isEmpty();
    }

    @Test
    @DisplayName("패턴 case · instanceof · 생성 · 정적 import 이름을 잡고 family() 는 잡지 않는다")
    void detectsKindNames() {
        assertThat(branchesOnKind("case ShellEnvironment.Wsl _ -> \"/etc/claude-code\";"))
                .isTrue();
        assertThat(branchesOnKind("if (env instanceof ShellEnvironment.Windows) {"))
                .isTrue();
        assertThat(branchesOnKind("case Wsl(String distro) -> x;")).isTrue();
        assertThat(branchesOnKind("return env.family() == OsFamily.WINDOWS;")).isFalse();
        assertThat(branchesOnKind("ShellEnvironment env = query.env();")).isFalse();
    }
}
