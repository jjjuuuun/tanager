package tanager.ui.i18n;

import java.util.Objects;
import tanager.application.platform.PlatformSelectionError;
import tanager.application.port.in.AppEvent;
import tanager.application.port.in.OpenError;
import tanager.application.port.in.StartNotice;
import tanager.application.port.out.ConfigError;
import tanager.application.port.out.ConfigWarning;
import tanager.application.port.out.HistoryLoadNotice;
import tanager.application.port.out.HistoryStoreError;
import tanager.application.port.out.Integration;
import tanager.application.port.out.LaunchError;
import tanager.application.port.out.ShellExecutable;
import tanager.application.port.out.WorkspaceLoadNotice;
import tanager.domain.history.Alias;
import tanager.domain.history.AliasProblem;
import tanager.domain.history.ShellEnvironment;
import tanager.domain.history.VisitSource;

/**
 * 하위 계층이 넘긴 구조화 값을 화면 문장으로 바꾼다(#137, ADR-0017). 하위 계층의 {@code describe()} 는 로그용이라 화면에 쓰지 않는다. 모든
 * switch 는 default 없이 전 경우를 다뤄, 새 경우가 생기면 컴파일러가 번역 누락을 잡는다.
 */
public final class NoticeText {
    /** 앱의 화면 언어. */
    public static final NoticeText DEFAULT = new NoticeText(Messages.DEFAULT);

    // WorkspaceLoadNotice.PartDiscarded 의 part 값(#178). 그 밖은 작업 공간이다
    private static final String WINDOW_PART = "window";

    private final Messages messages;

    public NoticeText(Messages messages) {
        this.messages = Objects.requireNonNull(messages, "messages");
    }

    private String t(Msg msg, Object... args) {
        return messages.text(msg, args);
    }

    /** 세션 시작 알림. */
    public String of(StartNotice notice) {
        return switch (notice) {
            case StartNotice.ConfigUnreadable(ConfigError error) -> t(Msg.START_CONFIG_UNREADABLE, of(error));
            case StartNotice.ConfigWarned(ConfigWarning warning) -> of(warning);
            case StartNotice.StartDirInvalid(String raw) -> t(Msg.START_DIR_INVALID, raw);
            case StartNotice.MissingDirectory(var requested) -> t(Msg.START_MISSING_DIRECTORY, requested.path());
            case StartNotice.DefaultNotSaved(var profile, ConfigError error) ->
                t(Msg.START_DEFAULT_NOT_SAVED, profile.value(), of(error));
            case StartNotice.IntegrationUnavailable(Integration.Problem problem) ->
                t(Msg.START_INTEGRATION_UNAVAILABLE, of(problem));
            case StartNotice.StartupCommandSkipped(var line, var reason) ->
                switch (reason) {
                    case PATH_MISMATCH -> t(Msg.START_COMMAND_PATH_MISMATCH, line.text());
                    case SHELL_EXITED -> t(Msg.START_COMMAND_SHELL_EXITED, line.text());
                    case TIMED_OUT -> t(Msg.START_COMMAND_TIMED_OUT, line.text());
                    case CONVERSATION_MISSING -> t(Msg.START_COMMAND_CONVERSATION_MISSING, line.text());
                    case CONVERSATION_RUNNING -> t(Msg.START_COMMAND_CONVERSATION_RUNNING, line.text());
                };
        };
    }

    /** 셸 통합을 쓸 수 없는 이유. */
    public String of(Integration.Problem problem) {
        return switch (problem) {
            case Integration.Problem.NotSupported() -> t(Msg.INTEGRATION_NOT_SUPPORTED);
            case Integration.Problem.InstallFailed(String path, Integration.FileProblem cause, String detail) ->
                t(Msg.INTEGRATION_INSTALL_FAILED, path, cause == Integration.FileProblem.OTHER ? detail : of(cause));
            case Integration.Problem.Crashed(String exception) -> t(Msg.INTEGRATION_CRASHED, exception);
        };
    }

    // OTHER 는 OS 의 이유를 그대로 보인다(호출 쪽)
    private String of(Integration.FileProblem problem) {
        return switch (problem) {
            case ACCESS_DENIED -> t(Msg.FILE_ACCESS_DENIED);
            case FILE_EXISTS -> t(Msg.FILE_EXISTS);
            case DIRECTORY_EXISTS -> t(Msg.FILE_DIRECTORY_EXISTS);
            case NO_SUCH_PATH -> t(Msg.FILE_NO_SUCH_PATH);
            case NOT_DIRECTORY -> t(Msg.FILE_NOT_DIRECTORY);
            case OTHER -> "";
        };
    }

