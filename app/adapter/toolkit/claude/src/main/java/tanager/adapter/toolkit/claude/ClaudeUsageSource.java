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
 * 스크립트가 남긴 파일만 읽는다 — 로그인 정보({@code .credentials.json}) · {@code ~/.claude.json} · 설정 파일은 읽지도 쓰지도 않는다. 파일 위치는
 * 위치 표의 {@code usageFile}(설정 {@code toolkit.paths.claude-code.usageFile})이다. 읽은 내용은 로그에 남기지 않는다.
 */
public final class ClaudeUsageSource implements UsageSource {
    private static final System.Logger LOG = System.getLogger(ClaudeUsageSource.class.getName());

    private final FileOpener opener;

    /** {@code ServiceLoader} 용. */
    public ClaudeUsageSource() {
        this(Files::newInputStream);
    }

    ClaudeUsageSource(FileOpener opener) {
        this.opener = Objects.requireNonNull(opener, "opener");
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
        Optional<Location> file = locations(query).usageFile();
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
        ClaudeLocations locations = locations(query);
        if (locations.userDir().isEmpty() || locations.usageFile().isEmpty()) {
            return List.of();
        }
        WorkspacePath userDir = locations.userDir().get().env();
        String usage = slashed(locations.usageFile().get().env());
        UsageSetup bash = bash(query.env(), userDir, usage);
        return switch (query.env().family()) {
            case WINDOWS -> List.of(powerShell(query.env(), userDir, usage), bash);
            case LINUX, MACOS -> List.of(bash);
        };
    }

    private static UsageSetup bash(ShellEnvironment env, WorkspacePath userDir, String usage) {
        String script = slashed(userDir) + "/tanager-statusline.sh";
        return new UsageSetup(
                env,
                UsageSetup.Shell.BASH,
                slashed(userDir) + "/settings.json",
                UsageScripts.settings(UsageScripts.bashCommand(script)),
                script,
                UsageScripts.bashScript(usage),
                UsageScripts.bashLine(usage));
    }

    private static UsageSetup powerShell(ShellEnvironment env, WorkspacePath userDir, String usage) {
        String script = slashed(userDir) + "/tanager-statusline.ps1";
        return new UsageSetup(
                env,
                UsageSetup.Shell.POWERSHELL,
                slashed(userDir) + "/settings.json",
                UsageScripts.settings(UsageScripts.powerShellCommand(script)),
                script,
                UsageScripts.powerShellScript(usage),
                UsageScripts.powerShellLine(usage));
    }

    // Claude Code 는 Windows 에서도 상태줄 명령을 Git Bash 로 돌릴 수 있어 역슬래시를 쓰지 않는다(공식 문서). 리눅스 경로의 구분자는 그대로다
    private static String slashed(WorkspacePath path) {
        return switch (path.env().family()) {
            case WINDOWS -> path.path().replace('\\', '/');
            case LINUX, MACOS -> path.path();
        };
    }

    private static ClaudeLocations locations(ProviderQuery query) {
        return ClaudeLocations.resolve(
                query.env(), Optional.of(query.home()), query.variables(), query.paths(), query.host(), Files::exists);
    }
}
