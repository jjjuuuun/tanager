package tanager.adapter.toolkit.claude;

import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** 합성 대화 기록 줄(#330). 키 모양만 실제 형식을 따르고 값은 모두 지어낸 것이다 — 실제 기록을 복사하지 않는다. */
final class Transcripts {
    static final String SECRET = "synthetic-secret-body";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Transcripts() {}

    /** 파일 도구 호출. */
    static String call(String cwd, String id, String tool, String path) {
        ObjectNode line = line("assistant", cwd);
        ObjectNode block = line.putObject("message").putArray("content").addObject();
        block.put("type", "tool_use").put("id", id).put("name", tool);
        block.putObject("input")
                .put(tool.equals("NotebookEdit") ? "notebook_path" : "file_path", path)
                .put("content", SECRET);
        return line.toString();
    }

    /** 성공한 결과. {@code type} 은 toolUseResult.type(없을 수 있다). */
    static String done(String cwd, String id, String text, Optional<String> type) {
        ObjectNode line = line("user", cwd);
        line.putObject("message")
                .putArray("content")
                .addObject()
                .put("tool_use_id", id)
                .put("type", "tool_result")
                .put("content", text);
        type.ifPresent(t -> line.putObject("toolUseResult").put("type", t).put("content", SECRET));
        return line.toString();
    }

    static String created(String cwd, String id, String path) {
        return done(cwd, id, "File created successfully at: " + path, Optional.empty());
    }

    static String updated(String cwd, String id, String path) {
        return done(cwd, id, "The file " + path + " has been updated successfully.", Optional.empty());
    }

    static String failed(String cwd, String id) {
        ObjectNode line = line("user", cwd);
        line.putObject("message")
                .putArray("content")
                .addObject()
                .put("tool_use_id", id)
                .put("type", "tool_result")
                .put("is_error", true)
                .put("content", "<tool_use_error>synthetic</tool_use_error>");
        return line.toString();
    }

    private static ObjectNode line(String type, String cwd) {
        return JSON.createObjectNode().put("type", type).put("cwd", cwd).put("timestamp", "2026-12-01T00:00:00Z");
    }
}