    /** 설정 파일을 읽거나 쓰지 못한 이유. */
    public String of(ConfigError error) {
        return switch (error) {
            case ConfigError.Unreadable(String detail) -> t(Msg.CONFIG_UNREADABLE, detail);
            case ConfigError.Corrupt(String detail) -> t(Msg.CONFIG_CORRUPT, detail);
            case ConfigError.WouldOverwrite(ConfigError.Risk risk, String detail) ->
                switch (risk) {
                    case CORRUPT_FILE -> t(Msg.CONFIG_KEEP_CORRUPT, detail);
                    case NEWER_VERSION -> t(Msg.CONFIG_KEEP_NEWER, detail);
                    case UNREADABLE_VERSION -> t(Msg.CONFIG_KEEP_UNREADABLE_VERSION, detail);
                    case NOT_AN_OBJECT -> t(Msg.CONFIG_KEEP_NOT_AN_OBJECT, detail);
                };
            case ConfigError.WriteFailed(String detail) -> t(Msg.CONFIG_WRITE_FAILED, detail);
        };
    }

    /** 설정을 읽다 난 경고. */
    public String of(ConfigWarning warning) {
        return switch (warning) {
            case ConfigWarning.IgnoredValue(String key, ConfigWarning.IgnoredReason reason) ->
                t(Msg.CONFIG_IGNORED, key, of(reason));
            // 버전 번호는 사용자에게 뜻이 없어 화면에 쓰지 않는다(#269) — 로그(describe)에 남는다
            case ConfigWarning.NewerVersion _ -> t(Msg.CONFIG_NEWER_VERSION);
            case ConfigWarning.OutOfRange(String key, String found, String used) ->
                t(Msg.CONFIG_OUT_OF_RANGE, key, found, used);
        };
    }

    private String of(ConfigWarning.IgnoredReason reason) {
        return switch (reason) {
            case NOT_POSITIVE_INTEGER -> t(Msg.CONFIG_IGNORED_NOT_POSITIVE_INTEGER);
            case NOT_OBJECT -> t(Msg.CONFIG_IGNORED_NOT_OBJECT);
            case EMPTY_PROFILE_ID -> t(Msg.CONFIG_IGNORED_EMPTY_PROFILE_ID);
            case NOT_NON_EMPTY_STRING -> t(Msg.CONFIG_IGNORED_NOT_NON_EMPTY_STRING);
            case UNKNOWN_VALUE -> t(Msg.CONFIG_IGNORED_UNKNOWN_VALUE);
            case NOT_INTEGER -> t(Msg.CONFIG_IGNORED_NOT_INTEGER);
            case NOT_NUMBER -> t(Msg.CONFIG_IGNORED_NOT_NUMBER);
            case NOT_BOOLEAN -> t(Msg.CONFIG_IGNORED_NOT_BOOLEAN);
            case NOT_ARRAY -> t(Msg.CONFIG_IGNORED_NOT_ARRAY);
            case NOT_STRING -> t(Msg.CONFIG_IGNORED_NOT_STRING);
            case EMPTY_NAME -> t(Msg.CONFIG_IGNORED_EMPTY_NAME);
            case INVALID_GLOB -> t(Msg.CONFIG_IGNORED_INVALID_GLOB);
            case INVALID_PROVIDER_ID -> t(Msg.CONFIG_IGNORED_INVALID_PROVIDER_ID);
            case UNKNOWN_KEY -> t(Msg.CONFIG_IGNORED_UNKNOWN_KEY);
            case UNKNOWN_ENVIRONMENT -> t(Msg.CONFIG_IGNORED_UNKNOWN_ENVIRONMENT);
            case NOT_ABSOLUTE_PATH -> t(Msg.CONFIG_IGNORED_NOT_ABSOLUTE_PATH);
            case INVALID_NAME -> t(Msg.CONFIG_IGNORED_INVALID_NAME);
            case INVALID_SCHEME_ID -> t(Msg.CONFIG_IGNORED_INVALID_SCHEME_ID);
        };
    }

