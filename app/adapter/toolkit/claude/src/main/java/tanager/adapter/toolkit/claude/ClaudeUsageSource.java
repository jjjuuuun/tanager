package tanager.adapter.toolkit.claude;

import java.io.IOException;
import java.lang.System.Logger.Level;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tanager.application.port.out.ProviderQuery;
import tanager.application.port.out.UsageError;
import tanager.application.port.out.UsageLink;
import tanager.application.port.out.UsageLinkState;
import tanager.application.port.out.UsageSetup;
import tanager.application.port.out.UsageSource;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.WorkspacePath;
import tanager.domain.shared.Result;
import tanager.domain.toolkit.ProviderId;
import tanager.domain.toolkit.ToolUsage;
import tanager.domain.toolkit.UsageLimit;

/**
 * Claude Code 의 5시간 · 주간 사용률(FR-TK-11, #326). Claude Code 가 {@code statusLine} 명령에 넘기는 {@code rate_limits} 를 사용자의
 * 스크립트가 남긴 파일만 읽는다 — 로그인 정보({@code .credentials.json}) · {@code ~/.claude.json} 은 읽지 않는다. 파일 위치는 위치 표의 {@code
 * usageFile}(설정 {@code toolkit.paths.claude-code.usageFile})이다. 읽은 내용은 로그에 남기지 않는다. 사용자 폴더의 {@code settings.json} ·
 * 상태줄 스크립트를 쓰는 것은 자동 연결({@link #connect}, #390, ADR-0025)뿐이고 {@link UsageLinkWriter} 가 한다.
 */
public final class ClaudeUsageSource implements UsageSource {
    private static final System.Logger LOG = System.getLogger(ClaudeUsageSource.class.getName());

    private final FileOpener opener;
    private final UsageLinkWriter links;

    /** {@code ServiceLoader} 용. */
    public ClaudeUsageSource() {
        this(Files::newInputStream);
    }

    ClaudeUsageSource(FileOpener opener) {
        this.opener = Objects.requireNonNull(opener, "opener");
        this.links = new UsageLinkWriter();
    }

    @Override
    public ProviderId id() {
        return ClaudeToolkitProvider.ID;
    }

    /** 위치 표가 모든 OS 계열의 위치를 가진다. */
    @Override
    public boolean supports(ShellEnvironment env) {
        Objects.requireNonNull(env, "env");
        return true;
    }

    @Override
    public Set<String> variables() {
        return ClaudePaths.environmentVariables();
    }

    @Override
    public Result<ToolUsage, UsageError> read(ProviderQuery query) {
        Objects.requireNonNull(query, "query");
        Optional<Location> file = ClaudeFiles.locations(query).usageFile();
        if (file.isEmpty()) {
            return Result.err(UsageError.NOT_CONNECTED);
        }
        return read(query.env(), file.get().host());
    }

    private Result<ToolUsage, UsageError> read(ShellEnvironment env, Path file) {
        try {
            Instant at = Files.getLastModifiedTime(file).toInstant();
            Result<List<UsageLimit>, FormatError> limits = UsageJson.read(opener.open(file));
            if (limits.value().isEmpty()) {
                return Result.err(UsageError.UNREADABLE);
            }
            List<UsageLimit> found = limits.value().get();
            return found.isEmpty() ? Result.err(UsageError.NO_LIMITS) : Result.ok(new ToolUsage(id(), env, at, found));
        } catch (NoSuchFileException e) {
            return Result.err(UsageError.NOT_CONNECTED);
        } catch (IOException e) {
            LOG.log(Level.DEBUG, "Claude 사용률 파일을 읽지 못했다: {0}", e.getClass().getSimpleName());
            return Result.err(UsageError.UNREADABLE);
        }
    }

    @Override
    public List<UsageSetup> setup(ProviderQuery query) {
        Objects.requireNonNull(query, "query");
        ClaudeLocations locations = ClaudeFiles.locations(query);
        if (locations.userDir().isEmpty() || locations.usageFile().isEmpty()) {
            return List.of();
        }
        if (locations.contextDir().isEmpty()) {
            return List.of();
        }
        List<UsageSetup> setups = setups(
                query.env(),
                locations.userDir().get().env(),
                slashed(locations.usageFile().get().env()),
                slashed(locations.contextDir().get().env()));
        UsageLinkState state = link(query).state();
        return setups.stream().map(setup -> setup.withLink(state)).toList();
    }

    @Override
    public UsageLink link(ProviderQuery query) {
        return links.inspect(query);
    }

    @Override
    public UsageLink connect(ProviderQuery query) {
        return links.connect(query);
    }

    /** 자동 연결이 새로 만들 때 쓰는 방법 — 연결 방법 창의 첫째(Windows 는 PowerShell: Git Bash 가 있든 없든 돈다, 공식 문서). */
    static UsageSetup recommended(ShellEnvironment env, WorkspacePath userDir, String usage, String context) {
        return setups(env, userDir, usage, context).getFirst();
    }

    private static List<UsageSetup> setups(ShellEnvironment env, WorkspacePath userDir, String usage, String context) {
        UsageSetup bash = bash(env, userDir, usage, context);
        return switch (env.family()) {
            case WINDOWS -> List.of(powerShell(env, userDir, usage, context), bash);
            case LINUX, MACOS -> List.of(bash);
        };
    }

    // 이미 쓰는 스크립트에 붙일 것은 사용률 · 컨텍스트 두 줄이다(#376)
    private static UsageSetup bash(ShellEnvironment env, WorkspacePath userDir, String usage, String context) {
        String script = slashed(userDir) + "/tanager-statusline.sh";
        return new UsageSetup(
                env,
                UsageSetup.Shell.BASH,
                slashed(userDir) + "/settings.json",
                UsageScripts.settings(UsageScripts.bashCommand(script)),
                script,
                UsageScripts.bashScript(usage, context),
                UsageScripts.bashLine(usage) + "\n" + UsageScripts.bashContextLine(context),
                UsageLinkState.NOT_CONNECTED);
    }

    private static UsageSetup powerShell(ShellEnvironment env, WorkspacePath userDir, String usage, String context) {
        String script = slashed(userDir) + "/tanager-statusline.ps1";
        return new UsageSetup(
                env,
                UsageSetup.Shell.POWERSHELL,
                slashed(userDir) + "/settings.json",
                UsageScripts.settings(UsageScripts.powerShellCommand(script)),
                script,
                UsageScripts.powerShellScript(usage, context),
                UsageScripts.powerShellLine(usage) + "\n" + UsageScripts.powerShellContextLine(context),
                UsageLinkState.NOT_CONNECTED);
    }

    // Claude Code 는 Windows 에서도 상태줄 명령을 Git Bash 로 돌릴 수 있어 역슬래시를 쓰지 않는다(공식 문서). 리눅스 경로의 구분자는 그대로다
    static String slashed(WorkspacePath path) {
        return switch (path.env().family()) {
            case WINDOWS -> path.path().replace('\\', '/');
            case LINUX, MACOS -> path.path();
        };
    }
}
