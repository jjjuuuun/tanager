package tanager.adapter.toolkit.claude;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import tanager.domain.toolkit.TouchedFile.Change;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * 대화 기록(JSONL) 하나에서 파일을 만들고 고친 도구 호출의 경로만 뽑는다(FR-TK-12, #330). 기록은 100MB 를 넘을 수 있다 — 줄 단위로 흘려 읽고, 찾는
 * 글자가 없는 줄은 풀지 않으며, 나머지 값은 문자열로 만들지 않는다. 경로 밖의 내용은 들고 있지 않는다.
 *
 * <p>성공한 호출만 센다: {@code tool_use}(Write · Edit · MultiEdit · NotebookEdit)의 경로를 기억했다가 같은 id 의 {@code tool_result} 가 오류가
 * 아니면 넣는다. 새로 만들었는지는 결과({@code toolUseResult.type} = {@code create}, 문구 "File created successfully")로 안다. 형식은 공개
 * 사양이 아니라 실제 기록의 키 모양을 보고 정했다(2026-12-02, Claude Code 2.1.334) — 모르는 모양의 줄은 건너뛴다.
 *
 * <p>되감기 스냅샷 줄({@code file-history-snapshot}, #374)에서는 경로마다 판 1 의 백업 이름만 처음 것을 모은다 — 그 대화가 처음 손대기 전 내용의
 * 파일 이름이다. {@code backupFileName} 이 null 이면 그때 파일이 없었다.
 *
 * <p>기록은 뒤에 덧붙기만 하므로 지난 결과에서 이어 읽는다({@link #resume}). 줄바꿈이 없는 마지막 줄(쓰는 중)은 다음에 읽는다.
 *
 * @param offset 여기까지 읽었다(바이트)
 * @param cwd 첫 cwd — 대화를 시작한 폴더
 * @param pending 결과를 기다리는 호출(id → 경로 · 새 파일일 수 있는가)
 * @param files 경로 원문 → 한 일(나중에 손댄 것이 뒤)
 * @param firstBackups 스냅샷 줄의 경로 원문(절대 또는 cwd 기준) → 판 1 백업 이름. 비면 그때 파일이 없었다
 */
record TranscriptFiles(
        long offset,
        Optional<String> cwd,
        Map<String, Call> pending,
        Map<String, Change> files,
        Map<String, Optional<String>> firstBackups) {

    static final TranscriptFiles EMPTY = new TranscriptFiles(0, Optional.empty(), Map.of(), Map.of(), Map.of());

    /** 이보다 긴 줄은 버린다 — 파일 도구 호출은 쓴 내용을 담아도 이보다 훨씬 짧다. */
    static final int MAX_LINE = 16 * 1024 * 1024;

    private static final int CHUNK = 128 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final byte[] TOOL_USE = ascii("\"tool_use\"");
    private static final byte[] TOOL_RESULT = ascii("\"tool_result\"");
    private static final byte[] FILE_PATH = ascii("\"file_path\"");
    private static final byte[] NOTEBOOK_PATH = ascii("\"notebook_path\"");
    private static final byte[] CWD = ascii("\"cwd\"");
    private static final byte[] SNAPSHOT = ascii("\"file-history-snapshot\"");
    // 결과 문구는 한 줄이다. 이보다 길면 파일 도구의 결과가 아니다 — 글자로 만들지 않는다
    private static final int MAX_RESULT_CHARS = 4096;

    /** 결과를 기다리는 파일 도구 호출. */
    record Call(String path, boolean mayCreate) {}

    TranscriptFiles {
        pending = Map.copyOf(pending);
        // 순서를 지키는 사본
        files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
        firstBackups = Map.copyOf(firstBackups);
    }

    /** {@code in} 은 {@link #offset} 자리의 기록이다. 끝까지 읽은 새 결과 — 취소됐으면 읽은 데까지. 스트림을 닫는 것은 부르는 쪽이다. */
    TranscriptFiles resume(InputStream in, BooleanSupplier cancelled) throws IOException {
        Reader reader = new Reader(this);
        byte[] line = new byte[CHUNK];
        byte[] chunk = new byte[CHUNK];
        int length = 0;
        boolean tooLong = false;
        long chunkStart = offset;
        long lineStart = offset;
        while (!cancelled.getAsBoolean()) {
            int n = in.read(chunk);
            if (n < 0) {
                break;
            }
            int from = 0;
            for (int i = 0; i < n; i++) {
                if (chunk[i] != '\n') {
                    continue;
                }
                if (!tooLong && length + i - from <= MAX_LINE) {
                    line = append(line, length, chunk, from, i - from);
                    reader.line(line, length + i - from);
                }
                from = i + 1;
                lineStart = chunkStart + from;
                length = 0;
                tooLong = false;
            }
            // 다음 조각으로 이어지는 줄
            tooLong |= length + n - from > MAX_LINE;
            if (!tooLong) {
                line = append(line, length, chunk, from, n - from);
                length += n - from;
            }
            chunkStart += n;
        }
        return reader.result(lineStart);
    }

    private static byte[] append(byte[] line, int length, byte[] chunk, int from, int count) {
        byte[] room = line.length >= length + count
                ? line
                : Arrays.copyOf(line, Math.min(MAX_LINE, Math.max(length + count, line.length * 2)));
        System.arraycopy(chunk, from, room, length, count);
        return room;
    }

    private static boolean contains(byte[] line, int length, byte[] wanted) {
        int last = length - wanted.length;
        outer:
        for (int i = 0; i <= last; i++) {
            if (line[i] != wanted[0]) {
                continue;
            }
            for (int j = 1; j < wanted.length; j++) {
                if (line[i + j] != wanted[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    /** 한 번의 읽기 안에서만 쓰는 가변 상태. */
    private static final class Reader {
        private Optional<String> cwd;
        private final Map<String, Call> pending;
        private final Map<String, Change> files;
        private final Map<String, Optional<String>> firstBackups;

        Reader(TranscriptFiles from) {
            this.cwd = from.cwd;
            this.pending = new HashMap<>(from.pending);
            this.files = new LinkedHashMap<>(from.files);
            this.firstBackups = new HashMap<>(from.firstBackups);
        }

        TranscriptFiles result(long offset) {
            return new TranscriptFiles(offset, cwd, pending, files, firstBackups);
        }

        void line(byte[] line, int length) {
            boolean call = contains(line, length, TOOL_USE)
                    && (contains(line, length, FILE_PATH) || contains(line, length, NOTEBOOK_PATH));
            boolean answer = !pending.isEmpty() && contains(line, length, TOOL_RESULT);
            boolean snapshot = contains(line, length, SNAPSHOT);
            if (!call && !answer && !snapshot && (cwd.isPresent() || !contains(line, length, CWD))) {
                return;
            }
            try (JsonParser p = JSON.createParser(new ByteArrayInputStream(line, 0, length))) {
                if (p.nextToken() == JsonToken.START_OBJECT) {
                    object(p);
                }
            } catch (JacksonException e) {
                // 깨진 줄 — 건너뛴다. 메시지에 원문 조각이 있어 남기지 않는다
            }
        }

        private void object(JsonParser p) {
            Map<String, Answer> answers = new HashMap<>();
            Optional<String> resultType = Optional.empty();
            Map<String, Call> calls = new HashMap<>();
            String type = "";
            Optional<String> folder = Optional.empty();
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                switch (key) {
                    case "type" -> type = StreamingJson.string(p).orElse("");
                    case "cwd" -> folder = StreamingJson.string(p);
                    case "message" -> message(p, calls, answers);
                    case "toolUseResult" -> resultType = resultType(p);
                    case "snapshot" -> snapshot(p);
                    default -> p.skipChildren();
                }
            }
            if (cwd.isEmpty()) {
                cwd = folder;
            }
            // 같은 호출을 담은 다른 종류의 줄(요청 기록)은 세지 않는다
            if (type.equals("assistant")) {
                pending.putAll(calls);
            } else if (type.equals("user")) {
                for (Map.Entry<String, Answer> entry : answers.entrySet()) {
                    Call asked = pending.remove(entry.getKey());
                    if (asked != null && !entry.getValue().error()) {
                        touch(asked, entry.getValue().text(), answers.size() == 1 ? resultType : Optional.empty());
                    }
                }
            }
        }

        // {"trackedFileBackups": {경로: {"backupFileName": 이름 | null, "version": 판, ...}}} — 판 1 만, 경로마다 처음 것만
        private void snapshot(JsonParser p) {
            if (!StreamingJson.enterObject(p)) {
                return;
            }
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                if (!key.equals("trackedFileBackups") || !StreamingJson.enterObject(p)) {
                    p.skipChildren();
                    continue;
                }
                for (String path = p.nextName(); path != null; path = p.nextName()) {
                    p.nextToken();
                    Optional<Optional<String>> found = backup(p);
                    if (found.isPresent()) {
                        firstBackups.putIfAbsent(path, found.get());
                    }
                }
            }
        }

        // 판 1 이고 이름을 알면 백업 이름(null 이면 empty), 아니면 empty
        private static Optional<Optional<String>> backup(JsonParser p) {
            if (!StreamingJson.enterObject(p)) {
                return Optional.empty();
            }
            // null 이면 그때 없던 파일, 글자면 이름. 키가 없거나 다른 모양이면 모른다 — 해시 규칙으로 찾게 넘기지 않는다
            Optional<Optional<String>> name = Optional.empty();
            boolean first = false;
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                switch (key) {
                    case "backupFileName" -> name = backupName(p);
                    case "version" -> first = StreamingJson.number(p).equals(Optional.of("1"));
                    default -> p.skipChildren();
                }
            }
            return first ? name : Optional.empty();
        }

        private static Optional<Optional<String>> backupName(JsonParser p) {
            if (p.currentToken() == JsonToken.VALUE_NULL) {
                return Optional.of(Optional.empty());
            }
            return StreamingJson.string(p).map(Optional::of);
        }

        private void touch(Call call, String text, Optional<String> resultType) {
            boolean created = call.mayCreate()
                    && (resultType.equals(Optional.of("create")) || text.startsWith("File created successfully"));
            Change before = files.remove(call.path());
            files.put(call.path(), created || before == Change.CREATED ? Change.CREATED : Change.EDITED);
        }

        private static Optional<String> resultType(JsonParser p) {
            Optional<String> type = Optional.empty();
            if (StreamingJson.enterObject(p)) {
                for (String key = p.nextName(); key != null; key = p.nextName()) {
                    p.nextToken();
                    if (key.equals("type")) {
                        type = StreamingJson.string(p);
                    } else {
                        p.skipChildren();
                    }
                }
            }
            return type;
        }

        private static void message(JsonParser p, Map<String, Call> calls, Map<String, Answer> answers) {
            if (!StreamingJson.enterObject(p)) {
                return;
            }
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                if (key.equals("content") && p.currentToken() == JsonToken.START_ARRAY) {
                    for (Optional<JsonToken> token = StreamingJson.nextElement(p);
                            token.isPresent();
                            token = StreamingJson.nextElement(p)) {
                        block(p, calls, answers);
                    }
                } else {
                    p.skipChildren();
                }
            }
        }

        private record Answer(String text, boolean error) {}

        private static void block(JsonParser p, Map<String, Call> calls, Map<String, Answer> answers) {
            if (!StreamingJson.enterObject(p)) {
                return;
            }
            String type = "";
            Optional<String> id = Optional.empty();
            Optional<String> name = Optional.empty();
            Optional<String> path = Optional.empty();
            Optional<String> answered = Optional.empty();
            boolean error = false;
            String text = "";
            for (String key = p.nextName(); key != null; key = p.nextName()) {
                p.nextToken();
                switch (key) {
                    case "type" -> type = StreamingJson.string(p).orElse("");
                    case "id" -> id = StreamingJson.string(p);
                    case "name" -> name = StreamingJson.string(p);
                    case "input" -> path = path(p);
                    case "tool_use_id" -> answered = StreamingJson.string(p);
                    case "is_error" -> error = p.currentToken() == JsonToken.VALUE_TRUE;
                    case "content" -> text = resultText(p);
                    default -> p.skipChildren();
                }
            }
            if (type.equals("tool_use") && id.isPresent() && path.isPresent()) {
                switch (name.orElse("")) {
                    case "Write" -> calls.put(id.get(), new Call(path.get(), true));
                    case "Edit", "MultiEdit", "NotebookEdit" -> calls.put(id.get(), new Call(path.get(), false));
                    default -> {}
                }
            } else if (type.equals("tool_result") && answered.isPresent()) {
                answers.put(answered.get(), new Answer(text, error));
            }
        }

        private static Optional<String> path(JsonParser p) {
            Optional<String> path = Optional.empty();
            if (StreamingJson.enterObject(p)) {
                for (String key = p.nextName(); key != null; key = p.nextName()) {
                    p.nextToken();
                    if (key.equals("file_path") || key.equals("notebook_path")) {
                        path = StreamingJson.string(p);
                    } else {
                        p.skipChildren();
                    }
                }
            }
            return path;
        }

        // 결과 문구의 앞부분: 문자열이거나 text 블록 배열이다
        private static String resultText(JsonParser p) {
            if (p.currentToken() == JsonToken.VALUE_STRING) {
                return p.getStringLength() <= MAX_RESULT_CHARS ? p.getValueAsString() : "";
            }
            String text = "";
            if (StreamingJson.enterArray(p)) {
                for (Optional<JsonToken> token = StreamingJson.nextElement(p);
                        token.isPresent();
                        token = StreamingJson.nextElement(p)) {
                    if (!StreamingJson.enterObject(p)) {
                        continue;
                    }
                    for (String key = p.nextName(); key != null; key = p.nextName()) {
                        p.nextToken();
                        if (key.equals("text")
                                && text.isEmpty()
                                && p.currentToken() == JsonToken.VALUE_STRING
                                && p.getStringLength() <= MAX_RESULT_CHARS) {
                            text = p.getValueAsString();
                        } else {
                            p.skipChildren();
                        }
                    }
                }
            }
            return text;
        }
    }
}