    /** 설정을 다시 읽다 생긴 알림(FR-CFG-03). */
    public String of(AppEvent.SettingsProblem problem) {
        return switch (problem) {
            case AppEvent.SettingsProblem.KeptPrevious(ConfigError error) -> t(Msg.SETTINGS_KEPT_PREVIOUS, of(error));
            case AppEvent.SettingsProblem.Warned(ConfigWarning warning) -> of(warning);
            case AppEvent.SettingsProblem.ExecutableSubstituted(ShellExecutable executable) -> {
                String unusable = executable.unusable().orElse("");
                yield executable
                        .used()
                        .map(used -> t(Msg.SETTINGS_SHELL_SUBSTITUTED, unusable, used))
                        .orElseGet(() -> t(Msg.SETTINGS_SHELL_UNUSABLE, unusable));
            }
        };
    }

    /** 셸 프로세스를 띄우지 못한 이유. */
    public String of(LaunchError error) {
        return switch (error) {
            case LaunchError.ExecutableNotFound(String executable) -> t(Msg.LAUNCH_EXECUTABLE_NOT_FOUND, executable);
            case LaunchError.WorkingDirectoryNotFound(String directory) -> t(Msg.LAUNCH_DIRECTORY_NOT_FOUND, directory);
            case LaunchError.StartFailed(String detail) -> t(Msg.LAUNCH_START_FAILED, detail);
        };
    }

    /** 이력 저장소 알림. */
    public String of(AppEvent.StoreProblem problem) {
        return switch (problem) {
            case AppEvent.StoreProblem.Loaded(HistoryLoadNotice notice) -> of(notice);
            case AppEvent.StoreProblem.WorkspaceLoaded(WorkspaceLoadNotice notice) -> of(notice);
            case AppEvent.StoreProblem.LoadFailed(HistoryStoreError error) -> of(error);
            case AppEvent.StoreProblem.SaveFailed(HistoryStoreError error) -> of(error);
        };
    }

    // 버린 까닭(reason)은 개발자용이라 화면에 쓰지 않는다 — 로그(describe)에 남는다
    private String of(WorkspaceLoadNotice notice) {
        return switch (notice) {
            case WorkspaceLoadNotice.PartDiscarded(String part, String _) ->
                t(WINDOW_PART.equals(part) ? Msg.WORKSPACE_WINDOW_DISCARDED : Msg.WORKSPACE_DISCARDED);
            case WorkspaceLoadNotice.PanesDropped(int count) -> t(Msg.WORKSPACE_PANES_DROPPED, count);
            case WorkspaceLoadNotice.Migrated _ -> t(Msg.WORKSPACE_MIGRATED);
        };
    }

    private String of(HistoryLoadNotice notice) {
        return switch (notice) {
            case HistoryLoadNotice.RecoveredFromBackup(var kept) ->
                kept.map(name -> t(Msg.HISTORY_RECOVERED_KEPT, name)).orElseGet(() -> t(Msg.HISTORY_RECOVERED));
            case HistoryLoadNotice.CorruptMovedAside(String movedTo) -> t(Msg.HISTORY_CORRUPT_MOVED, movedTo);
            case HistoryLoadNotice.EntriesSkipped(int count) -> t(Msg.HISTORY_ENTRIES_SKIPPED, count);
            case HistoryLoadNotice.NewerSchema _ -> t(Msg.HISTORY_NEWER_SCHEMA);
            case HistoryLoadNotice.LockUnavailable(String detail) -> t(Msg.HISTORY_LOCK_UNAVAILABLE, detail);
            case HistoryLoadNotice.LockedByOtherInstance() -> t(Msg.HISTORY_LOCKED_BY_OTHER);
        };
    }

    private String of(HistoryStoreError error) {
        return switch (error) {
            case HistoryStoreError.Io(String detail) -> t(Msg.HISTORY_IO, detail);
            case HistoryStoreError.ReadOnly(HistoryStoreError.ReadOnlyReason reason) ->
                t(Msg.HISTORY_NOT_SAVED, of(reason));
        };
    }

