package tanager.ui.toolkit;

import tanager.ui.i18n.Msg;

/**
 * 항목 상세의 속성 이름표 · 정해진 값을 화면 언어로 바꾼다(#324). 공급자는 속성 이름을 원문 키로 준다 — 여기 없는 키 · 값(다른 공급자)은 그대로 보인다.
 */
final class ToolkitLabels {
    private static final String ENV = "env.";
    private static final String HEADERS = "headers.";

    private ToolkitLabels() {}

    /** 속성 이름표. */
    static String key(String key) {
        if (key.startsWith(ENV)) {
            return Msg.TOOLKIT_ATTR_ENV.text(key.substring(ENV.length()));
        }
        if (key.startsWith(HEADERS)) {
            return Msg.TOOLKIT_ATTR_HEADERS.text(key.substring(HEADERS.length()));
        }
        return switch (key) {
            case "model" -> Msg.TOOLKIT_ATTR_MODEL.text();
            case "tools" -> Msg.TOOLKIT_ATTR_TOOLS.text();
            case "argument-hint" -> Msg.TOOLKIT_ATTR_ARGUMENT_HINT.text();
            case "lines" -> Msg.TOOLKIT_ATTR_LINES.text();
            case "heading" -> Msg.TOOLKIT_ATTR_HEADING.text();
            case "imports" -> Msg.TOOLKIT_ATTR_IMPORTS.text();
            case "load" -> Msg.TOOLKIT_ATTR_LOAD.text();
            case "paths" -> Msg.TOOLKIT_ATTR_PATHS.text();
            case "type" -> Msg.TOOLKIT_ATTR_TYPE.text();
            case "command" -> Msg.TOOLKIT_ATTR_COMMAND.text();
            case "url" -> Msg.TOOLKIT_ATTR_URL.text();
            case "headersHelper" -> Msg.TOOLKIT_ATTR_HEADERS_HELPER.text();
            case "server" -> Msg.TOOLKIT_ATTR_SERVER.text();
            case "tool" -> Msg.TOOLKIT_ATTR_TOOL.text();
            case "timeout" -> Msg.TOOLKIT_ATTR_TIMEOUT.text();
            case "list" -> Msg.TOOLKIT_ATTR_LIST.text();
            case "defaultMode" -> Msg.TOOLKIT_ATTR_DEFAULT_MODE.text();
            case "additionalDirectories" -> Msg.TOOLKIT_ATTR_ADDITIONAL_DIRECTORIES.text();
            default -> key;
        };
    }

    /** 속성 값 — 정해진 값만 바꾸고 나머지는 그대로다. */
    static String value(String key, String value) {
        return switch (key + "=" + value) {
            case "load=always" -> Msg.TOOLKIT_VALUE_LOAD_ALWAYS.text();
            case "load=paths" -> Msg.TOOLKIT_VALUE_LOAD_PATHS.text();
            case "load=index" -> Msg.TOOLKIT_VALUE_LOAD_INDEX.text();
            case "load=onDemand" -> Msg.TOOLKIT_VALUE_LOAD_ON_DEMAND.text();
            case "type=user" -> Msg.TOOLKIT_VALUE_MEMORY_USER.text();
            case "type=feedback" -> Msg.TOOLKIT_VALUE_MEMORY_FEEDBACK.text();
            case "type=project" -> Msg.TOOLKIT_VALUE_MEMORY_PROJECT.text();
            case "type=reference" -> Msg.TOOLKIT_VALUE_MEMORY_REFERENCE.text();
            case "list=allow" -> Msg.TOOLKIT_VALUE_LIST_ALLOW.text();
            case "list=ask" -> Msg.TOOLKIT_VALUE_LIST_ASK.text();
            case "list=deny" -> Msg.TOOLKIT_VALUE_LIST_DENY.text();
            default -> value;
        };
    }
}
