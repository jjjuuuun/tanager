package tanager.adapter.toolkit.claude;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tanager.application.port.out.ProgramRunner;
import tanager.application.port.out.ProgramRunner.Program;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.ToolVersionSource;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolVersion;

/**
 * 그 환경에 깔린 Claude Code 의 {@code claude --version}(#392). 출력 꼴은 {@code 2.1.336 (Claude Code)} 다.
 *
 * <p>찾는 순서: ① 기본 설치(네이티브 설치기)가 두는 {@code <홈>/.local/bin/claude} — WSL 은 {@code wsl.exe --exec} 가 로그인 셸을 거치지 않아
 * 이 폴더가 PATH 에 없다. ② 그 환경의 PATH 의 {@code claude}(WSL 은 Linux 기본 PATH 만 — 뒤에 붙는 Windows PATH 는 보지 않는다, Windows 는 앱의 PATH 의 {@code .exe}). 로그인 · 대화형 셸로 rc
 * 를 읽어 찾지 않는다 — 사용자 rc 가 출력 · 대기 · 부작용을 낼 수 있다. 그래서 nvm 등 rc 가 PATH 에 넣는 설치와 Windows npm 의 {@code
 * claude.cmd} 는 찾지 못하고, 그러면 모름이다(안내를 보이지 않을 뿐이다).
 *
 * <p>최소 버전 {@link #MINIMUM} 은 Tanager 가 기대는 기능 중 공식 변경 기록(CHANGELOG)에 도입 버전이 가장 늦은 것 — 계정 스킬 · 플러그인을
 * 터미널 세션에 받아 두기({@code skills/synced}, 2.1.275, #389)다.
 */
public final class ClaudeVersionSource implements ToolVersionSource {
    /** Tanager 의 Claude Code 기능이 모두 동작하는 가장 낮은 버전(#392 의 표). */
    static final ToolVersion MINIMUM = new ToolVersion(2, 1, 275);

    /** 한 번 부를 때 기다리는 시간. 보통 수백 ms(WSL 은 wsl.exe 기동 포함)다. */
    static final Duration TIMEOUT = Duration.ofSeconds(5);

    private static final String CLAUDE = "claude";
    private static final List<String> VERSION = List.of("--version");

    /** ServiceLoader 용. */
    public ClaudeVersionSource() {}

    @Override
    public ProviderId id() {
        return ClaudeToolkitProvider.ID;
    }

    @Override
    public boolean supports(ShellEnvironment env) {
        return true;
    }

    @Override
    public ToolVersion minimum() {
        return MINIMUM;
    }

    @Override
    public Optional<ToolVersion> installed(ProviderQuery query, ProgramRunner programs) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(programs, "programs");
        ShellEnvironment env = query.env();
        Optional<ToolVersion> nativeInstall = WorkspacePath.of(env, query.home().path() + "/.local/bin")
                .value()
                .flatMap(bin -> version(programs, env, new Program.InFolder(bin, CLAUDE)));
        return nativeInstall.or(() -> version(programs, env, new Program.OnPath(CLAUDE)));
    }

    private static Optional<ToolVersion> version(ProgramRunner programs, ShellEnvironment env, Program program) {
        return programs.output(env, program, VERSION, TIMEOUT).flatMap(ToolVersion::parse);
    }
}