    private String of(HistoryStoreError.ReadOnlyReason reason) {
        return switch (reason) {
            case NOT_LOADED -> t(Msg.HISTORY_READ_ONLY_NOT_LOADED);
            case LOAD_FAILED -> t(Msg.HISTORY_READ_ONLY_LOAD_FAILED);
            case CLOSED -> t(Msg.HISTORY_READ_ONLY_CLOSED);
            case NEWER_SCHEMA -> t(Msg.HISTORY_READ_ONLY_NEWER_SCHEMA);
            case OTHER_INSTANCE -> t(Msg.HISTORY_READ_ONLY_OTHER_INSTANCE);
            case LOCK_UNAVAILABLE -> t(Msg.HISTORY_READ_ONLY_LOCK_UNAVAILABLE);
        };
    }

    /** 별칭으로 쓸 수 없는 이유(입력칸 아래). */
    public String of(AliasProblem problem) {
        return switch (problem) {
            case BLANK -> t(Msg.ALIAS_BLANK);
            case TOO_LONG -> t(Msg.ALIAS_TOO_LONG, Alias.MAX_CODE_POINTS);
            case INVISIBLE_CHARACTER -> t(Msg.ALIAS_INVISIBLE);
            case NO_VISIBLE_CHARACTER -> t(Msg.ALIAS_NO_VISIBLE);
        };
    }

    /** 대화 이름으로 쓸 수 없는 이유(입력칸 아래, #377). 규칙은 별칭과 같다. */
    public String conversationName(AliasProblem problem) {
        return switch (problem) {
            case BLANK -> t(Msg.CONVERSATION_NAME_BLANK);
            case TOO_LONG -> t(Msg.CONVERSATION_NAME_TOO_LONG, Alias.MAX_CODE_POINTS);
            case INVISIBLE_CHARACTER -> t(Msg.CONVERSATION_NAME_INVISIBLE);
            case NO_VISIBLE_CHARACTER -> t(Msg.CONVERSATION_NAME_NO_VISIBLE);
        };
    }

    /** 대화 가져오기를 이번 실행 동안 끈 이유(#215). */
    public String of(AppEvent.ImportProblem problem) {
        String tool = toolName(problem.origin().source());
        String env = environment(problem.origin().env());
        return switch (problem) {
            case AppEvent.ImportProblem.UnknownFormat _ -> t(Msg.CONVERSATIONS_UNKNOWN_FORMAT, tool, env);
            case AppEvent.ImportProblem.Unreadable _ -> t(Msg.CONVERSATIONS_UNREADABLE, tool, env);
        };
    }

    // 제품 이름이라 번역하지 않는다. 모르는 출처는 id 그대로
    private static String toolName(VisitSource source) {
        return source.equals(VisitSource.CLAUDE_CODE) ? "Claude Code" : source.id();
    }

    // 사이드바 환경 노드와 같은 표기
    private static String environment(ShellEnvironment env) {
        return switch (env) {
            case ShellEnvironment.Wsl(String distro) -> "WSL · " + distro;
            case ShellEnvironment.Windows _ -> "Windows";
        };
    }

    /** 트리에서 창을 열지 못한 이유(#91). */
    public String of(OpenError error) {
        return switch (error) {
            case OpenError.NoProfileForEnvironment(ShellEnvironment env) ->
                switch (env) {
                    case ShellEnvironment.Wsl(String distro) -> t(Msg.OPEN_NO_WSL, distro);
                    case ShellEnvironment.Windows _ -> t(Msg.OPEN_NO_WINDOWS);
                };
            case OpenError.EnvironmentMismatch(var profile, var path) ->
                t(Msg.OPEN_MISMATCH, profile.value(), path.path());
            case OpenError.UnknownProfile(var profile) -> t(Msg.OPEN_UNKNOWN_PROFILE, profile.value());
            case OpenError.UnknownPane(var pane) -> t(Msg.OPEN_UNKNOWN_PANE, pane.value());
            case OpenError.UnknownSource(var source) -> t(Msg.OPEN_UNKNOWN_SOURCE, toolName(source));
        };
    }

    /** 플랫폼을 고르지 못해 시작할 수 없는 이유(오류 대화 상자). */
    public String of(PlatformSelectionError error) {
        return switch (error) {
            case PlatformSelectionError.NoMatch(var os, var candidates) ->
                t(Msg.PLATFORM_NO_MATCH, os.describe(), candidates);
            case PlatformSelectionError.Ambiguous(var os, var matches) ->
                t(Msg.PLATFORM_AMBIGUOUS, os.describe(), String.join(", ", matches));
        };
    }
}
