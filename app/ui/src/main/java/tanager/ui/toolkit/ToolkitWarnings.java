package tanager.ui.toolkit;

import tanager.domain.history.ShellEnvironment;
import tanager.domain.toolkit.ToolkitWarning;
import tanager.ui.i18n.Msg;

/** 경고 띠를 눌렀을 때 보이는 경고 한 줄(파일 · 이유, #137 — 하위 계층은 구조화된 값만 넘긴다). */
final class ToolkitWarnings {
    private ToolkitWarnings() {}

    static String text(ToolkitWarning warning) {
        return switch (warning) {
            case ToolkitWarning.Unreadable(var source) ->
                Msg.TOOLKIT_WARNING_UNREADABLE.text(source.file().path());
            case ToolkitWarning.Malformed(var source, var line, var problem) ->
                line.isPresent()
                        ? Msg.TOOLKIT_WARNING_MALFORMED_LINE.text(
                                source.file().path(), Integer.toString(line.getAsInt()), problem(problem))
                        : Msg.TOOLKIT_WARNING_MALFORMED.text(source.file().path(), problem(problem));
            case ToolkitWarning.Truncated(var source, var shown, var total) ->
                Msg.TOOLKIT_WARNING_TRUNCATED.text(
                        source.file().path(), Integer.toString(shown), Integer.toString(total));
            case ToolkitWarning.ProviderFailed(var provider) ->
                Msg.TOOLKIT_WARNING_PROVIDER_FAILED.text(provider.value());
            case ToolkitWarning.HomeUnknown(var env) -> Msg.TOOLKIT_WARNING_HOME_UNKNOWN.text(environment(env));
            case ToolkitWarning.PathIgnored(var provider, var key, var env, var reason) ->
                switch (reason) {
                    case INVALID -> Msg.TOOLKIT_WARNING_PATH_INVALID.text(provider.value(), key, environment(env));
                    case MISSING -> Msg.TOOLKIT_WARNING_PATH_MISSING.text(provider.value(), key, environment(env));
                };
        };
    }

    private static String problem(ToolkitWarning.Malformed.Problem problem) {
        Msg text = switch (problem) {
            case JSON -> Msg.TOOLKIT_PROBLEM_JSON;
            case FRONTMATTER_NOT_CLOSED -> Msg.TOOLKIT_PROBLEM_NOT_CLOSED;
            case QUOTES -> Msg.TOOLKIT_PROBLEM_QUOTES;
            case YAML -> Msg.TOOLKIT_PROBLEM_YAML;
            case NOT_KEY_VALUE -> Msg.TOOLKIT_PROBLEM_NOT_KEY_VALUE;
        };
        return text.text();
    }

    // 사이드바 환경 노드와 같은 표기
    static String environment(ShellEnvironment env) {
        return switch (env) {
            case ShellEnvironment.Wsl(String distro) -> "WSL · " + distro;
            case ShellEnvironment.Windows _ -> "Windows";
        };
    }
}
